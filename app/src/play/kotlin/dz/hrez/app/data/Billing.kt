package dz.hrez.app.data

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dz.hrez.app.ads.Ads
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Google Play Billing wrapper (play flavor only). Direct builds use a no-op stub. */
object Billing : PurchasesUpdatedListener {
    const val SUB_ID = "hrez_premium"
    private const val PLAN_MONTHLY = "monthly"
    private const val PLAN_YEARLY = "yearly"
    private const val OFFER_TRIAL = "trial-7d"
    private const val WORK_SYNC = "sub-sync"
    private const val SYNC_INTERVAL_DAYS = 25L

    /** Keeps a background verification queued while subscribed so users who never open the app stay covered. */
    fun ensureSync(context: Context) {
        val c = context.applicationContext
        Entitlement.load(c)
        if (Rules.isSubActive(Entitlement.state, System.currentTimeMillis())) enqueueSync(c, ExistingWorkPolicy.KEEP)
    }

    /** Reschedules the next background check 25 days out after a successful Play verification. */
    fun scheduleSync(context: Context) = enqueueSync(context.applicationContext, ExistingWorkPolicy.REPLACE)

    fun cancelSync(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_SYNC)
    }

    private fun enqueueSync(c: Context, policy: ExistingWorkPolicy) {
        val req = OneTimeWorkRequestBuilder<SubscriptionSyncWorker>()
            .setInitialDelay(SYNC_INTERVAL_DAYS, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork(WORK_SYNC, policy, req)
    }

    data class PlanOption(
        val basePlanId: String,
        val price: String,
        val offerToken: String,
        val hasTrial: Boolean,
        val product: ProductDetails,
    )

    var available by mutableStateOf(false); private set
    var monthly by mutableStateOf<PlanOption?>(null); private set
    var yearly by mutableStateOf<PlanOption?>(null); private set
    var busy by mutableStateOf(false); private set
    var pending by mutableStateOf(false); private set

    private val main = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null
    private var client: BillingClient? = null
    private var connecting = false
    private var activityRef: WeakReference<Activity>? = null

    fun init(activity: Activity) {
        activityRef = WeakReference(activity)
        val c = activity.applicationContext.also { appCtx = it }
        if (client == null) {
            client = BillingClient.newBuilder(c)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build()
        }
        connectAndSync()
    }

    fun refresh(activity: Activity) {
        activityRef = WeakReference(activity)
        if (client == null) { init(activity); return }
        connectAndSync()
    }

    fun launch(activity: Activity, option: PlanOption) {
        if (Entitlement.unreadable) return
        val bc = client ?: return
        if (!bc.isReady) { connectAndSync(); return }
        activityRef = WeakReference(activity)
        busy = true
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(option.product)
                        .setOfferToken(option.offerToken)
                        .build(),
                ),
            )
            .build()
        val res = bc.launchBillingFlow(activity, params)
        if (res.responseCode != BillingResponseCode.OK) busy = false
    }

    private fun connectAndSync() {
        val bc = client ?: return
        if (bc.isReady) {
            queryProducts(bc)
            queryPurchases(bc)
            return
        }
        if (connecting) return
        connecting = true
        bc.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                main.post {
                    connecting = false
                    if (result.responseCode == BillingResponseCode.OK) {
                        queryProducts(bc)
                        queryPurchases(bc)
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                main.post { connecting = false }
            }
        })
    }

    private fun queryProducts(bc: BillingClient) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(SUB_ID)
                        .setProductType(ProductType.SUBS)
                        .build(),
                ),
            )
            .build()
        bc.queryProductDetailsAsync(params) { result, queryResult ->
            if (result.responseCode != BillingResponseCode.OK) return@queryProductDetailsAsync
            val product = queryResult.productDetailsList.firstOrNull { it.productId == SUB_ID } ?: return@queryProductDetailsAsync
            val offers = product.subscriptionOfferDetails.orEmpty()
            val m = pickOffer(product, offers, PLAN_MONTHLY, preferTrial = false)
            val y = pickOffer(product, offers, PLAN_YEARLY, preferTrial = true)
            main.post {
                monthly = m
                yearly = y
                available = m != null || y != null
            }
        }
    }

    private fun pickOffer(
        product: ProductDetails,
        offers: List<ProductDetails.SubscriptionOfferDetails>,
        basePlanId: String,
        preferTrial: Boolean,
    ): PlanOption? {
        val matching = offers.filter { it.basePlanId == basePlanId }
        if (matching.isEmpty()) return null
        val trial = if (preferTrial) {
            matching.firstOrNull {
                it.offerId == OFFER_TRIAL &&
                    it.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L
            }
        } else null
        val chosen = trial ?: matching.firstOrNull { it.offerId == null } ?: matching.first()
        val recurringPrice = chosen.pricingPhases.pricingPhaseList.lastOrNull()?.formattedPrice ?: return null
        return PlanOption(
            basePlanId = basePlanId,
            price = recurringPrice,
            offerToken = chosen.offerToken,
            hasTrial = trial != null,
            product = product,
        )
    }

    private fun queryPurchases(bc: BillingClient) {
        val c = appCtx ?: return
        val params = QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
        bc.queryPurchasesAsync(params) { result, purchases ->
            // Clear subActive ONLY when Play responds OK with no active purchased sub; never on error/offline.
            if (result.responseCode != BillingResponseCode.OK) return@queryPurchasesAsync
            val active = purchases.filter { hasSub(it) && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            val hasPending = purchases.any { hasSub(it) && it.purchaseState == Purchase.PurchaseState.PENDING }
            active.forEach { acknowledgeIfNeeded(bc, it) }
            main.post {
                pending = active.isEmpty() && hasPending
                if (active.isNotEmpty()) {
                    Entitlement.setSubscription(c, active = true)
                    scheduleSync(c)
                } else {
                    val lapsed = Entitlement.setSubscription(c, active = false)
                    cancelSync(c)
                    if (lapsed) {
                        activityRef?.get()?.let { act ->
                            if (!act.isFinishing && !act.isDestroyed) Ads.init(act)
                        }
                    }
                }
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        val bc = client
        val c = appCtx
        main.post {
            busy = false
            if (result.responseCode != BillingResponseCode.OK || purchases == null || bc == null || c == null) return@post
            val active = purchases.filter { hasSub(it) && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            val hasPending = purchases.any { hasSub(it) && it.purchaseState == Purchase.PurchaseState.PENDING }
            pending = active.isEmpty() && hasPending
            if (active.isEmpty()) return@post  // PENDING purchases stay locked until Play transitions them to PURCHASED.
            active.forEach { acknowledgeIfNeeded(bc, it) }
            Entitlement.setSubscription(c, active = true)
            scheduleSync(c)
        }
    }

    internal fun acknowledgeIfNeeded(bc: BillingClient, purchase: Purchase) {
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        bc.acknowledgePurchase(params) { /* Retry happens automatically on the next refresh() if transient. */ }
    }

    internal fun hasSub(purchase: Purchase): Boolean = purchase.productsList.any { it.productId == SUB_ID }
}

/** Re-verifies an active Play subscription around day 25 so users who rarely open Hrez are never cut off at day 35. */
class SubscriptionSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        Entitlement.load(c)
        if (Entitlement.unreadable || !Entitlement.state.subActive) return Result.success()
        val bc = BillingClient.newBuilder(c)
            .setListener { _, _ -> }
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        return try {
            val outcome = withTimeoutOrNull(20_000L) {
                val connected = suspendCancellableCoroutine<Boolean> { cont ->
                    bc.startConnection(object : BillingClientStateListener {
                        override fun onBillingSetupFinished(result: BillingResult) {
                            if (cont.isActive) cont.resume(result.responseCode == BillingResponseCode.OK)
                        }
                        override fun onBillingServiceDisconnected() {
                            if (cont.isActive) cont.resume(false)
                        }
                    })
                }
                if (!connected) return@withTimeoutOrNull null
                suspendCancellableCoroutine<Pair<Int, List<Purchase>>> { cont ->
                    bc.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()) { res, list ->
                        if (cont.isActive) cont.resume(res.responseCode to list)
                    }
                }
            } ?: return if (runAttemptCount < 12) Result.retry() else Result.success()

            val (code, purchases) = outcome
            if (code != BillingResponseCode.OK) return if (runAttemptCount < 12) Result.retry() else Result.success()
            val active = purchases.filter { Billing.hasSub(it) && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            if (active.isNotEmpty()) {
                active.forEach { Billing.acknowledgeIfNeeded(bc, it) }
                Entitlement.setSubscription(c, active = true)
                Billing.scheduleSync(c)
            } else {
                Entitlement.setSubscription(c, active = false)
                Billing.cancelSync(c)
            }
            Result.success()
        } finally {
            runCatching { bc.endConnection() }
        }
    }
}
