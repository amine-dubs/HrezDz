- 2026-12-10: Intruder alert email is sent straight from the phone through Gmail SMTP (smtp.gmail.com:465, TLS, host name verified) with a user-created app password for a separate sender Gmail account, stored encrypted by the Android Keystore. Reason: the Supabase `send-alert` path needs accounts the owner has not created yet; this works now with no backend. The password never ships in the APK. Trade-off: the app password gives full access to the sender account, so the sender must be a throwaway account. Retry on no-network uses WorkManager (runs only when connected). Replace with `send-alert` once the backend exists.
- 2026-12-10: First usable build is a single `app` module (no Hilt/Room/Supabase); `core/` and `admin/` come with accounts and payments.

## 2026-12 — Local entitlement, ads, Supabase email relay (supersedes Gmail SMTP)
- No user data on any server. Trial/ads/premium state lives encrypted on the phone (`ent.enc`).
- 3 rewarded ads = 7 days premium (no stacking). Reward is granted client-side (no server-side verification, because there is no backend data by design). Trade-off: a rooted user can fake it; accepted.
- Paid ad-free: owner-signed activation codes (ECDSA P-256, bound to a 10-char install ID, single use). Private key in `owner-keys/` (gitignored, back it up). Reinstall = new ID = new code needed.
- Clock rollback guard: premium locks if the clock moves back more than 10 min behind the last time seen.
- Flavours: `direct` has contact-to-pay (WhatsApp/Telegram/email from build properties); `play` has none and no payment wording (Play payments policy).
- Email alerts: Supabase edge functions `verify-email` + `send-alert` relay via Brevo, store nothing. Proof of verified email is a stateless HMAC token. Best-effort in-memory rate limits only (instances are ephemeral).
- Old payments/entitlement backend moved to `supabase/_archive-payments/`.
- Brevo (email provider) is a third-party processor: our relay stores/logs nothing, but Brevo may keep delivery records. Disclosed in privacy policy; list it in Play Data Safety (photos/location shared with a service provider, optional feature). Users who skip email keep photos on the phone only.

## Thief alarm, photo and email are all Premium (changed again)
The owner decided the thief alarm is a Premium feature and is OFF by default. Without Premium the switch refuses to turn on and says so (toast plus a note under the switch). The receiver also checks Premium, so an expired trial stops the siren from starting.
Earlier the alarm was free (it needs no server); that was reversed on the owner's request.
It starts on the 3rd wrong attempt in a row (a phone test showed an attempt can go uncounted, so a 4th-attempt rule was too late).
If Android refuses to start the sound service from the background it falls back to an alarm-clock entry, then to a short siren from the lock-screen event itself.

## Name and package id
Brand stays "Hrez" (حرز, amulet) for a global audience: nobody else uses it, and the store title carries the keywords ("Hrez: Anti-Theft Phone Alarm").
The Play package id is neutral: `app.hrez` (the Kotlin namespace stays `dz.hrez.app`, which only affects source code). It cannot change after the first Play upload.
Wrong-attempt counters only add up inside a 10 minute window, because fingerprint and face unlocks never tell a device-admin app that the phone was opened.
The siren also stops on any unlock (the service listens for ACTION_USER_PRESENT).

## Public source, contacts and security pass (December 2026)
We say "public source code", not "open source": the licence forbids redistribution and removing ads.
Feedback links (email, GitHub, Instagram, Telegram) are in both builds. The activation-code box and asking for a code are only in the website APK: Play requires its own billing for anything that unlocks features.
Email codes are 8 digits and the relay limits guesses per address: with 6 digits and a limit per install ID only, someone could guess a code for any address by changing the ID.
"Erase everything" keeps Premium and ad-free time with its install ID, so a paid code is not lost.
Relay limits are stored in Postgres as keyed hashes with counts (no addresses), so they survive restarts.
Both builds target API 36, which Play requires for new apps.

## Vault backup (December 2026)
The vault key cannot leave the phone, so a stolen phone took the vault with it. The owner can now make one backup file, locked with a password (AES-256-GCM, PBKDF2-HMAC-SHA256 with 600,000 rounds), and restore it in Hrez on any Android phone. It is free.
No server: holding IMEIs and invoices would mean accounts, legal duties and a leak risk.
A file saved on the phone itself does not count as backed up. Only known cloud apps do, or a copy the owner says was sent.
A forgotten password cannot be recovered. Restoring only adds: phones already in the vault are not changed.

## Alarm accents and countries (December 2026)
Hrez is for the whole Arab world, with the Gulf first. Elsewhere it should not look like an Arab app: the Arabic accents open the sound list only when the app is in Arabic or the country's voice is Arabic. Everyone else sees the suggested voice, sirens, languages from A to Z, then the accents. The same rule decides whether حرز appears under the name at the top. The alarm speaks nine Arabic accents and standard Arabic. Until the owner picks one, the voice follows the main language of the country, taken from the mobile network, then the SIM, then the phone's region. Palestinian networks are reported by Android under Israel's code, so that code is read as Palestine; Israel is not in the list. If that language has no voice, the phone's own language is used, then English.
The voice shouts "thief", then "this is not his phone", which stays true when the phone was only borrowed or lost.
Police numbers come from `Country.kt`. Each was given by at least two of three sources: the UK government's travel advice, Wikipedia and libphonenumber. Where they disagree (Libya, for example), the app shows 112 instead of a guess.
`tools/make-alarms.py` builds the sounds. The sirens are computed. The voices were made with a speech tool whose terms let us use the result in an app. Loudness comes from the pitch and the shouting, not from clipping: clipped versions were rejected as unpleasant.

## App languages (December 2026)
The app is in 23 languages: Arabic, English, French, Spanish, Brazilian Portuguese, German, Italian, Turkish, Urdu, Hindi, Bengali, Filipino, Indonesian, Chinese (simplified), Russian, Japanese, Korean, Vietnamese, Persian, Thai, Polish, Dutch and Swahili. The list is `Locales.all`, used by the menu and the first-start screen. A test checks that every language has every text with the same placeholders. Each of these languages also has an alarm voice.
