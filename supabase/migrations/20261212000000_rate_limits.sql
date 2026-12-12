-- Request counters for the email relay, so its limits survive function restarts.
-- No address is stored: the key is an HMAC made by the function with its secret. Expired rows are deleted hourly.
create table public.rate_hits (
  key text not null,
  bucket bigint not null,
  hits integer not null default 1,
  expires_at timestamptz not null,
  primary key (key, bucket)
);
alter table public.rate_hits enable row level security; -- no policies: only the relay's secret key gets in
revoke all on table public.rate_hits from anon, authenticated;
grant select, insert, update, delete on table public.rate_hits to service_role;

-- Counts one request and says whether it is still within the limit for the current time window.
create function public.rate_hit(p_key text, p_max integer, p_window integer)
returns boolean
language sql
security invoker
set search_path = ''
as $$
  insert into public.rate_hits as r (key, bucket, expires_at)
  values (
    p_key,
    floor(extract(epoch from now()) / p_window)::bigint,
    to_timestamp((floor(extract(epoch from now()) / p_window) + 1) * p_window)
  )
  on conflict (key, bucket) do update set hits = r.hits + 1
  returning r.hits <= p_max;
$$;
revoke execute on function public.rate_hit(text, integer, integer) from public, anon, authenticated;
grant execute on function public.rate_hit(text, integer, integer) to service_role;

create extension if not exists pg_cron;
select cron.schedule('delete-old-rate-hits', '7 * * * *', $$delete from public.rate_hits where expires_at < now()$$);
