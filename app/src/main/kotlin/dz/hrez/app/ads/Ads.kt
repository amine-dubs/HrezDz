package dz.hrez.app.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import dz.hrez.app.BuildConfig
import dz.hrez.app.data.Entitlement

fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * Google AdMob with the EU/UK-style consent prompt (UMP). Ads are never requested for ad-free users.
 * The reward is granted on the phone only: there is no server, by design.
 */
object Ads {
    var ready by mutableStateOf(false); private set
    var rewardedLoaded by mutableStateOf(false); private set
    var loadFailed by mutableStateOf(false); private set
    private var retries = 0
    var privacyOptionsNeeded by mutableStateOf(false); private set
    private var started = false
    private var rewarded: RewardedAd? = null
    private var loading = false

    fun init(activity: Activity) {
        if (Entitlement.isAdFree(activity)) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    privacyOptionsNeeded = info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                    if (info.canRequestAds()) start(activity)
                }
            },
            { if (info.canRequestAds()) start(activity) },
        )
        if (info.canRequestAds()) start(activity)  // consent from an earlier session
    }

    fun showPrivacyOptions(activity: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(activity) { }

    private fun start(ctx: Context) {
        if (started) return
        started = true
        // Family-safe ads only: the strictest content rating, and no personalised-ads side channels beyond consent.
        val config = RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
        // On the developer's own phone, Google serves clearly marked test ads (so we never tap our own real ads).
        if (BuildConfig.ADMOB_TEST_DEVICE.isNotBlank()) config.setTestDeviceIds(listOf(BuildConfig.ADMOB_TEST_DEVICE))
        MobileAds.setRequestConfiguration(config.build())
        MobileAds.initialize(ctx.applicationContext) { ready = true; loadRewarded(ctx) }
    }

    fun loadRewarded(ctx: Context) {
        if (!ready || loading || rewarded != null) return
        loading = true
        loadFailed = false
        RewardedAd.load(
            ctx.applicationContext, BuildConfig.ADMOB_REWARDED, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; rewardedLoaded = true; loading = false; retries = 0 }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewarded = null; rewardedLoaded = false; loading = false; loadFailed = true
                    // No fill is common for a new app; try again a few times, gently, then wait for the user's tap.
                    if (retries++ < 3) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ loadRewarded(ctx) }, 30_000)
                }
            },
        )
    }

    /** Shows the ad; [onEarned] runs only when Google reports the user finished it. */
    fun showRewarded(activity: Activity, onEarned: () -> Unit) {
        val ad = rewarded ?: return loadRewarded(activity)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { rewarded = null; rewardedLoaded = false; loadRewarded(activity) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { rewarded = null; rewardedLoaded = false; loadRewarded(activity) }
        }
        ad.show(activity) { onEarned() }
    }
}

/** A small banner for calm screens only. Never placed on the Stolen! screen. */
@Composable
fun AdBanner() {
    val ctx = LocalContext.current
    if (!Ads.ready || Entitlement.state.adFreeUntil > System.currentTimeMillis()) return
    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        AndroidView(
            factory = { c -> AdView(c).apply { setAdSize(AdSize.BANNER); adUnitId = BuildConfig.ADMOB_BANNER; loadAd(AdRequest.Builder().build()) } },
            modifier = Modifier.fillMaxWidth(),
            onRelease = { it.destroy() },
        )
    }
}
