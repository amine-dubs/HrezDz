# Hrez: Roadmap, Hardening & Play Billing Plan

> **Status:** Implemented (pending real-device & Play Console verification).
>
> **Positioning:** Hrez's edge is **preparation and recovery for Arabic and French speakers** (and 20 more languages): encrypted IMEI vault + proof of purchase + printable police declaration & country police numbers + Arabic dialect alarms + intruder photo as evidence — with **publicly auditable source code** and no accounts.
>
> **Confirmed billing decisions:**
> - **Monthly:** $1.49/mo · **Yearly:** $9.99/yr *(verify CrookCatcher's live Play Store regional prices before final launch)*
> - **7-day free trial:** attached to **`yearly`** only (once per subscription, new subscribers)
> - **Free path:** keep the existing **3 rewarded ads = 7 days** option for core Catch features, while giving paid subscribers clear extras (**ad-free + back-camera surroundings shot + police incident report PDF**)
> - **Scope:** **`play` flavor only** — the `direct` website APK stays free of Play Billing and keeps its ECDSA activation codes (important for local buyers in Algeria who cannot easily pay on Google Play)

---

## Execution Order

1. **Task 1 — Data-loss fixes & atomic writes (critical)**
   - Separate "file missing" from "file unreadable/decrypt failed" in `VaultStore` and `Entitlement`:
     - Never return an empty list / empty state silently when `vault.enc` or `ent.enc` exists on disk and fails to decrypt or parse.
     - Block `VaultStore.addAll` / `upsert` / `delete` and `Entitlement.save` / `refreshSeen` / `Wipe.all`'s `rewrite` when the existing file failed to read, so a transient Keystore or corruption error cannot overwrite saved phones or paid time.
     - Surface a clear unreadable-state signal so the UI can warn the user (without erasing their data).
   - Use `androidx.core.util.AtomicFile` for writes in `VaultStore`, `Entitlement`, `ProofStore`, `IntruderStore`, and `AlertStore` so a mid-write crash cannot leave half-written encrypted files.
   - Add unit tests covering unreadable files vs missing files, write-blocking on read failure, and atomic write behavior.

2. **Task 2 — Silent expiry reminder**
   - Today `AdminReceiver.onPasswordFailed` silently stops taking photos and sounding the alarm once `Entitlement.isPremium` becomes false.
   - Schedule a one-time `WorkManager` reminder **24 hours before expiry** (and/or at expiry) whenever `capture` or `alarm` is enabled and no active subscription covers it, so users are never robbed on day 10 thinking they are protected.
   - Re-schedule whenever Premium time is gained, redeemed, renewed, or synced; cancel when subscribed or protection switches are turned off.
   - Add notification strings across all 23 languages (keeping `LanguagesTest` green).

3. **Task 3 — Break-in photo (successful unlock after failed attempts)**
   - Today `AdminReceiver.onPasswordSucceeded` only resets counters and stops the alarm.
   - Add an optional toggle (default ON when capture is enabled, or opt-in — verify UX): if someone enters a wrong code and then unlocks within the 10-minute window, capture a photo immediately (helps catch shoulder-surfers and lucky guesses).

4. **Task 4 — Exportable Police Incident Report PDF (standout Hrez differentiator)**
   - Extend the existing printable theft declaration draft to optionally attach the **IMEI(s), owner details, timestamps, last known GPS coordinates (plus map link), and selected intruder photos (front and back)** into one ready-to-print/share PDF for the police.
   - Free tier keeps the basic blank/IMEI theft declaration draft; bundled evidence photos in the report can be a subscriber extra (or included for paid users alongside back-camera shot).

5. **Task 5 — Optional back-camera surroundings shot**
   - Inside the existing `CaptureService` run, optionally capture one rear-camera photo right after the front selfie (shows shop, street, or car interior). Zero extra permissions, zero background polling.
   - Reserved as a subscriber extra (optional toggle in Catch tab).

6. **Task 6 — Google Play Billing (`play` flavor only)**
   - Follow the complete spec below.

---

## Play Billing Specification (Task 6)

### 1. Play Console setup (manual, before testing)
1. Enable your Google Play **merchant / payments profile** (Algeria is supported; default currency USD — verify your bank account can receive USD payouts) and confirm the **15% subscription fee** tier (note: Google's itemized 10% service + 5% billing split rolls out globally by September 30, 2027, keeping Play Billing auto-renewing subscriptions at 15% total).
2. Under **Monetize → Products → Subscriptions**, create:
   - **Subscription product ID:** `hrez_premium`
   - **Base plan 1:** `monthly` — auto-renewing, 1 month, **$1.49 USD** (enable regional pricing; review MENA/North Africa/South Asia tiers)
   - **Base plan 2:** `yearly` — auto-renewing, 1 year, **$9.99 USD**
   - **Offer (on `yearly` only):** `trial-7d` — **7-day free trial**, eligibility: *New customer acquisition* (once per subscription)
3. Under **Settings → License testing**, add your Google test account(s).
4. Upload an Internal Testing build using the **same keystore** (`owner-keys/hrez.jks`, alias `hrez`) before your first release, per [play-console.md](../play-listing/play-console.md).

### 2. Gradle dependency (`play`-only)
- [gradle/libs.versions.toml](../gradle/libs.versions.toml): add Google Play Billing Library **9.2.1** (`com.android.billingclient:billing` — plain artifact, since `billing-ktx:9.2.1` pulls Kotlin 2.3 metadata while this repo uses Kotlin `2.1.0`).
- [app/build.gradle.kts](../app/build.gradle.kts): add `"playImplementation"(libs.billing)` (NOT `implementation`), so `direct` carries zero Play Billing code or permissions.

### 3. Architecture & source-set split (mirrors `ContactSection.kt` / `UpdateCard.kt`)

```mermaid
flowchart LR
    subgraph main["app/src/main"]
        MA["MainActivity.onCreate / onResume"]
        ENT["Entitlement / Rules\n(+ subActive + subVerifiedAt)"]
        ADS["Ads.kt\n(checks Rules.isAdFree + re-init on lapse)"]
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
    PB -->|"syncs active sub + verified timestamp"| ENT
    PB -->|"on lapse: re-calls Ads.init"| ADS
    PREM --> PS & DS
    ADS --> ENT
```

### 4. Exact billing & state rules (incorporating review fixes)

| File | Change |
|---|---|
| [Entitlement.kt](../app/src/main/kotlin/dz/hrez/app/data/Entitlement.kt) | Add `subActive: Boolean = false` and `subVerifiedAt: Long = 0` to `EntState` (persisted atomically in `ent.enc`). Treat subscription as active only when `subActive && (now - subVerifiedAt) in 0..(35 * DAY)` (with clock-skew grace), so a user who cancels and never reopens the app does not keep protection active indefinitely. Keep `subActive`/`subVerifiedAt` independent of `adFreeUntil` and `usedNonces` so `direct` activation codes stay unaffected. |
| [Ads.kt](../app/src/main/kotlin/dz/hrez/app/ads/Ads.kt) | **Bug fix 1:** line 114 checks `Entitlement.state.adFreeUntil > System.currentTimeMillis()` directly instead of `Rules.isAdFree(...)`. Switch both checks (lines 54 & 114) to use `Rules.isAdFree(...)` so banners disappear immediately once a subscription activates. **Bug fix 2:** `Ads.init` exits early for ad-free users — call `Ads.init(activity)` again when a subscription lapses so ads resume cleanly without requiring a full app restart. |
| [MainActivity.kt](../app/src/main/kotlin/dz/hrez/app/MainActivity.kt) | Call `Billing.init(this)` in `onCreate` and `Billing.refresh(this)` in `onResume`. |
| `app/src/play/kotlin/dz/hrez/app/data/Billing.kt` | Wraps `BillingClient` (`enablePendingPurchases` as required by PBL 9). Loads `hrez_premium` product details (localized prices + `trial-7d` offer eligibility on `yearly`). **Error handling:** (1) ignore `PurchaseState.PENDING` (do not unlock until `PURCHASED`); (2) acknowledge unacknowledged `PURCHASED` subscriptions both in the purchase callback **and** during `refresh()` (prevents Play's 3-day auto-refund); (3) clear `subActive` **only** when `queryPurchasesAsync(SUBS)` returns `BillingResponseCode.OK` with no active purchase — **never** on offline, timeout, or billing errors; (4) when transitioning from active → inactive, trigger `Ads.init(activity)` so ads resume. |
| `app/src/direct/kotlin/dz/hrez/app/data/Billing.kt` | Empty no-op `init(context)` / `refresh(context)` stubs. |
| `app/src/play/kotlin/dz/hrez/app/ui/SubscriptionCard.kt` | Shows localized **Yearly ($9.99/yr · 7-day free trial)** highlighted as primary choice and **Monthly ($1.49/mo)** beneath it, clearly stating trial duration, price after trial, and auto-renewal cancellation terms. When already subscribed, shows active status + **Manage subscription** button opening `https://play.google.com/store/account/subscriptions?sku=hrez_premium&package=app.hrez`. |
| `app/src/direct/kotlin/dz/hrez/app/ui/SubscriptionCard.kt` | Empty `@Composable fun SubscriptionCard() {}` stub. |
| [PremiumUi.kt](../app/src/main/kotlin/dz/hrez/app/ui/PremiumUi.kt) | Render `SubscriptionCard()` inside/above `PremiumCard()`, keep the **3 rewarded ads = 7 days** button whenever `!subActive && !isAdFree`, and hide ad prompts for subscribers. |
| [MoreTab.kt](../app/src/main/kotlin/dz/hrez/app/ui/MoreTab.kt) | Show `SubscriptionCard()` entry point when not subscribed so users can find it from Settings as well as Catch. |
| `app/src/play/res/values*/strings.xml` | Add subscription UI strings across all **23 languages**. |
| [LanguagesTest.kt](../app/src/test/kotlin/dz/hrez/app/LanguagesTest.kt) | Change `listOf("main", "direct")` to `listOf("main", "direct", "play")` so Play's 23 translations are validated in CI. |
| [EntitlementTest.kt](../app/src/test/kotlin/dz/hrez/app/EntitlementTest.kt) | Unit tests for `subActive` + `subVerifiedAt` (35-day expiry, active hides ads even when `adFreeUntil == 0`, clears only on explicit deactivation, coexists with activation codes, read-failure blocks overwrite). |

### 5. Store listing & privacy docs updates
- [play-console.md](../play-listing/play-console.md):
  - **Content rating:** change *"buying digital goods"* from **No** → **Yes**.
  - **App access:** mention the optional monthly/yearly subscription (7-day free trial) *and* the 3-ad unlock.
  - **Data safety:** confirm Google Play processes billing (no card data or purchase records stored on Hrez's server).
- [listing.md](../play-listing/listing.md): lead with **preparation & recovery** (IMEI vault, proof of purchase, police declaration & numbers, Arabic/French dialect alarms, evidence photo, public source code), plus optional subscription + 7-day free trial.
- [privacy.html](../website/privacy.html): add one short paragraph (EN/FR/AR) noting that optional subscriptions on Google Play are handled by Google Play and Hrez receives no card/payment details.

### 6. Verification checklist (for Task 6)
- `gradle testPlayDebugUnitTest testDirectDebugUnitTest`
- Inspect `direct` release dependency tree (`:app:dependencies --configuration directReleaseRuntimeClasspath`) to verify **zero** `billingclient` artifacts leak into `direct`
- Build both flavors: `:app:bundlePlayRelease` and `:app:assembleDirectRelease`
- End-to-end Play test via License Tester on Internal Testing: purchase monthly, purchase yearly w/ 7-day trial, verify banners disappear immediately, kill app mid-purchase and verify refresh acknowledges it, toggle airplane mode and verify `subActive` stays intact, reinstall & confirm auto-restore, cancel/expire in Play Store & confirm ads restart cleanly

---

## Later Backlog (after Tasks 1–6)

Implemented in the current working tree (pending real-device test & `supabase functions deploy send-alert` for the updated relay):
- **Discreet mode** (neutral foreground notification + hides `"New intruder photo"` notification).
- **Optional Telegram Bot alert** (encrypted `telegram.enc`, direct Bot API delivery alongside or instead of email, zero Brevo quota cost).
- **Auto-backup of intruder photos via SAF** (user-chosen folder via `OpenDocumentTree`, standard JPEG copies, lock-gated off).
- **Lock-screen "If found, contact..." notice** (persistent `VISIBILITY_PUBLIC` notification, no overlay permission).
- **Phone-restarted alert (`BOOT_COMPLETED`) & SIM-swap alert (`READ_PHONE_STATE`)** (via `BootReceiver` + `BootWorker`, no camera from boot).
- **Multi-photo & event-kind support in `supabase/functions/send-alert/index.ts`** (deployed to production; `AlertWorker` combines front + back into 1 email with `intruder.jpg` and `surroundings.jpg`, plus `kind: "restart" | "sim"`).

Still deferred / skipped:
- **Short audio/video evidence clip (5–10 s)** — deferred because `RECORD_AUDIO` + microphone foreground service adds Play policy overhead and larger attachments.
- **Watch Brevo quota** — free tier (~300 emails/day); Telegram bot option reduces pressure until paid Brevo is needed.
- **Skip:** continuous motion/pocket alarms (background polling), remote wipe / live tracking (accounts + servers; covered by Android 17 defaults / Find Hub / Samsung Find), Accessibility-based shutdown blocking, app icon disguise.
