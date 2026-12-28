package dz.hrez.app.data

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import java.lang.ref.WeakReference

/** Google Play Billing wrapper (play flavor only). Direct builds use a no-op stub. */
object Billing : PurchasesUpdatedListener {
    const val SUB_ID = "hrez_premium"
    private const val PLAN_MONTHLY = "monthly"
    private const val PLAN_YEARLY = "yearly"
    private const val OFFER_TRIAL = "trial-7d"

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

    private fun hasSub(purchase: Purchase): Boolean = purchase.productsList.any { it.productId == SUB_ID }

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
                } else {
                    val lapsed = Entitlement.setSubscription(c, active = false)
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
        }
    }

    private fun acknowledgeIfNeeded(bc: BillingClient, purchase: Purchase) {
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        bc.acknowledgePurchase(params) { /* Retry happens automatically on the next refresh() if transient. */ }
    }
}
