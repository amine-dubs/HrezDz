# Hrez — phone safety for Algeria

Prepare, catch, act. Hrez helps you before and after a phone is stolen.

- **Prepare:** an encrypted vault for your IMEI numbers, proof-of-purchase photos, a printable declaration and a checklist.
- **Catch:** after wrong unlock attempts, a front-camera photo and the last known location, an optional email alert, and a loud "thief, thief" alarm.
- **Act:** a step-by-step guide for a stolen phone, with the Police (1548, 17) and Gendarmerie (1055) numbers.

Languages: Arabic (RTL), French, English.

## Lightweight
- **Nothing runs in the background.** Android wakes Hrez only when a wrong unlock code is typed, so it costs no battery while the phone sits in your pocket.
- **No account, no sign-up.** Install it and it works, offline too.
- **Small and simple.** One Android app with no tracking SDKs beyond the ads, and a tiny email relay.

## Public code
The full source is here on GitHub, so anyone can check what Hrez does with their data.

## Privacy by design
Your data stays on your phone, encrypted with a key that never leaves it. There are no accounts and no user database.
The only server is a tiny relay (`supabase/functions`) that forwards an alert email and stores nothing.
Read the code to check this: `app/src/main/kotlin/dz/hrez/app/data`, `catcher`, and `supabase/functions`.
The privacy policy is in `website/privacy.html`.

## Free with ads, or ad-free
The free version shows family-safe ads; watching 3 short ads unlocks 7 days of the Catch features.
Ad-free is unlocked with a code signed by the owner (ECDSA P-256, one install, one use).

## Build (for reading and personal use)
Android Studio or Gradle, JDK 17. Create `local.properties` with your own values:

    SUPABASE_URL=...      SUPABASE_KEY=...  (publishable key)
    ADMOB_APP_ID=...      ADMOB_REWARDED=...   ADMOB_BANNER=...   (optional, defaults to Google test ads)

    gradle :app:assembleDirectDebug     # or :app:bundlePlayRelease

Tests: `gradle :app:testDirectDebugUnitTest` and `node --experimental-strip-types --test supabase/tests/functions.test.ts`.

## Contact and feedback
- **Email:** [hrezappofficial@gmail.com](mailto:hrezappofficial@gmail.com) for feedback, bug reports and ad-free activation codes.
- **GitHub:** [open an issue](https://github.com/amine-dubs/HrezDz/issues) for bugs and ideas.

## License
Source-available, not open source. You can read it and build it for yourself, but you may not redistribute it,
remove the ads or premium checks from shared builds, or use the Hrez name and logo. See [LICENSE](LICENSE).
