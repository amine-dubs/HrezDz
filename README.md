# Hrez — phone safety, small and open to read

Prepare, catch, act. Hrez helps you before and after a phone is stolen.

- **Prepare:** an encrypted vault for your IMEI numbers, proof-of-purchase photos, a printable declaration and a checklist.
- **Catch:** after wrong unlock attempts, a front-camera photo (plus optional rear surroundings shot and break-in photo on unlock), last known location, optional email/Telegram/folder alerts, and a loud "thief" alarm (Premium).
- **Act:** a step-by-step guide for a stolen phone, with police numbers for more than 200 countries and territories, plus a printable theft declaration PDF (optionally with evidence photos).

Languages: Arabic, Urdu and Persian (RTL), English, French, Spanish, Portuguese, German, Italian, Turkish, Hindi, Bengali, Filipino, Indonesian, Chinese, Russian, Japanese, Korean, Vietnamese, Thai, Polish, Dutch and Swahili.

## Light, and open to check
- **Small:** one Android app of only a few megabytes, plus a tiny email relay.
- **Event-driven, no polling.** Android wakes Hrez only on failed unlocks, and a `BOOT_COMPLETED` receiver runs once after the first unlock following a reboot (to restore the optional "If found" notice, expiry reminders, and optional reboot/SIM-change alerts). Optional `READ_PHONE_STATE` stores only a local hashed SIM fingerprint when SIM-change alerts are enabled.
- **No account, no sign-up.** The vault, the guide and the alarm work offline.
- **Public source code:** the app and its server are all in this repository, so you can check what they do.

## Privacy by design
Your vault, photos, email settings and optional Telegram bot token stay on your phone, encrypted with a key that never leaves it. Intruder photos leave the phone only if you enable email alerts, your own Telegram bot, or auto-backup to a folder you choose (saved there as standard JPEGs under that folder/app's rules). The vault leaves it only in a backup file you make, locked with your password. There are no accounts and no user database.
The only server is a tiny relay (`supabase/functions`) that forwards an alert email. It stores no photo, location or address: only request
counters under a scrambled (keyed hash) form of the address, network address and random install ID, for up to a day, to limit abuse.
The email itself goes through Brevo, a delivery service with its own privacy policy. Optional Telegram alerts go straight from your phone to Telegram's Bot API. Ads come from Google AdMob.
Read the code to check this: `app/src/main/kotlin/dz/hrez/app/data`, `catcher`, and `supabase/functions`.
The privacy policy is in `website/privacy.html`.

## Free with ads, subscription, or ad-free code
The free version shows family-safe ads; watching 3 short ads unlocks 7 days of core Premium features (intruder photo, alert, thief alarm).
There are two builds:
- **Google Play build (`play`):** adds optional Google Play Billing monthly/yearly subscriptions (ad-free, back-camera shot, and intruder photos in the police PDF, with a 7-day free trial on yearly).
- **Website APK (`direct`):** contains zero Play Billing code and can also be made ad-free with a code signed by the owner (ECDSA P-256, one install, one use).

## Build (for reading and personal use)
Android Studio or Gradle, JDK 17. Create `local.properties` with your own values:

    SUPABASE_URL=...      SUPABASE_KEY=...  (publishable key)
    ADMOB_APP_ID=...      ADMOB_REWARDED=...   ADMOB_BANNER=...   (optional, defaults to Google test ads)

    gradle :app:assembleDirectDebug     # or :app:bundlePlayRelease

Release outputs stay unsigned unless you add your own keystore in `owner-keys/`.

Tests: `gradle :app:testDirectDebugUnitTest` and `node --experimental-strip-types --test supabase/tests/functions.test.ts`.

## Contact and feedback
Bugs, ideas and questions: [open an issue](https://github.com/amine-dubs/HrezDz/issues), or write to
[hrezappofficial@gmail.com](mailto:hrezappofficial@gmail.com) · [Instagram](https://instagram.com/aminedubs) ·
[Telegram](https://t.me/aminedubs) · [GitHub](https://github.com/amine-dubs).
Please report security problems by email first.

## License
Source-available, not open source. You can read it and build it for yourself, but you may not redistribute it,
remove the ads or premium checks from shared builds, or use the Hrez name and logo. See [LICENSE](LICENSE).
