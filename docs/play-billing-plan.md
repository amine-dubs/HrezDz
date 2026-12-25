# Hrez: Play Billing Subscription Plan & Feature Roadmap

> **Status:** Planning only (not yet implemented).
>
> **Confirmed decisions:**
> - **Monthly:** $1.49/mo · **Yearly:** $9.99/yr *(~44% off monthly, 50% below CrookCatcher's $2.99/mo & $19.99/yr)*
> - **7-day free trial:** attached to **`yearly`** only (once per subscription, new subscribers)
> - **Free path:** keep the existing **3 rewarded ads = 7 days Premium** option alongside the subscription
> - **Scope:** **`play` flavor only** — the `direct` website APK stays free of Play Billing and keeps its ECDSA activation codes

---

## Part 1: Google Play Billing Implementation Plan

### 1. Play Console setup (manual, before testing)
1. Enable your Google Play **merchant / payments profile** (Algeria is supported; default currency USD) and confirm the **15% subscription fee** tier.
2. Under **Monetize → Products → Subscriptions**, create:
   - **Subscription product ID:** `hrez_premium`
   - **Base plan 1:** `monthly` — auto-renewing, 1 month, **$1.49 USD** (enable regional pricing; review MENA/North Africa/South Asia tiers)
   - **Base plan 2:** `yearly` — auto-renewing, 1 year, **$9.99 USD**
   - **Offer (on `yearly` only):** `trial-7d` — **7-day free trial**, eligibility: *New customer acquisition* (once per subscription)
3. Under **Settings → License testing**, add your Google test account(s).
4. Upload an Internal Testing build using the **same keystore** (`owner-keys/hrez.jks`, alias `hrez`) before your first release, per [play-console.md](../play-listing/play-console.md).

### 2. Gradle dependency (`play`-only)
- [gradle/libs.versions.toml](../gradle/libs.versions.toml): add Google Play Billing Library **9.2.1** (`com.android.billingclient:billing-ktx`).
  - Confirm compatibility with AGP `8.7.3` / Kotlin `2.1.0` when building (and verify `minSdk = 26`).
- [app/build.gradle.kts](../app/build.gradle.kts): add `playImplementation(libs.billing.ktx)` (NOT `implementation`), so `direct` carries zero Play Billing code or permissions.

### 3. Architecture & source-set split (mirrors `ContactSection.kt` / `UpdateCard.kt`)

```mermaid
flowchart LR
    subgraph main["app/src/main"]
        MA["MainActivity.onCreate / onResume"]
        ENT["Entitlement / Rules\n(+ subActive)"]
        ADS["Ads.kt\n(checks Rules.isAdFree)"]
        PREM["PremiumCard\n(shows SubscriptionCard + 3-ad option)"]
    end
    subgraph play["app/src/play"]
        PB["Billing.kt\n(BillingClient 9.2.1)"]
        PS["SubscriptionCard.kt\n(Monthly / Yearly + 7d trial + Manage)"]
    end
    subgraph direct["app/src/direct"]
        DB["Billing.kt (no-op)"]
        DS["SubscriptionCard.kt (no-op)"]
    end
    MA --> PB & DB
    PB -->|"syncs active sub"| ENT
    PREM --> PS & DS
    ADS --> ENT
```

**Planned file changes:**

| File | Change |
|---|---|
| [Entitlement.kt](../app/src/main/kotlin/dz/hrez/app/data/Entitlement.kt) | Add `subActive: Boolean = false` to `EntState` (persisted in `ent.enc` so offline launches don't flash ads before Play responds). Update `Rules.isPremium` and `Rules.isAdFree` to return `true` when `s.subActive` is `true` — and keep `subActive` independent of `adFreeUntil` and `usedNonces` so existing `direct` activation codes stay unaffected. Verify clock rollback handling: `subActive` is synced from Google Play (`queryPurchasesAsync`), so don't let transient clock skew break a valid subscriber. |
| [Ads.kt](../app/src/main/kotlin/dz/hrez/app/ads/Ads.kt) | **Bug fix:** line 114 currently checks `Entitlement.state.adFreeUntil > System.currentTimeMillis()` directly instead of `Rules.isAdFree(...)`. Switch both checks (lines 54 & 114) to use `Rules.isAdFree(...)` so **banners disappear immediately** once a subscription activates. |
| [MainActivity.kt](../app/src/main/kotlin/dz/hrez/app/MainActivity.kt) | Call `Billing.init(this)` in `onCreate` and `Billing.refresh(this)` in `onResume` so purchases restore automatically after reinstall, renewal, or cancellation in Play Store. |
| `app/src/play/kotlin/dz/hrez/app/data/Billing.kt` | New file: wraps `BillingClient` (`enablePendingPurchases` configured as required by PBL 9), loads `hrez_premium` product details (localized prices + verifying `trial-7d` offer eligibility on `yearly`), launches purchase sheet, acknowledges purchases (`acknowledgePurchase`), handles `PENDING` / `USER_CANCELED` / offline errors cleanly, and runs `queryPurchasesAsync(SUBS)` on init/resume to update `Entitlement.setSubActive(...)`. |
| `app/src/direct/kotlin/dz/hrez/app/data/Billing.kt` | New file: empty no-op `init(context)` / `refresh(context)` stubs. |
| `app/src/play/kotlin/dz/hrez/app/ui/SubscriptionCard.kt` | New file: shows localized **Yearly ($9.99/yr · 7-day free trial)** as the highlighted primary choice and **Monthly ($1.49/mo)** beneath it, clearly stating trial duration, price after trial, and auto-renewal cancellation terms (required by Play policy). When already subscribed, shows active status + a **Manage subscription** button opening `https://play.google.com/store/account/subscriptions?sku=hrez_premium&package=app.hrez`. |
| `app/src/direct/kotlin/dz/hrez/app/ui/SubscriptionCard.kt` | New file: empty `@Composable fun SubscriptionCard() {}` stub. |
| [PremiumUi.kt](../app/src/main/kotlin/dz/hrez/app/ui/PremiumUi.kt) | Render `SubscriptionCard()` inside/above `PremiumCard()`, keep the **3 rewarded ads = 7 days** button whenever `!subActive && !isAdFree`, and show a clean ad-free/subscribed state when `subActive` is `true` (hide the ad button so subscribers never see ads prompts). |
| [MoreTab.kt](../app/src/main/kotlin/dz/hrez/app/ui/MoreTab.kt) | Optional entry point (show `SubscriptionCard()` when not subscribed) so users looking to remove ads from Settings/More can find it without opening Catch. |
| [Help.kt](../app/src/main/kotlin/dz/hrez/app/ui/Help.kt) | Update `HelpTopic.PREMIUM` wording if needed (or keep Play-specific text in `play` flavor). |
| `app/src/play/res/values*/strings.xml` | Add subscription UI strings across all **23 languages** (keeping `direct` strings untouched). |
| [LanguagesTest.kt](../app/src/test/kotlin/dz/hrez/app/LanguagesTest.kt) | Change `listOf("main", "direct")` on line 17 to `listOf("main", "direct", "play")` so Play's 23 translations are validated in CI. |
| [EntitlementTest.kt](../app/src/test/kotlin/dz/hrez/app/EntitlementTest.kt) | Add unit tests for `subActive` (unlocks Premium + ad-free, hides ads when `adFreeUntil == 0`, clears cleanly when canceled/expired, coexists with activation codes, survives clock check). |

### 4. Store listing & privacy docs updates
- [play-console.md](../play-listing/play-console.md):
  - **Content rating:** change *"buying digital goods"* from **No** → **Yes**.
  - **App access:** mention the optional monthly/yearly subscription (7-day free trial) *and* the 3-ad unlock.
  - **Data safety:** confirm Google Play processes billing (no card data or purchase records stored on Hrez's server).
- [listing.md](../play-listing/listing.md): update EN/FR/AR text to highlight the optional subscription + 7-day free trial, **publicly auditable source code**, and **23 languages / 9 Arabic dialect alarms** (avoid claiming zero-hop email privacy over Gmail OAuth; state clearly that the relay stores nothing).
- [privacy.html](../website/privacy.html): add one short paragraph (EN/FR/AR) noting that optional subscriptions on Google Play are handled by Google Play and Hrez receives no card/payment details.

### 5. Security & verification trade-offs
- **Client-side vs server-side verification:** Starting with client-side `queryPurchasesAsync` preserves Hrez's **no-accounts, no-database** promise and matches the existing rewarded-ads threat model. If piracy/refund abuse becomes noticeable later, add RTDN + Play Developer API verification in `supabase/functions/`.
- **Verification checklist once implemented:**
  - `gradle testPlayDebugUnitTest testDirectDebugUnitTest`
  - Inspect `direct` release dependency tree (`:app:dependencies --configuration directReleaseRuntimeClasspath`) to verify **zero** `billingclient` artifacts leak into `direct`
  - Build both flavors: `:app:bundlePlayRelease` and `:app:assembleDirectRelease`
  - End-to-end Play test via License Tester on Internal Testing: purchase monthly, purchase yearly w/ 7-day trial, verify banners disappear immediately, reinstall & confirm auto-restore, cancel/expire in Play Store & confirm fallback to free/ad tier

---

## Part 2: Features From Alternatives Worth Adding (Prioritized)

Evaluated against Hrez's core promise: **small APK, no accounts, nothing polling in the background, privacy-first.**

### Tier 1 — High value, fits Hrez's architecture cleanly
1. **Break-in photo (after failed attempts, when unlocked)** *(CrookCatcher Pro)*
   - Today `AdminReceiver.onPasswordSucceeded` in [Catcher.kt](../app/src/main/kotlin/dz/hrez/app/catcher/Catcher.kt) only resets counters and stops the alarm. If someone fails twice and guesses right (or shoulder-surfs the PIN), zero photo is captured.
   - Add an optional toggle: *"Also take a photo if unlocked right after a wrong attempt."* Very small change, high real-world value.
2. **Back-camera surroundings shot** *(CrookCatcher Pro, Lockwatch Pro)*
   - Inside the existing `CaptureService` run, optionally capture one rear-camera photo right after the front selfie (shows shop, street, or car interior). Zero new permissions, zero background polling.
3. **Exportable Police Incident Report PDF (Hrez-native differentiator)**
   - Extend the existing printable theft declaration PDF to bundle the **IMEI(s), owner details, intruder front/back photos, timestamps, and last known GPS coordinates** into one ready-to-print/share report.
4. **Discreet mode (hide intruder notifications / delayed capture notice)** *(CrookCatcher Pro)*
   - Optional setting to use a neutral foreground notification text and hide the `"New intruder photo"` alert so a thief who eventually unlocks the phone doesn't immediately realize Hrez took their photo and uninstall it.
5. **SIM-swap alert** *(Lockwatch Pro, WTMP Pro)*
   - Track active subscription IDs / carrier info locally (Android 10+ restricts raw IMSI/ICCID, so use `SubscriptionManager` IDs) and trigger an alert email on boot/unlock if the SIM changed.

### Tier 2 — Strong Pro-tier upgrades for later
6. **Optional Telegram Bot alert (alongside Email)**
   - Users paste their own bot token + chat ID → instant photo/location push with **zero Brevo email quota cost** and no third-party email relay hop.
7. **Short audio/video evidence clip (5–10 s)** *(CrookCatcher Pro, Lockwatch Pro, WTMP Pro)*
   - Adds `RECORD_AUDIO` and larger files (mind Brevo attachment limits; keep full clip encrypted locally and send a compressed clip or snapshot by email).
8. **Auto-backup of *intruder photos* to a user-chosen folder (SAF)** *(CrookCatcher Pro Google Drive backup)*
   - Currently vault backup excludes intruder photos. Letting users pick a Drive/Nextcloud/Syncthing-synced folder via Storage Access Framework keeps Hrez **100% server-free** while protecting evidence if the phone is destroyed or wiped.
9. **Lock-screen "If found, contact..." message** *(CrookCatcher Pro)*
   - Helps recover **lost** phones (not just stolen ones) via a custom contact note/notification.
10. **Phone-restarted location alert (`BOOT_COMPLETED`)** *(Lockwatch Pro)*
    - Sends a quick email with timestamp/location if the phone is rebooted (verify API 35/36 boot foreground-service limits).

### Tier 3 — Recommend skipping
- **Continuous motion / pocket / charger-unplug alarms** *(WTMP)* — requires persistent background monitoring, drains battery, breaks Hrez's *"nothing runs in the background"* promise.
- **Remote wipe / live continuous tracking** *(Cerberus)* — needs accounts, always-on servers, and Play policy overhead; Google Find Hub & Samsung Find already cover this natively.
- **Fake shutdown / power-menu blocking** *(CrookCatcher experimental)* — relies on fragile Accessibility Service workarounds that OEMs break and Google Play frequently rejects.
- **App icon disguise** — combined with Device Admin + camera, it risks stalkerware/deceptive-behavior flags during Play Store review.

> **Pricing synergy:** Launching at **$1.49/mo · $9.99/yr (7-day trial)** with Tier 1 #1–#3 (break-in photo, back camera, police incident PDF) gives Hrez a stronger value-per-dollar pitch than CrookCatcher at half the price — even before adding audio/video.
