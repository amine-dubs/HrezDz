# Security review and release check (12 December 2026)

Scope: every file in this repository at commit 663bcac, all 15 commits of history, and a read-only look at the live
Supabase project (tables, edge functions, security advisor). Nothing was changed on Supabase or Brevo.

## Good news first
- **No secrets in the repository or its history.** No Supabase service key, Brevo key, HMAC secret, signing keystore
  or activation private key was ever committed. `owner-keys/`, `local.properties` and `.env` are ignored. The AdMob ids in
  the code are Google's public test ids. Nothing needs rotating because of the repository.
- **Subscription status cannot be changed on a server, because there is none.** Premium lives encrypted on the phone and
  ad-free comes from codes signed with the owner's ECDSA key. The live Supabase project has no tables, and its security
  advisor reports nothing. The old payments backend is only in `supabase/_archive-payments/` and is not deployed.
- **Phone data is well protected.** Vault, proof photos, intruder photos and the alert email are AES-256-GCM encrypted with a
  non-exportable Android Keystore key. `allowBackup` is off. Device admin is limited to `watch-login`. The FileProvider and
  services are not exported, the device-admin receiver requires `BIND_DEVICE_ADMIN`, and PendingIntents are immutable.

## Findings

| # | Severity | Finding | Where | Status |
|---|----------|---------|-------|--------|
| 1 | High | Anyone could make the relay send verification emails to many addresses. Limits were in memory and keyed only on values the caller chooses, so a script could use up the Brevo daily quota. Real intruder alerts then fail for every user, and Brevo may suspend the sender for spam. | `supabase/functions/verify-email/index.ts` | Reduced: per-IP limit and a per-instance cap of 30 code emails an hour. Still needs a persistent counter (see below). |
| 2 | High | The 6-digit code could be guessed without limit, because the verify limit was per install ID and the caller picks the ID (a new ID per guess). No code request is even needed. A guessed token lets anyone send emails with an attached file to the victim's address from the Hrez sender. | `verify-email/index.ts`, `send-alert/index.ts` | Reduced: verify is also limited per email and per IP, and send-alert only attaches JPEGs. Persistent limits still needed. |
| 3 | Medium | A release build silently uses the debug key when `owner-keys/keystore.properties` is missing, so a website APK could ship with the wrong key and later updates would not install over it. | `app/build.gradle.kts` (signingConfig fallback) | Open: make release builds fail without the keystore. |
| 4 | Medium | No app lock. Anyone holding the unlocked phone can open Hrez, turn off the alarm and photos, delete intruder photos or wipe everything. | `ui/CatchTab.kt`, `ui/MoreTab.kt` | Open: ask for the screen lock (BiometricPrompt with device credential) before those actions. |
| 5 | Low | Premium and the ad reward are decided on the phone, so a rooted user can fake them. Accepted trade-off in `docs/decisions.md`. Side effect: if the phone's clock was once set into the future and then corrected, premium (paid ad-free too) stays locked until real time catches up. | `data/Entitlement.kt` | Open: consider not locking `adFreeUntil` on clock rollback, only the trial. |
| 6 | Low | Plain HTTP was allowed on Android 8.0 and 8.1 (minSdk 26). | `AndroidManifest.xml` | Fixed: network security config, HTTPS only. |
| 7 | Low | On Android 12+, `allowBackup="false"` does not stop phone-to-phone transfer. The install ID would be copied while the used-code list (encrypted) would not, so one activation code could be redeemed twice. | `AndroidManifest.xml` | Fixed: `data_extraction_rules.xml` excludes everything. |
| 8 | Low | The email token never expires; the only way to revoke tokens is to change `HMAC_SECRET`, which revokes all of them. | `verify-email/index.ts` | Open, acceptable for now. |
| 9 | Info | A proof photo taken with the camera sits unencrypted in the cache for a moment before it is compressed and encrypted. | `ui/VaultTab.kt` | Acceptable; deleted right after. |

### Persistent rate limits (findings 1 and 2)
Edge function instances are short-lived, so in-memory counters reset often. To make the limits hold:
1. Keep a small table of `sha256(key)` and counts per hour (no emails stored in clear), written by the functions with the
   service role, with row-level security on and no policies for `anon`. Or use a hosted counter such as Upstash Redis.
2. Set a daily cap for code emails well below the Brevo daily quota, so alerts always have room.
3. Turn on Brevo's notification for unusual sending volume.

## Release checklist
1. **Target API level (blocker for Play).** `targetSdk = 34`. Since 31 August 2026 Google Play requires new apps to target
   Android 16 (API 36). Raise `compileSdk` and `targetSdk` to 36 and retest the camera service, alarm service and
   exact alarms on a real phone.
2. Redeploy `verify-email` and `send-alert` after merging (the live ones are version 1, without these fixes).
3. License: kept as source-available (owner's choice, 12 December 2026). Wording says the code is public on GitHub, never "open source".
4. Fix finding 3 before building the website APK; back up `owner-keys/` (activation key and keystore).
5. Set real AdMob ids in `local.properties`; builds use Google test ads until then.
6. Host `website/privacy.html` and fill in Play Data Safety as `docs/OWNER.md` describes.
7. Build was not run in this review (no Android SDK here): run `gradle :app:assembleDirectDebug` and the unit tests.
