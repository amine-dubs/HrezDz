-- WP1: schema, RLS, RPCs, transition trigger, storage policies.
-- Rule: no client (including the admin app) can change a request's status or grant
-- access by writing to a table. Grants are written only by SECURITY DEFINER functions
-- that anon/authenticated cannot execute; edge functions call them with the service role.

create extension if not exists pgcrypto with schema extensions;

create type public.req_status   as enum ('pending','approved','rejected','cancelled');
create type public.grant_source as enum ('trial','ad','payment','admin');

-- ---------------------------------------------------------------- tables
create table public.plans (
  id        text primary key,
  days      int  not null check (days > 0),
  amount_da int  not null check (amount_da > 0),
  active    bool not null default true
);

-- keys: ccp_account, ccp_key, holder, telegram, whatsapp, email
create table public.app_config (
  key   text primary key,
  value jsonb not null
);

create table public.payment_requests (
  id             uuid primary key default gen_random_uuid(),
  user_id        uuid not null references auth.users on delete cascade,
  plan_id        text not null references public.plans,
  amount_da      int  not null,
  reference_code text not null unique,
  channel        text not null check (channel in ('upload','email','telegram','whatsapp')),
  receipt_path   text,
  status         public.req_status not null default 'pending',
  reviewer_note  text,
  created_at     timestamptz not null default now(),
  reviewed_at    timestamptz,
  reviewed_by    uuid,
  anonymised_at  timestamptz
);
create unique index one_pending_per_user on public.payment_requests(user_id) where status = 'pending';
create index payment_requests_status_created on public.payment_requests(status, created_at);

create table public.entitlement_grants (
  id         uuid primary key default gen_random_uuid(),
  user_id    uuid not null references auth.users on delete cascade,
  source     public.grant_source not null,
  ref_id     uuid,
  starts_at  timestamptz not null,
  expires_at timestamptz not null check (expires_at > starts_at),
  created_at timestamptz not null default now()
);
create index entitlement_grants_user on public.entitlement_grants(user_id, expires_at);
-- Idempotency: at most one payment grant per approved request.
create unique index one_grant_per_payment on public.entitlement_grants(ref_id) where source = 'payment';

create table public.trial_devices (
  device_hash text primary key,
  user_id     uuid references auth.users on delete set null,
  created_at  timestamptz not null default now()
);
-- One trial per account as well as per device.
create unique index one_trial_per_user on public.entitlement_grants(user_id) where source = 'trial';

create table public.ad_nonces (
  nonce      text primary key,
  user_id    uuid not null references auth.users on delete cascade,
  created_at timestamptz not null default now(),
  used_at    timestamptz
);

create table public.ad_rewards (
  transaction_id text primary key,
  user_id        uuid not null references auth.users on delete cascade,
  nonce          text not null unique,
  grant_id       uuid references public.entitlement_grants on delete set null,
  created_at     timestamptz not null default now()
);

create table public.audit_log (
  id         bigint generated always as identity primary key,
  actor      uuid,                 -- null = system / service
  action     text not null,
  target     text,
  before     jsonb,
  after      jsonb,
  created_at timestamptz not null default now()
);

-- ---------------------------------------------------------------- RLS
alter table public.plans              enable row level security;
alter table public.app_config         enable row level security;
alter table public.payment_requests   enable row level security;
alter table public.entitlement_grants enable row level security;
alter table public.trial_devices      enable row level security;
alter table public.ad_nonces          enable row level security;
alter table public.ad_rewards         enable row level security;
alter table public.audit_log          enable row level security;

-- Admin = app_metadata.role 'admin' AND MFA (aal2). app_metadata is service-role only.
create or replace function public.is_admin() returns boolean
language sql stable
set search_path = ''
as $$
  select coalesce(auth.jwt()->'app_metadata'->>'role', '') = 'admin'
     and coalesce(auth.jwt()->>'aal', '') = 'aal2';
$$;

create policy plans_read       on public.plans      for select using (active or public.is_admin());
create policy app_config_read  on public.app_config for select using (true);

create policy own_requests_read on public.payment_requests
  for select using (user_id = auth.uid() or public.is_admin());
create policy own_grants_read on public.entitlement_grants
  for select using (user_id = auth.uid() or public.is_admin());
create policy own_nonces_read on public.ad_nonces
  for select using (user_id = auth.uid());
create policy audit_admin_read on public.audit_log
  for select using (public.is_admin());
-- trial_devices, ad_rewards: no policies => invisible to clients.

revoke insert, update, delete on
  public.plans, public.app_config, public.payment_requests, public.entitlement_grants,
  public.trial_devices, public.ad_nonces, public.ad_rewards, public.audit_log
  from anon, authenticated;
revoke all on public.trial_devices, public.ad_rewards from anon, authenticated;
revoke truncate on all tables in schema public from anon, authenticated;

-- audit_log is insert-only for everyone, service role included.
create or replace function public.audit_log_immutable() returns trigger
language plpgsql as $$
begin
  raise exception 'audit_log is insert-only' using errcode = '42501';
end $$;
create trigger audit_log_no_update before update or delete on public.audit_log
  for each row execute function public.audit_log_immutable();
create trigger audit_log_no_truncate before truncate on public.audit_log
  for each statement execute function public.audit_log_immutable();

-- ---------------------------------------------------------------- transition trigger
create or replace function public.payment_requests_guard() returns trigger
language plpgsql as $$
begin
  if new.user_id is distinct from old.user_id
     or new.plan_id is distinct from old.plan_id
     or new.amount_da is distinct from old.amount_da
     or new.reference_code is distinct from old.reference_code
     or new.created_at is distinct from old.created_at then
    raise exception 'immutable column changed on payment_requests' using errcode = '42501';
  end if;
  if new.status is distinct from old.status then
    if not (old.status = 'pending' and new.status in ('approved','rejected','cancelled')) then
      raise exception 'illegal status transition % -> %', old.status, new.status using errcode = '42501';
    end if;
  elsif old.status <> 'pending'
        and (new.receipt_path is distinct from old.receipt_path
             or new.reviewer_note is distinct from old.reviewer_note
             or new.reviewed_by is distinct from old.reviewed_by
             or new.reviewed_at is distinct from old.reviewed_at
             or new.anonymised_at is distinct from old.anonymised_at) then
    -- A reviewed request is frozen. Only the retention job may clear the receipt path
    -- and the note (and stamp anonymised_at).
    if not (coalesce(current_setting('app.retention', true), '') = 'on'
            and (new.receipt_path is null or new.receipt_path = old.receipt_path)
            and (new.reviewer_note is null or new.reviewer_note = old.reviewer_note)
            and new.reviewed_by is not distinct from old.reviewed_by
            and new.reviewed_at is not distinct from old.reviewed_at) then
      raise exception 'reviewed request is frozen' using errcode = '42501';
    end if;
  end if;
  return new;
end $$;
create trigger payment_requests_guard before update on public.payment_requests
  for each row execute function public.payment_requests_guard();

-- ---------------------------------------------------------------- helpers
create or replace function public.premium_expiry(p_user uuid) returns timestamptz
language sql stable security definer set search_path = '' as $$
  select max(expires_at) from public.entitlement_grants
   where user_id = p_user and starts_at <= now() and expires_at > now();
$$;

create or replace function public.gen_reference_code() returns text
language plpgsql volatile set search_path = '' as $$
declare
  alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  code text;
  i int;
begin
  loop
    code := 'HZ-';
    for i in 1..5 loop
      code := code || substr(alphabet, 1 + floor(random() * length(alphabet))::int, 1);
    end loop;
    exit when not exists (select 1 from public.payment_requests where reference_code = code);
  end loop;
  return code;
end $$;

-- ---------------------------------------------------------------- user RPCs (authenticated)
create or replace function public.create_payment_request(p_plan_id text, p_channel text)
returns public.payment_requests
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  pl public.plans;
  r public.payment_requests;
begin
  if uid is null then raise exception 'not signed in' using errcode = '42501'; end if;
  select * into pl from public.plans where id = p_plan_id and active;
  if not found then raise exception 'unknown plan' using errcode = '22023'; end if;
  if p_channel not in ('upload','email','telegram','whatsapp') then
    raise exception 'bad channel' using errcode = '22023';
  end if;
  if (select count(*) from public.payment_requests
       where user_id = uid and created_at > now() - interval '1 day') >= 5 then
    raise exception 'rate limit: 5 requests per day' using errcode = '54000';
  end if;
  if exists (select 1 from public.payment_requests where user_id = uid and status = 'pending') then
    raise exception 'a pending request already exists' using errcode = '23505';
  end if;
  insert into public.payment_requests(user_id, plan_id, amount_da, reference_code, channel, status)
  values (uid, pl.id, pl.amount_da, public.gen_reference_code(), p_channel, 'pending')
  returning * into r;
  insert into public.audit_log(actor, action, target, after)
  values (uid, 'payment_request.create', r.id::text, to_jsonb(r));
  return r;
end $$;

create or replace function public.set_receipt_path(p_request_id uuid)
returns public.payment_requests
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  r public.payment_requests;
  p text;
begin
  p := uid::text || '/' || p_request_id::text || '.jpg';
  if not exists (select 1 from storage.objects where bucket_id = 'receipts' and name = p) then
    raise exception 'receipt not uploaded' using errcode = '22023';
  end if;
  update public.payment_requests set receipt_path = p
   where id = p_request_id and user_id = uid and status = 'pending'
  returning * into r;
  if not found then raise exception 'no such pending request' using errcode = '42501'; end if;
  return r;
end $$;

create or replace function public.cancel_payment_request(p_request_id uuid)
returns public.payment_requests
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  before_row public.payment_requests;
  r public.payment_requests;
begin
  select * into before_row from public.payment_requests
   where id = p_request_id and user_id = uid and status = 'pending' for update;
  if not found then raise exception 'no such pending request' using errcode = '42501'; end if;
  update public.payment_requests set status = 'cancelled' where id = p_request_id returning * into r;
  insert into public.audit_log(actor, action, target, before, after)
  values (uid, 'payment_request.cancel', r.id::text, to_jsonb(before_row), to_jsonb(r));
  return r;
end $$;

create or replace function public.create_ad_nonce() returns text
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  n text := encode(extensions.gen_random_bytes(16), 'hex');
begin
  if uid is null then raise exception 'not signed in' using errcode = '42501'; end if;
  if (select count(*) from public.ad_nonces where user_id = uid and created_at > now() - interval '1 day') >= 20 then
    raise exception 'rate limit' using errcode = '54000';
  end if;
  insert into public.ad_nonces(nonce, user_id) values (n, uid);
  return n;
end $$;

-- ---------------------------------------------------------------- service-role transactions
create or replace function public.grant_trial_tx(p_user uuid, p_device_hash text)
returns public.entitlement_grants
language plpgsql security definer set search_path = '' as $$
declare g public.entitlement_grants;
begin
  if p_device_hash is null or length(p_device_hash) < 32 then
    raise exception 'bad device hash' using errcode = '22023';
  end if;
  if exists (select 1 from public.entitlement_grants where user_id = p_user and source = 'trial') then
    raise exception 'trial already used by this account' using errcode = 'P0001', hint = 'trial_used_user';
  end if;
  if exists (select 1 from public.trial_devices where device_hash = p_device_hash) then
    raise exception 'trial already used on this device' using errcode = 'P0001', hint = 'trial_used_device';
  end if;
  insert into public.trial_devices(device_hash, user_id) values (p_device_hash, p_user);
  insert into public.entitlement_grants(user_id, source, starts_at, expires_at)
  values (p_user, 'trial', now(), now() + interval '30 days') returning * into g;
  insert into public.audit_log(actor, action, target, after)
  values (null, 'grant.trial', p_user::text, to_jsonb(g));
  return g;
end $$;

create or replace function public.grant_ad_tx(p_user uuid, p_nonce text, p_transaction_id text)
returns public.entitlement_grants
language plpgsql security definer set search_path = '' as $$
declare
  g public.entitlement_grants;
  n public.ad_nonces;
begin
  if exists (select 1 from public.ad_rewards where transaction_id = p_transaction_id) then
    raise exception 'replayed transaction' using errcode = 'P0001', hint = 'replay';
  end if;
  select * into n from public.ad_nonces where nonce = p_nonce for update;
  if not found or n.user_id <> p_user or n.used_at is not null
     or n.created_at < now() - interval '1 hour' then
    raise exception 'bad or reused nonce' using errcode = 'P0001', hint = 'replay';
  end if;
  update public.ad_nonces set used_at = now() where nonce = p_nonce;
  if exists (select 1 from public.entitlement_grants
              where user_id = p_user and source = 'ad' and created_at > now() - interval '20 hours') then
    raise exception 'ad cooldown' using errcode = 'P0001', hint = 'cooldown';
  end if;
  insert into public.entitlement_grants(user_id, source, starts_at, expires_at)
  values (p_user, 'ad', now(), now() + interval '24 hours') returning * into g;
  insert into public.ad_rewards(transaction_id, user_id, nonce, grant_id)
  values (p_transaction_id, p_user, p_nonce, g.id);
  insert into public.audit_log(actor, action, target, after)
  values (null, 'grant.ad', p_user::text, to_jsonb(g));
  return g;
end $$;

-- Approve/reject atomically. Idempotent per request: a repeat of the same decision
-- returns the stored result; a conflicting decision fails.
create or replace function public.review_payment_tx(
  p_request_id uuid, p_reviewer uuid, p_approve boolean, p_note text)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  r public.payment_requests;
  after_row public.payment_requests;
  pl public.plans;
  g public.entitlement_grants;
  base timestamptz;
begin
  select * into r from public.payment_requests where id = p_request_id for update;
  if not found then raise exception 'no such request' using errcode = 'P0002'; end if;

  if r.status <> 'pending' then
    if (p_approve and r.status = 'approved') or (not p_approve and r.status = 'rejected') then
      select * into g from public.entitlement_grants where source = 'payment' and ref_id = r.id;
      return jsonb_build_object('request', to_jsonb(r), 'grant', to_jsonb(g), 'idempotent', true);
    end if;
    raise exception 'request already %', r.status using errcode = 'P0001', hint = 'conflict';
  end if;

  if p_approve then
    update public.payment_requests
       set status = 'approved', reviewer_note = p_note, reviewed_at = now(), reviewed_by = p_reviewer
     where id = r.id returning * into after_row;
    select * into pl from public.plans where id = r.plan_id;
    base := greatest(now(), coalesce(public.premium_expiry(r.user_id), now()));
    insert into public.entitlement_grants(user_id, source, ref_id, starts_at, expires_at)
    values (r.user_id, 'payment', r.id, now(), base + make_interval(days => pl.days))
    returning * into g;
  else
    if coalesce(trim(p_note), '') = '' then
      raise exception 'a reason is required to reject' using errcode = '22023';
    end if;
    update public.payment_requests
       set status = 'rejected', reviewer_note = p_note, reviewed_at = now(), reviewed_by = p_reviewer
     where id = r.id returning * into after_row;
  end if;

  insert into public.audit_log(actor, action, target, before, after)
  values (p_reviewer, case when p_approve then 'payment_request.approve' else 'payment_request.reject' end,
          r.id::text, to_jsonb(r), jsonb_build_object('request', to_jsonb(after_row), 'grant', to_jsonb(g)));
  return jsonb_build_object('request', to_jsonb(after_row), 'grant', to_jsonb(g), 'idempotent', false);
end $$;

create or replace function public.admin_extend_tx(p_user uuid, p_admin uuid, p_days int, p_note text)
returns public.entitlement_grants
language plpgsql security definer set search_path = '' as $$
declare
  g public.entitlement_grants;
  base timestamptz;
begin
  if p_days is null or p_days < 1 or p_days > 366 then
    raise exception 'days must be 1..366' using errcode = '22023';
  end if;
  base := greatest(now(), coalesce(public.premium_expiry(p_user), now()));
  insert into public.entitlement_grants(user_id, source, starts_at, expires_at)
  values (p_user, 'admin', now(), base + make_interval(days => p_days)) returning * into g;
  insert into public.audit_log(actor, action, target, after)
  values (p_admin, 'grant.admin_extend', p_user::text, jsonb_build_object('grant', to_jsonb(g), 'note', p_note));
  return g;
end $$;

create or replace function public.admin_set_config_tx(p_admin uuid, p_key text, p_value jsonb)
returns public.app_config
language plpgsql security definer set search_path = '' as $$
declare
  before_row public.app_config;
  c public.app_config;
begin
  if p_key not in ('ccp_account','ccp_key','holder','telegram','whatsapp','email') then
    raise exception 'unknown config key' using errcode = '22023';
  end if;
  select * into before_row from public.app_config where key = p_key;
  insert into public.app_config(key, value) values (p_key, p_value)
  on conflict (key) do update set value = excluded.value returning * into c;
  insert into public.audit_log(actor, action, target, before, after)
  values (p_admin, 'app_config.set', p_key, to_jsonb(before_row), to_jsonb(c));
  return c;
end $$;

-- Admin read helper (authenticated may execute; it checks is_admin itself).
create or replace function public.admin_search_users(p_query text)
returns table(user_id uuid, email text, premium_until timestamptz, last_reference text)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'admin with MFA required' using errcode = '42501'; end if;
  return query
    select u.id, u.email::text, public.premium_expiry(u.id),
           (select pr.reference_code from public.payment_requests pr
             where pr.user_id = u.id order by pr.created_at desc limit 1)
      from auth.users u
     where u.email ilike '%' || p_query || '%'
        or exists (select 1 from public.payment_requests pr
                    where pr.user_id = u.id and pr.reference_code = upper(trim(p_query)))
     order by u.created_at desc
     limit 50;
end $$;

-- Admin pending list with requester email (auth.users isn't readable directly).
create or replace function public.admin_pending_requests()
returns table(id uuid, user_id uuid, email text, plan_id text, amount_da int, reference_code text,
              channel text, receipt_path text, created_at timestamptz)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'admin with MFA required' using errcode = '42501'; end if;
  return query
    select pr.id, pr.user_id, u.email::text, pr.plan_id, pr.amount_da, pr.reference_code,
           pr.channel, pr.receipt_path, pr.created_at
      from public.payment_requests pr join auth.users u on u.id = pr.user_id
     where pr.status = 'pending'
     order by pr.created_at asc;
end $$;

-- ---------------------------------------------------------------- retention
-- Run daily by the `retention` edge function (scheduled from GitHub Actions):
-- 1) retention_candidates() lists receipt files reviewed > 90 days ago,
-- 2) the function deletes them through the Storage API,
-- 3) retention_tx(deleted_paths) clears those paths and anonymises old rejected/cancelled rows.
create or replace function public.retention_candidates() returns setof text
language sql stable security definer set search_path = '' as $$
  select receipt_path from public.payment_requests
   where receipt_path is not null and reviewed_at < now() - interval '90 days';
$$;

create or replace function public.retention_tx(p_deleted_paths text[]) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  cleared int;
  anon_count int;
begin
  perform set_config('app.retention', 'on', true);
  update public.payment_requests set receipt_path = null
   where receipt_path = any(coalesce(p_deleted_paths, '{}'))
     and reviewed_at < now() - interval '90 days';
  get diagnostics cleared = row_count;
  update public.payment_requests set reviewer_note = null, anonymised_at = now()
   where status in ('rejected','cancelled') and anonymised_at is null
     and created_at < now() - interval '1 year';
  get diagnostics anon_count = row_count;
  insert into public.audit_log(actor, action, target, after)
  values (null, 'retention.run', null, jsonb_build_object('receipts_cleared', cleared, 'anonymised', anon_count));
  return jsonb_build_object('receipts_cleared', cleared, 'anonymised', anon_count);
end $$;

-- ---------------------------------------------------------------- execute grants
revoke execute on all functions in schema public from public, anon, authenticated;
grant execute on function public.is_admin()                           to authenticated;
grant execute on function public.create_payment_request(text, text)   to authenticated;
grant execute on function public.set_receipt_path(uuid)               to authenticated;
grant execute on function public.cancel_payment_request(uuid)         to authenticated;
grant execute on function public.create_ad_nonce()                    to authenticated;
grant execute on function public.admin_search_users(text)             to authenticated;
grant execute on function public.admin_pending_requests()             to authenticated;
grant execute on function public.premium_expiry(uuid)                 to service_role;
grant execute on function public.grant_trial_tx(uuid, text)           to service_role;
grant execute on function public.grant_ad_tx(uuid, text, text)        to service_role;
grant execute on function public.review_payment_tx(uuid, uuid, boolean, text) to service_role;
grant execute on function public.admin_extend_tx(uuid, uuid, int, text)       to service_role;
grant execute on function public.admin_set_config_tx(uuid, text, jsonb)       to service_role;
grant execute on function public.retention_candidates()               to service_role;
grant execute on function public.retention_tx(text[])                 to service_role;
-- Functions created later must not be executable by clients by default.
alter default privileges in schema public revoke execute on functions from public, anon, authenticated;

-- ---------------------------------------------------------------- storage
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('receipts', 'receipts', false, 1048576, array['image/jpeg','image/png'])
on conflict (id) do update set public = false, file_size_limit = 1048576,
  allowed_mime_types = array['image/jpeg','image/png'];

create policy receipts_insert_own on storage.objects for insert to authenticated
  with check (
    bucket_id = 'receipts'
    and (storage.foldername(name))[1] = auth.uid()::text
    and lower(storage.extension(name)) in ('jpg','jpeg','png')
    and exists (select 1 from public.payment_requests pr
                 where pr.user_id = auth.uid() and pr.status = 'pending'
                   and name = auth.uid()::text || '/' || pr.id::text || '.jpg')
  );
create policy receipts_read_own on storage.objects for select to authenticated
  using (bucket_id = 'receipts' and (storage.foldername(name))[1] = auth.uid()::text);
-- No update/delete policies: receipts are immutable for users; admins use signed URLs.
