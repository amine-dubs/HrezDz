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

Status after the follow-up work the same day.

| # | Severity | Finding | Status |
|---|----------|---------|--------|
| 1 | High | Anyone could use up the daily mail quota with code emails: limits were in memory and keyed on values the caller chooses. | Fixed and deployed: limits per address, network address and install, a cap of 100 code emails a day, counters kept in Postgres. |
| 2 | High | Unlimited guesses at the 6-digit code by sending a new install ID each time; a guessed token could send mail to the victim. | Fixed and deployed: 10 guesses an hour per address, 8-digit codes, JPEG attachments only, daily cap per address. |
| 3 | Medium | A release build used the debug key when the keystore was missing. | Fixed: the output is left unsigned. |
| 4 | Medium | No app lock: anyone holding the unlocked phone can open Hrez, turn the alarm off, delete photos or erase. | Fixed, not yet tested on a phone: the screen lock is asked for before turning the alarm or intruder photo off, changing the alarm sound or the alert email, deleting an intruder photo, removing device admin and erasing. A phone with no screen lock is not asked. |
| 5 | Medium | A proof photo could stay unencrypted in the cache, and be lost, if the screen was recreated while the camera was open. | Fixed: screen state is saved, leftovers are removed at start. |
| 6 | Medium | A thief could turn the alarm down with the volume button. | Fixed: volume is put back to maximum while it sounds. |
| 7 | Low | Plain HTTP was allowed on Android 8.0 and 8.1. | Fixed: network security config, HTTPS only. |
| 8 | Low | Android 12+ device transfer copied the install ID, so one code could be redeemed twice. | Fixed: nothing is backed up or transferred. |
| 9 | Low | "Erase everything" also erased a paid ad-free period. | Fixed: Premium time and its install ID are kept. |
| 10 | Low | The test-device id of the developer's phone was built into release files. | Fixed: only with `-PtestAds=true`. |
| 11 | Low | Premium is decided on the phone, so a rooted phone can fake it. A clock set ahead and then corrected locks Premium until real time catches up. | Accepted (see `docs/decisions.md`). |
| 12 | Low | The email token never expires; changing `HMAC_SECRET` revokes all tokens. | Accepted for now. |
| 13 | Info | Commits show the author's personal email address publicly. | Open: use a GitHub no-reply address for new commits. |

## Release checklist
1. Test the API 36 build on a real phone: intruder photo, thief alarm with the app closed, proof photo while rotating.
2. License stays source-available (owner's choice). Wording says the source code is public, never "open source".
3. The Play build has no activation-code box; codes work only in the website APK.
4. Back up `owner-keys/` (activation key and keystore).
5. Set real AdMob ids in `local.properties`; builds use Google test ads until then.
6. Host `website/privacy.html` and fill in Play Data Safety as `docs/OWNER.md` describes.
