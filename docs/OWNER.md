# Owner guide (only you can do these)

## 1. Supabase relay (once)
```
npx supabase login
npx supabase link --project-ref lferqdaphsconsldphps
npx supabase secrets set HMAC_SECRET=<long random string> BREVO_API_KEY=<your Brevo key> SENDER_EMAIL=<sender verified in Brevo>
npx supabase functions deploy verify-email --no-verify-jwt
npx supabase functions deploy send-alert --no-verify-jwt
```
Brevo: create a free account, verify a sender email, create an API key. Never put it in the app or git.
`--no-verify-jwt` is needed because the app uses the new publishable key; send-alert is protected by the HMAC token instead.

## 2. Ads (AdMob)
Create an AdMob app + one rewarded and one banner unit, then add to `local.properties`:
`ADMOB_APP_ID=`, `ADMOB_REWARDED=`, `ADMOB_BANNER=` (builds use Google test ads until you do). Set up the GDPR message in AdMob > Privacy & messaging.

## 3. Selling ad-free (website APK only)
User sends you their install ID (More tab). Then, on your computer:
`node tools/make-code.js K7M2P-9XQ4R 365` and send the code. Issued codes are logged in `owner-keys/issued-codes.csv`.
Set your contact in `local.properties`: `CONTACT_WHATSAPP=213XXXXXXXXX`, `CONTACT_TELEGRAM=username`, `CONTACT_EMAIL=you@x.com`.
**Back up `owner-keys/` (activation-private.pem). If lost, no new codes can be issued; if leaked, anyone can forge codes.**

## 4. Release signing
`keytool -genkeypair -v -keystore owner-keys/hrez.jks -alias hrez -keyalg RSA -keysize 2048 -validity 10000`
then create `owner-keys/keystore.properties` with storeFile=owner-keys/hrez.jks, storePassword, keyAlias, keyPassword. Back it up; Play needs the same key forever (or enrol in Play App Signing).

## 5. Build
`gradle :app:bundlePlayRelease` (Play AAB) and `gradle :app:assembleDirectRelease` (website APK).

## 6. Play Console
Host `website/privacy.html`, enter its URL. Declare: device admin (watch-login only), camera + location foreground service, overlay permission, exact alarms (SCHEDULE_EXACT_ALARM: the thief alarm must start on time when the app is closed), media-playback foreground service, ads (Data Safety: advertising ID, device identifiers). Do not mention payments or contact in the listing.
