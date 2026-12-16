# Hrez — phone safety, small and open to read

Prepare, catch, act. Hrez helps you before and after a phone is stolen.

- **Prepare:** an encrypted vault for your IMEI numbers, proof-of-purchase photos, a printable declaration and a checklist.
- **Catch:** after wrong unlock attempts, a front-camera photo and the last known location, an optional email alert, and a loud "thief" alarm (Premium).
- **Act:** a step-by-step guide for a stolen phone, with police numbers for more than 200 countries and territories.

Languages: Arabic, Urdu and Persian (RTL), English, French, Spanish, Portuguese, German, Italian, Turkish, Hindi, Bengali, Filipino, Indonesian, Chinese, Russian, Japanese, Korean, Vietnamese, Thai, Polish, Dutch and Swahili.

## Light, and open to check
- **Small:** one Android app of only a few megabytes, plus a tiny email relay.
- **Nothing runs in the background.** Android wakes Hrez only when a wrong unlock code is typed.
- **No account, no sign-up.** The vault, the guide and the alarm work offline.
- **Public source code:** the app and its server are all in this repository, so you can check what they do.

## Privacy by design
Your vault, photos and alert email stay on your phone, encrypted with a key that never leaves it. An intruder photo leaves the phone only if you turn on the email alert. The vault leaves it only in a backup file you make, locked with your password. There are no accounts and no user database.
The only server is a tiny relay (`supabase/functions`) that forwards an alert email. It stores no photo, location or address: only request
counters under a scrambled (keyed hash) form of the address, network address and random install ID, for up to a day, to limit abuse.
The email itself goes through Brevo, a delivery service with its own privacy policy. Ads come from Google AdMob.
Read the code to check this: `app/src/main/kotlin/dz/hrez/app/data`, `catcher`, and `supabase/functions`.
The privacy policy is in `website/privacy.html`.

## Free with ads, or ad-free
The free version shows family-safe ads; watching 3 short ads unlocks 7 days of Premium (intruder photo, email alert, thief alarm).
There are two builds. The Google Play build has ads and Premium through ads only. The website APK can also be made
ad-free with a code signed by the owner (ECDSA P-256, one install, one use).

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
