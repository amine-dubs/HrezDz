# Play Console: what to enter, page by page
Texts for the store page are in `listing.md`, images in `graphics/`. Page names in the Console change from time to time; look for the closest one.

## 1. Create the app
| Question | Answer |
|---|---|
| App name | Hrez: Anti-Theft Phone Alarm |
| Default language | English (United States) |
| App or game | App |
| Free or paid | Free (a free app can never become paid later) |

## 2. App signing: before the first upload
Give Play the same signing key as the website APK. If Google makes its own key instead, the two versions have different signatures: a phone with one cannot install the other without uninstalling first, which deletes the vault.
When creating the first release, choose to change the app signing key, then to use a key from a Java keystore. The Console shows a download (PEPK) and the command to run. The keystore is `owner-keys/hrez.jks`, the alias is `hrez`.
**This choice cannot be changed after the first release is published.**

## 3. Store settings
Category: Tools. Email: hrezappofficial@gmail.com. Website: https://amine-dubs.github.io/HrezDz/

### Images, from `graphics/`
| Field | File |
|---|---|
| App icon | `icon-512.png`, the same for every language |
| Feature graphic | `feature-en.png`, `feature-fr.png`, `feature-ar.png` |
| Phone screenshots | `phone-en-1.png` to `phone-en-4.png`, and the same for `fr` and `ar` |

Add French (France) and Arabic under Main store listing > Manage translations, then use the texts and images of each language.

## 4. App content
**Privacy policy:** https://amine-dubs.github.io/HrezDz/privacy.html

**App access:** all functions are available without an account. Add this note for the reviewer:
> No login is needed. The Catch tab (thief alarm, intruder photo) is unlocked either with the optional monthly/yearly subscription (7-day free trial on yearly) or for 7 days by watching 3 short ads inside the app. To test it: open Catch, unlock it, follow the setup list (device administrator, camera, location, notifications), lock the phone with a PIN, then enter 3 wrong PINs. The alarm stops when the phone is unlocked.

**Ads:** yes, the app contains ads.

**Content rating:** category "Utility, productivity, communication or other". Answer No to violence, sexual content, language, drugs, gambling, users talking to each other, and sharing location with other users. Answer **Yes** to buying digital goods (optional monthly/yearly subscription via Google Play Billing).

**Target audience:** 18 and over. Not designed for children.

**Advertising ID:** yes, used for advertising.

**News app, government app, financial features, health features:** no / none.

## 5. Data safety
Collects or shares data: **yes**. Encrypted in transit: **yes**. Accounts: the app has none.
Deletion: "Delete all my data" in the More tab; the server keeps only scrambled request counters, for up to a day.

| Data | Collected | Shared | Optional | Purpose | Where it goes |
|---|---|---|---|---|---|
| Email address | yes | no | optional | App functionality | email alerts, if the user sets them up |
| Photos | yes | no | optional | App functionality | the intruder photo, in an email alert |
| Precise location | yes | no | optional | App functionality | where the photo was taken, in an email alert |
| Approximate location | yes | yes | required | Advertising, analytics, fraud prevention | AdMob estimates it from the network address |
| Device or other IDs | yes | yes | required | Advertising, analytics, fraud prevention, app functionality | AdMob; also the random install ID sent with email alerts |
| App interactions | yes | yes | required | Advertising, analytics, fraud prevention | AdMob |
| Diagnostics | yes | yes | required | Advertising, analytics, fraud prevention | AdMob |

- Email address, photos and precise location: also choose "processed ephemerally" for photos and precise location. Not for the email address, because a scrambled form of it is kept for up to a day.
- The email delivery service (Brevo) works on our behalf, which the form does not count as sharing.
- IMEI numbers and proof photos in the vault are not declared: they never leave the phone unless the user exports a backup.
- Optional subscription payments are processed directly by Google Play. Hrez receives no card details and stores no purchase records on its server.
- Optional Telegram bot alerts (using the user's own bot token) go straight from the phone to Telegram's Bot API, never through Hrez's server. Optional auto-backup copies go straight to the user-chosen folder (Drive, Ente, Syncthing, etc.).
- Compare the AdMob rows with Google's current page "Prepare for Google Play's data disclosure requirements" before sending.

## 6. Foreground service permissions
Each type needs a description and a link to a video. One video that shows everything can be used for all three (an unlisted YouTube video works).

| Type | Closest use to choose | Description to paste |
|---|---|---|
| Camera | Other | After failed unlock attempts, Hrez takes one photo with the front camera so the owner can see who tried to unlock the phone. The user turns this on in the Catch tab. It runs for a few seconds with a visible notification, then stops. It must start at once, because the person may put the phone away. |
| Location | Other | While the photo is taken, Hrez reads the position once, so the owner knows where it happened. It stops with the photo. Location is never followed over time. |
| Media playback | Other, or audio playback | After 3 failed unlock attempts the phone plays a loud alarm chosen by the user, with a visible notification. It stops when the phone is unlocked, or after 2 minutes. |

### The video (about one minute)
Film the phone with a second phone, because a screen recording stops at the lock screen on some devices.
1. Open Hrez, the Catch tab. Show the two switches and turn them on.
2. Show the setup list with its ticks, and the screen that explains the device administrator permission.
3. Lock the phone and enter 3 wrong PINs. The alarm sounds and its notification shows. Wait 15 seconds.
4. Unlock with the right PIN. The alarm stops.
5. Tap the "New intruder photo" notification. The photo opens.

## 7. If a reviewer asks about a permission
- **Device administrator:** only the "watch login attempts" policy, to count failed unlocks. The app shows its own explanation first and cannot lock or erase the phone.
- **Exact alarms (SCHEDULE_EXACT_ALARM):** starts the thief alarm on time when the app is closed. The user allows it in Settings.
- **Display over other apps:** a one-pixel window that lets the camera open while the screen is locked on some phones. Nothing is drawn over other apps.
- **Phone (`READ_PHONE_STATE`):** optional, requested only if the user enables SIM-change alerts, to compare a local hash of active SIM slot/subscription IDs after a reboot.
- **Run at startup (`RECEIVE_BOOT_COMPLETED`):** re-posts the optional "If found" lock-screen notice, refreshes expiry reminders, and runs optional reboot/SIM-change alert checks (no camera service starts from boot).

## 8. Testing before production
A personal developer account opened after 13 November 2023 needs a closed test first: at least 12 testers who stay opted in for 14 days in a row. Only then can the account ask for production access. Organisation accounts do not need this.

## 9. First release notes
**en-US:** First version: thief alarm in 23 languages, intruder photo, encrypted IMEI vault, and police numbers for more than 200 countries and territories.
**fr-FR:** Première version : alarme anti-voleur en 23 langues, photo de l'intrus, coffre IMEI chiffré et numéros de la police de plus de 200 pays et territoires.
**ar:** الإصدار الأول: إنذار السارق بـ 23 لغة، صورة المتسلل، خزنة IMEI مشفّرة، وأرقام الشرطة في أكثر من 200 بلد وإقليم.

## 10. Ads file
AdMob looks for `app-ads.txt` at the root of the website's domain, here https://amine-dubs.github.io/app-ads.txt. A project page such as /HrezDz/ is not the root: it needs a repository named `amine-dubs.github.io`. The line to put in it is shown in AdMob under Apps > View all apps > app-ads.txt.
