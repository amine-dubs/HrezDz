-- WP1 proof: an ordinary signed-in user cannot change status, grant access, read other
-- users' rows/receipts, run service-role transactions, or start two trials from one device.
-- An admin without aal2 is refused. Run with `supabase test db` (CI fails on any failure).
begin;
create extension if not exists pgtap with schema extensions;
select plan(33);

-- ------------------------------------------------------------------ fixtures (as postgres)
insert into auth.users (id, email) values
  ('11111111-1111-1111-1111-111111111111', 'alice@example.test'),
  ('22222222-2222-2222-2222-222222222222', 'bob@example.test'),
  ('33333333-3333-3333-3333-333333333333', 'owner@example.test');

-- ------------------------------------------------------------------ Alice (authenticated)
set local role authenticated;
select set_config('request.jwt.claims',
  '{"sub":"11111111-1111-1111-1111-111111111111","role":"authenticated","aal":"aal1","app_metadata":{}}', true);

select lives_ok($$ select public.create_payment_request('monthly', 'upload') $$,
  'user can create a payment request through the RPC');
select is((select status::text from public.payment_requests limit 1), 'pending',
  'request is created as pending');
select is((select amount_da from public.payment_requests limit 1), 300,
  'amount comes from plans, not the client');
select throws_ok($$ select public.create_payment_request('yearly', 'email') $$, '23505', null,
  'at most one pending request per user');

select throws_ok($$ update public.payment_requests set status = 'approved' $$, '42501', null,
  'user cannot update status');
select throws_ok($$ update public.payment_requests set amount_da = 1 $$, '42501', null,
  'user cannot update amount');
select throws_ok($$ delete from public.payment_requests $$, '42501', null,
  'user cannot delete requests');
select throws_ok($$ insert into public.payment_requests(user_id, plan_id, amount_da, reference_code, channel, status)
                   values ('11111111-1111-1111-1111-111111111111','monthly',1,'HZ-XXXXX','upload','approved') $$,
  '42501', null, 'user cannot insert requests directly');
select throws_ok($$ insert into public.entitlement_grants(user_id, source, starts_at, expires_at)
                   values ('11111111-1111-1111-1111-111111111111','admin', now(), now() + interval '1 year') $$,
  '42501', null, 'user cannot insert into entitlement_grants');
select throws_ok($$ insert into public.trial_devices(device_hash) values (repeat('a', 64)) $$,
  '42501', null, 'user cannot insert into trial_devices');
select throws_ok($$ insert into public.audit_log(action) values ('forged') $$,
  '42501', null, 'user cannot write audit_log');
select throws_ok($$ select public.review_payment_tx(
                     (select id from public.payment_requests limit 1),
                     '11111111-1111-1111-1111-111111111111', true, 'self') $$,
  '42501', null, 'user cannot execute review_payment_tx');
select throws_ok($$ select public.grant_trial_tx('11111111-1111-1111-1111-111111111111', repeat('b', 64)) $$,
  '42501', null, 'user cannot execute grant_trial_tx');
select throws_ok($$ select public.grant_ad_tx('11111111-1111-1111-1111-111111111111', 'n', 't') $$,
  '42501', null, 'user cannot execute grant_ad_tx');
select throws_ok($$ select public.admin_search_users('a') $$, '42501', null,
  'non-admin cannot search users');

-- A receipt for Alice (written as postgres, as the Storage API would).
reset role;
insert into storage.objects (bucket_id, name)
select 'receipts', '11111111-1111-1111-1111-111111111111/' || id || '.jpg' from public.payment_requests;

-- ------------------------------------------------------------------ Bob (authenticated)
set local role authenticated;
select set_config('request.jwt.claims',
  '{"sub":"22222222-2222-2222-2222-222222222222","role":"authenticated","aal":"aal1","app_metadata":{}}', true);
select is((select count(*)::int from public.payment_requests), 0, 'user cannot read another user''s requests');
select is((select count(*)::int from storage.objects where bucket_id = 'receipts'), 0,
  'user cannot read another user''s receipts');
select is((select count(*)::int from public.audit_log), 0, 'user cannot read audit_log');

-- Alice can see her own receipt (positive control).
select set_config('request.jwt.claims',
  '{"sub":"11111111-1111-1111-1111-111111111111","role":"authenticated","aal":"aal1","app_metadata":{}}', true);
select is((select count(*)::int from storage.objects where bucket_id = 'receipts'), 1,
  'user can read own receipt');

-- ------------------------------------------------------------------ admin without MFA
select set_config('request.jwt.claims',
  '{"sub":"33333333-3333-3333-3333-333333333333","role":"authenticated","aal":"aal1","app_metadata":{"role":"admin"}}', true);
select throws_ok($$ select public.admin_pending_requests() $$, '42501', null,
  'admin without aal2 is refused');
select is((select count(*)::int from public.payment_requests), 0, 'admin without aal2 sees no requests');

-- ------------------------------------------------------------------ admin with MFA
select set_config('request.jwt.claims',
  '{"sub":"33333333-3333-3333-3333-333333333333","role":"authenticated","aal":"aal2","app_metadata":{"role":"admin"}}', true);
select is((select count(*)::int from public.admin_pending_requests()), 1, 'aal2 admin sees pending list');
select throws_ok($$ update public.payment_requests set status = 'approved' $$, '42501', null,
  'even an aal2 admin cannot update status by writing to the table');
select throws_ok($$ select public.review_payment_tx((select id from public.payment_requests limit 1),
                     '33333333-3333-3333-3333-333333333333', true, null) $$,
  '42501', null, 'admin app cannot execute review_payment_tx directly');

-- ------------------------------------------------------------------ service role (edge functions)
reset role;
set local role service_role;
select lives_ok($$ select public.grant_trial_tx('11111111-1111-1111-1111-111111111111', repeat('d', 64)) $$,
  'first trial on a device is granted');
select throws_ok($$ select public.grant_trial_tx('22222222-2222-2222-2222-222222222222', repeat('d', 64)) $$,
  'P0001', 'trial already used on this device', 'second trial from the same device is refused');
select throws_ok($$ select public.grant_trial_tx('11111111-1111-1111-1111-111111111111', repeat('e', 64)) $$,
  'P0001', 'trial already used by this account', 'second trial for the same account is refused');

select lives_ok($$ select public.review_payment_tx((select id from public.payment_requests limit 1),
                   '33333333-3333-3333-3333-333333333333', true, 'ok') $$, 'approve');
select lives_ok($$ select public.review_payment_tx((select id from public.payment_requests limit 1),
                   '33333333-3333-3333-3333-333333333333', true, 'ok') $$, 'approve again is idempotent');
select is((select count(*)::int from public.entitlement_grants where source = 'payment'), 1,
  'approving twice creates one grant');

-- ------------------------------------------------------------------ trigger + audit (even as owner)
reset role;
-- These run as postgres (table owner, bypasses grants) so only the triggers can stop them.
select throws_ok($$ update public.payment_requests set status = 'pending' $$, '42501', null,
  'trigger rejects approved -> pending');
select throws_ok($$ update public.payment_requests set amount_da = 1 $$, '42501', null,
  'trigger rejects amount change after insert');
select throws_ok($$ delete from public.audit_log $$, '42501', null,
  'audit_log is insert-only, even for the owner');
select * from finish();
rollback;
