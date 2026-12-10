-- Suggested prices; the owner sets final values (open decision). Prices live here, not in app code.
insert into public.plans (id, days, amount_da, active) values
  ('monthly', 30, 300, true),
  ('yearly', 365, 2500, true)
on conflict (id) do nothing;

-- Placeholders. The owner edits these from the admin app (app_config editor).
insert into public.app_config (key, value) values
  ('ccp_account', '"0000000000"'),
  ('ccp_key',     '"00"'),
  ('holder',      '"OWNER NAME"'),
  ('telegram',    'null'),
  ('whatsapp',    'null'),
  ('email',       'null')
on conflict (key) do nothing;
