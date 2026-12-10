# Algerian Phone-Safety App: Build Plan

Nov 17, 2026 · @Amine

## Product

**This document is a build spec for coding agents.** Agents work through the work packages in order. Each package ends with acceptance criteria an agent must verify before marking it done. The owner (Amine) approves payments and makes the decisions listed under Risks.

**What we build:** three deliverables.

1. **Android user app** with three pillars:
   - *Prepare:* IMEI vault, proof of ownership, security checklist.
   - *Catch:* intruder photo on failed unlock, location, email alert.
   - *Act:* a "Stolen!" guide with police and operator steps.
2. **Android admin app** for the owner: review CCP payment receipts and activate accounts.
3. **Supabase backend:** auth, database, storage and edge functions. It is the only place where an account's status can change.

**Languages:** Arabic (RTL), French, English.

**Access model (decided)**

| Tier | What it unlocks | How you get it |
| --- | --- | --- |
| Free, forever, no account | IMEI vault, "Stolen!" guide, emergency numbers, security checklist | Install the app |
| Premium | Intruder photos, email alerts, PDF exports (ID card, declaration), later: video, alarm | 30-day trial on sign-up, **or** watch one rewarded ad for 24 hours, **or** pay by CCP and get 30 or 365 days |

The safety basics stay free on purpose: someone whose phone was just stolen must never hit a paywall.

**Suggested prices:** 300 DA per month and 2,500 DA per year. The owner decides the final prices; they live in a `plans` table, not in app code.

**Distribution (decided, see Privacy, legal and Play policy):** one codebase, two build flavours.

- **`direct`:** an APK from the project's website. It includes the CCP payment screen.
- **`play`:** Google Play. No payment screen and no mention of CCP. Users get access through the trial, rewarded ads, or by signing in to an account already activated elsewhere.

**Platform:** Android only (Kotlin, Jetpack Compose, minSdk 26). There is no iOS version.

## Features

The MVP is every row marked MVP; *Later* rows wait for user feedback.

| Area | Feature | Tier | Release | Notes |
| --- | --- | --- | --- | --- |
| Prepare | IMEI vault with manual entry, `*#06#` helper, Luhn check, dual-SIM support | Free | MVP | Android 10+ blocks reading the IMEI |
| Prepare | Ownership proof photos (box, invoice, serial), encrypted on device | Free | MVP | Never uploaded |
| Prepare | Security checklist: deep links to Theft Protection, Find Hub, Samsung Find, SIM PIN, OEM battery settings | Free | MVP |  |
| Prepare | "Phone ID card" PDF export | Premium | MVP |  |
| Catch | Intruder photo after N failed unlocks (device admin + CameraX) | Premium | MVP | Works offline using the cached entitlement |
| Catch | Location + reverse-geocoded address | Premium | MVP |  |
| Catch | Alert email with photo and location to the owner's address | Premium | MVP | Via edge function `send-alert` and transactional email provider |
| Catch | Video, back camera, siren, catch-after-unlock | Premium | Later |  |
| Act | "Stolen!" step cards with call buttons (1548, 17, 1055) | Free | MVP | Bundled JSON, offline |
| Act | Pre-filled theft declaration PDF (AR/FR) | Premium | MVP |  |
| Account | Email + password sign-up (Supabase Auth), email verification | — | MVP | Needed only for Premium |
| Account | 30-day trial, once per account **and** per device | — | MVP | Server grants it |
| Account | Rewarded ad → 24 h Premium, max 1 per 24 h | — | MVP | AdMob server-side verification only |
| Account | CCP payment request: plan choice, receipt photo upload, status screen | — | MVP (`direct` flavour) | Also accepts "I sent it by email/Telegram/WhatsApp" |
| Admin | Admin app: pending requests list, receipt viewer, approve/reject with note, user search, manual extend | — | MVP | Separate APK, admin-only login |
| Admin | Audit log of every status change | — | MVP | Insert-only table |
| All | AR/FR/EN with RTL; Darija tips | — | MVP / v1.1 |  |

## Police and operator steps

The app's "Stolen!" flow walks the user through these steps in order. In Algeria, IMEI blocking runs through a police complaint: the three operators (Mobilis, Djezzy, Ooredoo) share a common blacklist of IMEIs reported stolen ([Maghreb Émergent](https://maghrebemergent.news/fr/en-cas-de-vol-le-code-imei-peut-vraiment-sauver-votre-smartphone/)).

1. **Stay safe, then lock the phone remotely:** Find Hub or Samsung Find from another device. Mark it as lost and wipe it only if recovery is unlikely, because wiping removes location tracking.
2. **Call for help if it's urgent:** police **1548** or **17**, gendarmerie **1055** ([Radio Algérie/APS](https://news.radioalgerie.dz/fr/node/65354)). 1548 also takes reports of online fraud ([Visa Algérie](https://www.visa-algerie.com/?p=103409)).
3. **Suspend the SIM** with your operator so the line and your OTP codes can't be used. *Operator hotline numbers and in-app procedures still to verify per operator; the owner supplies them before WP3 ships.*
4. **File a complaint** at the sûreté (police) or gendarmerie brigade. Bring ID, the IMEI and proof of purchase; one victim reports police asked for his invoice ([TSA](https://www.tsa-algerie.com/?p=111687)). The Gendarmerie's site lists a "pré-plaintes" service ([MDN](https://www.mdn.dz/site_cgn/sommaire/archive/archive_fr.php)). *To verify whether it covers phone theft.*
5. **Ask for the IMEI to be blacklisted** through the complaint, and keep a copy of the record.
6. **Secure accounts:** change your Google password, sign the device out of Gmail, WhatsApp, Facebook and Baridimob/banking apps, and warn contacts about scam messages.
7. **Don't confront the thief** or buy the phone back from a Facebook seller; share the location with the police instead.

**In-app content to build**

- Each step as a card with a "done" tick, a call button and an offline explanation in AR/FR/EN.
- A printable declaration pre-filled from the vault: owner, model, IMEI(s), serial, purchase date, time and place of theft.
- A list of police and gendarmerie contacts. Start with national numbers; add per-wilaya data only from official sources.

## Architecture

The backend is a Supabase project (free tier) that serves two Android apps. Clients only *read* entitlement and *create* requests. Every grant of access is written by Postgres functions or edge functions using the service role.

| Component | Tech | Job |
| --- | --- | --- |
| User app `app/` | Kotlin, Compose, Material 3, Hilt, Room + SQLCipher, CameraX, WorkManager, `supabase-kt` | Three pillars, sign-up, trial, ads, CCP request |
| Admin app `admin/` | Kotlin, Compose, `supabase-kt` | Review receipts, approve or reject, extend, audit |
| Shared `core/` | Kotlin module | Models, API client, entitlement verifier, i18n strings |
| Auth | Supabase Auth (email + password, email OTP verification) | Accounts; admin flag lives in `app_metadata`, which users cannot edit |
| Database | Postgres + Row Level Security on every table | Profiles, entitlements, payment requests, ad rewards, audit log |
| Storage | Private bucket `receipts` | Receipt images; signed URLs for the admin only |
| Edge functions | Deno/TypeScript | `start-trial`, `admob-ssv`, `review-payment`, `entitlement-token`, `send-alert` |
| Email | Transactional provider with a free tier (e.g. Resend or Brevo) called from `send-alert` | Intruder alerts and payment-status emails |
| Ads | Google AdMob rewarded ad unit with server-side verification (SSV) | 24 h unlock |
| Device integrity | Play Integrity API (`play` flavour); hashed `ANDROID_ID` + install ID (`direct`) | Limits the trial to once per device |
| CI | GitHub Actions | Lint, unit tests, `supabase db test` (pgTAP), build both flavours and the admin APK |

**Offline Premium:** the app caches a short-lived entitlement token, an Ed25519-signed JWT from `entitlement-token`, valid until `min(expires_at, now + 7 days)`. The app checks the signature against a public key bundled in the app, so intruder capture keeps working when the thief has no data connection. Editing local storage cannot extend access, because the token is signed.

**Free-tier limits:** Supabase pauses inactive free projects and caps database and storage size, so check the current limits. Compress receipts to 300 KB or less and delete them 90 days after review.

## Access and payment flow

Access is computed, never stored as a flag. A user is Premium while at least one row in `entitlement_grants` has `starts_at <= now() < expires_at`. Trial, ads, payments and admin extensions all add rows, and nothing on the client can add one.

**Trial (30 days, once)**

1. After email verification, the app calls `start-trial` with a device token: the Play Integrity token on `play`, or a hashed `ANDROID_ID` plus install UUID on `direct`.
2. The function refuses if this user or this device hash already had a trial, or if integrity fails on `play`.
3. Otherwise it inserts a `trial` grant from now to now + 30 days, records the device hash in `trial_devices`, and writes `audit_log`.

**Rewarded ad (24 h)**

1. The app loads an AdMob rewarded ad, setting SSV `user_id` to the Supabase user id and `custom_data` to a one-time nonce from `ad_nonces`.
2. AdMob calls `admob-ssv`. The function verifies the ECDSA signature with AdMob's public keys (cached up to 24 h), rejects a reused `transaction_id` or nonce, and refuses if the user got an ad grant in the last 20 h.
3. It inserts an `ad` grant for now to now + 24 h. The app polls `entitlement-token` for up to 30 s and never grants access from the client-side reward callback.

**CCP payment (`direct` flavour only)**

1. The user signs in and picks a plan from `plans` (monthly or yearly).
2. The app shows the owner's CCP details from `app_config` (account number, key, holder name; editable in the admin app). It also shows a unique **reference code** such as `HZ-7F3K2` to write in the transfer's purpose or remark.
3. The user pays at the post office or by BaridiMob, then either:
   - uploads a photo of the receipt in the app (compressed, to `receipts/{user_id}/{request_id}.jpg`), or
   - taps *Send by email / Telegram / WhatsApp*. This opens `mailto:`, `t.me/<owner>` or `wa.me/<owner>` with a prefilled message containing the reference code and account email, and creates the request with `channel` set to that app.
4. The request is created as `pending` through RPC `create_payment_request(plan_id, channel)`. A user can have at most one pending request.
5. The owner reviews it in the admin app against the CCP statement (amount and reference code), then approves or rejects through `review-payment`.
6. **Approve** atomically sets `approved`, inserts a `payment` grant (extending from the later of now or the current expiry), writes `audit_log`, and emails the user. **Reject** sets `rejected` with a reason shown in the app.

**Request states:** `pending` → `approved` | `rejected` | `cancelled` (by the user, only while pending). No other transitions are allowed, and the database enforces this.

## Security

The rule agents must never break: **no client, including the admin app, can change a request's status or grant access by writing to a table.** Status changes happen only inside `SECURITY DEFINER` functions that the `authenticated` and `anon` roles cannot execute. Those functions are called by edge functions that first verify the caller.

**Hard requirements**

1. RLS is enabled on every table, with no permissive `UPDATE` or `DELETE` policy for `authenticated` on `payment_requests`, `entitlement_grants`, `trial_devices` or `audit_log`.
2. `REVOKE INSERT, UPDATE, DELETE` on those tables from `anon` and `authenticated`. Users create requests only through the RPC `create_payment_request`, which forces `user_id = auth.uid()` and `status = 'pending'`.
3. A trigger on `payment_requests` rejects any transition other than `pending→approved|rejected|cancelled`. It also rejects any change to `user_id`, `plan_id` or `amount_da` after insert.
4. **Admin identity:** `auth.jwt()->'app_metadata'->>'role' = 'admin'`. `app_metadata` can only be set with the service role (once, by the owner from the Supabase dashboard). Admin actions also require MFA: the JWT claim `aal = 'aal2'` (Supabase TOTP).
5. The **service-role key exists only in edge-function secrets.** It is never in either APK, the repo or CI logs. The admin app signs in as a normal user with the admin claim.
6. `review-payment` checks the JWT, the admin role and `aal2`, then calls `review_payment_tx` with the service role. That one transaction updates the request, inserts the grant and writes `audit_log`. It is idempotent per `request_id`.
7. **Storage:** the `receipts` bucket is private. Users may insert only under `{auth.uid()}/`, as JPEG or PNG of 1 MB or less, and may read only their own files. The admin views receipts through 5-minute signed URLs issued by an edge function.
8. **Rate limits:** one pending request per user, five requests per day, and `start-trial` and `admob-ssv` deduplicated by device hash, nonce and `transaction_id`.
9. `audit_log` is insert-only: no update or delete for anyone, with the actor, action, target, before/after JSON and timestamp.

**Schema sketch (agents refine it in WP1)**

```sql
create type req_status as enum ('pending','approved','rejected','cancelled');
create type grant_source as enum ('trial','ad','payment','admin');

create table plans (id text primary key, days int not null, amount_da int not null, active bool default true);
create table app_config (key text primary key, value jsonb not null);  -- ccp_account, ccp_key, holder, telegram, whatsapp, email

create table payment_requests (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users on delete cascade,
  plan_id text not null references plans,
  amount_da int not null,
  reference_code text not null unique,
  channel text not null check (channel in ('upload','email','telegram','whatsapp')),
  receipt_path text,
  status req_status not null default 'pending',
  reviewer_note text,
  created_at timestamptz default now(), reviewed_at timestamptz, reviewed_by uuid
);
create unique index one_pending_per_user on payment_requests(user_id) where status = 'pending';

create table entitlement_grants (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users on delete cascade,
  source grant_source not null, ref_id uuid,
  starts_at timestamptz not null, expires_at timestamptz not null check (expires_at > starts_at)
);

alter table payment_requests enable row level security;
alter table entitlement_grants enable row level security;
create policy own_requests_read on payment_requests for select using (user_id = auth.uid());
create policy own_grants_read  on entitlement_grants for select using (user_id = auth.uid());
revoke insert, update, delete on payment_requests, entitlement_grants from anon, authenticated;
```

**Proof required:** pgTAP tests (in `supabase/tests/`) showing that an ordinary user signed in through the API **cannot**:

- update `status`;
- insert into `entitlement_grants`;
- read another user's rows or receipts;
- execute `review_payment_tx`;
- start two trials from one device.

An admin without `aal2` must also be refused. CI fails if any of these tests fail.

## Privacy, legal and Play policy

The CCP flow cannot ship inside the Play Store version. That is why there are two flavours. This is not legal advice; the owner should confirm the ANPDP points with a lawyer before launch.

**Google Play payments rule**

- Apps distributed on Play that take payment for in-app features must use Google Play's billing system. Leading users to other payment methods is prohibited, including through the store listing and in-app promotions ([Play Payments policy](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en)).
- The exceptions, such as alternative billing and external links, are programmes for specific regions like the US and the EEA, not Algeria ([billing choice programs](https://support.google.com/googleplay/android-developer/answer/17161464?hl=en)).
- Outside the app, developers may tell users about other ways to pay, for example by email ([Play FAQ](https://support.google.com/googleplay/android-developer/contact/ppa)).
- **Therefore, the `play` flavour:**
  - has no CCP screen, price, link or wording, and no "get Premium on our website" text;
  - lets a user sign in to an account that was activated elsewhere. Play describes "consumption-only" apps, where nothing can be bought inside the app ([Payments policy FAQ](https://support.google.com/googleplay/android-developer/answer/10281818)). *That this covers us is the owner's reading; re-check before submitting.*
- **The `direct` flavour** (website APK) carries the CCP flow. Users must allow installs from unknown sources, and Play Protect may warn them. The owner should check Google's current Android developer-verification rules for apps installed outside Play.
- **Both flavours:**
  - device-admin use is disclosed before activation;
  - no hidden icon or stealth mode;
  - the Data safety form lists account email, payment receipts, device identifiers and ad data.

**Algeria, Law 18-07 (amended by Law 11-25 in 2025)**

- The backend now stores personal data: emails, device hashes, and receipts that show names and CCP numbers. Plan an **ANPDP declaration** before public launch.
- Supabase hosting is outside Algeria, so the cross-border transfer rules apply. Pick the EU region nearest Algeria and record this in the declaration.
- **Intruder photos and locations are never stored on the server.** `send-alert` relays them to the owner's email and keeps no copy; logs hold no image data.
- **Retention:** receipts deleted 90 days after review; rejected or cancelled requests anonymised after 1 year; account deletion in-app removes all rows and files.
- The privacy policy and terms are in AR/FR/EN and reachable in-app and on the website. Onboarding says the app is for the user's own phone, and that intruder photos must not be posted publicly.

## Agent work packages

There are 10 packages; do them in order. WP1-WP2 (backend) and WP3 (offline app) can run in parallel after WP0. A package is done only when every *Done when* item is verified by a test or a recorded manual check in `docs/verification/WPn.md`. Steps marked **\[owner\]** need Amine; agents stop and ask.

- [ ] **WP0: Repo and scaffolding**
  - Gradle multi-module `core/`, `app/` (flavours `play`, `direct`), `admin/`; `supabase/` folder; GitHub Actions CI; string resources `en`, `fr`, `ar` (RTL).
  - *Done when:* CI builds `playRelease`, `directRelease` and `admin`; the lint and unit test tasks pass; a Compose screenshot test renders the home screen in Arabic RTL.
- [ ] **WP1: Database and security**
  - Migrations for every table in Security; RLS; RPCs; transition trigger; storage policies; seed `plans` and `app_config` placeholders.
  - *Done when:* `supabase db reset` runs clean, and every pgTAP test listed under Security passes in CI.
  - **\[owner\]** Create the Supabase project (EU region), set the secrets, and set `app_metadata.role = admin` on the owner account.
- [ ] **WP2: Edge functions**
  - Functions: `start-trial`, `admob-ssv`, `entitlement-token`, `review-payment`, `receipt-url`, `send-alert`.
  - *Done when* Deno tests prove:
    - a forged or replayed SSV is rejected;
    - a non-admin or `aal1` admin gets 403 from `review-payment`;
    - approving twice creates one grant;
    - a second trial from the same device is refused;
    - the token verifies with the bundled public key;
    - `send-alert` stores no image.
- [ ] **WP3: Free pillars (offline)**
  - Vault (Room + SQLCipher, key in Android Keystore), IMEI entry with Luhn check, proof photos, security checklist with OEM deep links, "Stolen!" cards from `assets/steps.{lang}.json`, emergency-number call buttons.
  - *Done when:* everything works in airplane mode; the vault DB file cannot be opened with plain `sqlite3`; UI tests cover the three languages.
- [ ] **WP4: Accounts and entitlement**
  - Sign-up and sign-in with email verification, trial start, token cache, a `PremiumGate` used by every Premium feature.
  - *Done when:* changing the device clock, editing SharedPreferences or swapping the token payload does not unlock Premium (tests); an expired token locks Premium; signed-out users still have the free pillars.
- [ ] **WP5: Intruder capture**
  - Device-admin receiver, configurable failed-attempt threshold, CameraX capture in a foreground service, location, `WorkManager` queue calling `send-alert`, intruder gallery.
  - *Done when:* the instrumented test passes on an emulator. **\[owner\]** Run 20 manual trials each on a Samsung, a Xiaomi/Redmi and an Oppo/Realme, with at least 90% captured; record results per Android version.
- [ ] **WP6: Rewarded ads**
  - AdMob SDK, consent (UMP), rewarded unit with SSV `user_id` and nonce, "Unlock 24 h" button, polling for the grant.
  - *Done when:* no Premium is granted from the client callback (code review plus test); test ad units are used in debug builds.
  - **\[owner\]** Create the AdMob app and rewarded unit, and set the SSV URL to `admob-ssv`.
- [ ] **WP7: CCP payment flow (`direct` only)**
  - Plan picker, CCP details from `app_config`, reference code, receipt upload (compressed to 300 KB or less), email/Telegram/WhatsApp intents, request status screen.
  - *Done when:* a CI check fails if the `play` APK or its resources contain the strings `CCP`, `BaridiMob`, the payment screen class, or the owner's CCP number; uploads over 1 MB or of the wrong type are refused server-side.
- [ ] **WP8: Admin app**
  - Admin sign-in with mandatory TOTP enrolment, pending list sorted oldest first, receipt viewer via signed URL, approve or reject with note, user search by email or reference code, manual extend, audit log view, `app_config` editor.
  - *Done when:* a non-admin account cannot get past sign-in; every action shows up in `audit_log`; the admin APK contains no service-role key (CI secret scan).
- [ ] **WP9: PDFs, polish, release**
  - Phone ID card and declaration PDFs (AR/FR), privacy policy and terms pages, website download page for `direct`, Play listing for `play` in three languages, Crashlytics (opt-in).
  - *Done when:* native AR and FR reviewers sign off; the Play pre-launch report shows no crashes; a release checklist exists in `docs/release.md`.
  - **\[owner\]** ANPDP declaration, Play developer account, closed-testing testers.

## Rules for coding agents

Copy this section into the repo as `AGENTS.md` (and `CLAUDE.md`) in WP0.

**Repo layout**

```
/core      shared Kotlin: models, Supabase client, PremiumGate, token verifier
/app       user app, flavours play | direct  (src/direct/ holds ALL payment code)
/admin     admin app
/supabase  migrations/, functions/, tests/ (pgTAP), seed.sql
/docs      verification/WPn.md, release.md, decisions.md
```

**Always**

- Work on one work package per branch (`wp3-vault`) and open a PR with the *Done when* evidence. Never push to `main`.
- Change the database only through new migration files. Never edit a migration that is already merged.
- Put every user-facing string in `values/`, `values-fr/` and `values-ar/`; no hard-coded text. Check layouts in RTL.
- Keep payment code in `app/src/direct/`, and keep `play` building without it.
- Write tests first for anything touching access: RLS, RPCs, edge functions, `PremiumGate`.
- Record any choice not covered by this spec in `docs/decisions.md` with one line of reasoning.

**Never**

- Never put the Supabase service-role key, AdMob SSV logic or any secret in an APK, the repo or logs.
- Never add an `UPDATE` or `INSERT` policy that lets `authenticated` touch `payment_requests.status`, `entitlement_grants`, `trial_devices` or `audit_log`.
- Never grant Premium from client-side code paths, including the ad reward callback, a debug flag in release builds, or a cached boolean.
- Never upload intruder photos, vault data, IMEIs or proof photos to storage, and never log them.
- Never add stealth features: a hidden icon, a disguised app name, or concealed notifications.
- Never put CCP, payment or website-purchase wording in the `play` flavour.
- Never invent official procedures or phone numbers. Use only the steps in the *Police and operator steps* section; anything else waits for the owner.

**Stop and ask the owner** when a task needs an account, payment, real device testing, legal text, or a change to prices, CCP details or this spec.

## Risks and open decisions

The biggest risks are capture reliability on Xiaomi and Oppo/Realme phones, and installs being lower for the website APK than for Play.

| Risk | Impact | Mitigation |
| --- | --- | --- |
| Intruder photo fails on OEM skins | High | WP5 device trials early; OEM battery onboarding; the free pillars still deliver value |
| Play flags the `play` flavour for payment steering or device admin | High | No CCP wording (CI check); transparent device-admin disclosure; no stealth features |
| Users won't sideload the `direct` APK | Medium | Rewarded ads and trial on Play; clear install guide on the website; signed APK with published SHA-256 |
| Fake or reused CCP receipts | Medium | Unique reference code per request; owner checks the CCP statement before approving; one pending request per user |
| Trial abuse with new accounts | Medium | Trial tied to device hash + Play Integrity; email verification required |
| Supabase free tier pauses or fills up | Medium | Receipt compression and deletion; upgrade path documented; weekly health check |
| Manual approval doesn't scale | Low now | Admin push notification on new requests; target review within 24 h; revisit if more than 30 a day |
| ANPDP or data-transfer non-compliance | Medium | Declaration before public launch; minimal data; no intruder photos stored |

**Open decisions for the owner**

- [ ] App name and the website domain for the `direct` APK
- [ ] Final prices (suggested: 300 DA per month, 2,500 DA per year)
- [ ] Which contact channels to show: email, Telegram, WhatsApp (handles go in `app_config`)
- [ ] Ship the `play` flavour at launch, or `direct` only at first
- [ ] Transactional email provider (Resend or Brevo) and the sender domain

## Sources

- [Google Play: Payments policy](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en) · [Payments policy FAQ](https://support.google.com/googleplay/android-developer/answer/10281818) · [Payments FAQ (outside-app communication)](https://support.google.com/googleplay/android-developer/contact/ppa) · [Billing choice programs by region](https://support.google.com/googleplay/android-developer/answer/17161464?hl=en)
- [AdMob: rewarded ads server-side verification (Android)](https://developers.google.com/admob/android/ssv) · [Setting up SSV](https://support.google.com/admob/answer/9603226)
- [Maghreb Émergent: IMEI and shared operator blacklist](https://maghrebemergent.news/fr/en-cas-de-vol-le-code-imei-peut-vraiment-sauver-votre-smartphone/)
- [Radio Algérie/APS: emergency numbers 1055, 1548, 17](https://news.radioalgerie.dz/fr/node/65354) · [Visa Algérie: 1548 for online fraud](https://www.visa-algerie.com/?p=103409)
- [TSA Algérie: police advice and invoice request](https://www.tsa-algerie.com/?p=111687)
- [Gendarmerie nationale (MDN): services incl. pré-plaintes](https://www.mdn.dz/site_cgn/sommaire/archive/archive_fr.php)
- [Google: Android theft protection](https://support.google.com/android/answer/15146908) · [Android: device administration](https://developer.android.com/work/device-admin) · [CrookCatcher help: OEM battery limits](https://crookcatcher-website.pages.dev/help)
- [Osiris: Algeria's 2026 rules on publishing images](https://osiris.sn/l-algerie-durcit-les-regles-de-publication-des-images-sur-les-plateformes.html)
