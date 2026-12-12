# Owner guide (only you can do these)

## 1. Supabase relay (once)
```
npx supabase login
npx supabase link --project-ref lferqdaphsconsldphps
npx supabase secrets set HMAC_SECRET=<long random string> BREVO_API_KEY=<your Brevo key> SENDER_EMAIL=<sender verified in Brevo>
npx supabase db push
npx supabase functions deploy verify-email
npx supabase functions deploy send-alert
```
Brevo: create a free account, verify a sender email, create an API key. Never put it in the app or git.
`supabase/config.toml` turns JWT checking off for both, because the app uses the new publishable key; send-alert is protected by the HMAC token instead.

## 2. Ads (AdMob)
Create an AdMob app + one rewarded and one banner unit, then add to `local.properties`:
`ADMOB_APP_ID=`, `ADMOB_REWARDED=`, `ADMOB_BANNER=` (builds use Google test ads until you do). Set up the GDPR message in AdMob > Privacy & messaging.

## 3. Selling ad-free (website APK only)
User sends you their install ID (More tab). Then, on your computer:
`node tools/make-code.js K7M2P-9XQ4R 365` and send the code. Issued codes are logged in `owner-keys/issued-codes.csv`.
Email, Instagram, Telegram and GitHub links are in `app/src/main/kotlin/dz/hrez/app/ui/About.kt`. A WhatsApp button appears if `local.properties` has `CONTACT_WHATSAPP=213XXXXXXXXX`.
The Play build links to the same profiles for feedback only: do not offer codes for sale in public on a profile the Play build links to.
**Back up `owner-keys/` (activation-private.pem). If lost, no new codes can be issued; if leaked, anyone can forge codes.**

## 4. Release signing
`keytool -genkeypair -v -keystore owner-keys/hrez.jks -alias hrez -keyalg RSA -keysize 2048 -validity 10000`
then create `owner-keys/keystore.properties` with storeFile=owner-keys/hrez.jks, storePassword, keyAlias, keyPassword. Back it up; Play needs the same key forever (or enrol in Play App Signing).

## 5. Build
`gradle :app:bundlePlayRelease` (Play AAB) and `gradle :app:assembleDirectRelease` (website APK).

## 6. Play Console
Host `website/privacy.html`, enter its URL. Declare: device admin (watch-login only), camera + location foreground service, overlay permission, exact alarms (SCHEDULE_EXACT_ALARM: the thief alarm must start on time when the app is closed), media-playback foreground service, ads (Data Safety: advertising ID, device identifiers). In Data Safety also declare email address, photos and location as optional: they leave the phone only if the user turns on email alerts, and the relay keeps only hashed request counters for up to a day. Do not mention payments or contact in the listing.

## Testing ads on your own phone
New AdMob ad units often return "no fill" (error 3) until the app is live in a store. To test on your phone anyway:
1. Open the app once and look in `adb logcat` for the line `Use RequestConfiguration.Builder().setTestDeviceIds(...)`.
2. Put the long id in `local.properties` as `ADMOB_TEST_DEVICE=<id>` (never commit that file) and build with `-PtestAds=true`. Your phone then only receives clearly marked test ads. Builds without the flag do not contain the id, so publish those. Before using a published build on your own phone, add the phone as a test device in AdMob (Settings > Test devices).
3. To check the rewarded flow before the real units fill, build once with Google's sample unit ids (`ca-app-pub-3940256099942544/5224354917` rewarded, `.../9214589741` banner), which always fill.
