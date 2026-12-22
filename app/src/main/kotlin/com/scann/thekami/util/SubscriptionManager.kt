package com.scann.thekami.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.scann.thekami.model.AdEntitlement
import com.scann.thekami.model.PrepaidPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class SubscriptionState(
    val entitlement: AdEntitlement = AdEntitlement(),
    val initialCheckComplete: Boolean = false,
    val checkingOwnership: Boolean = false,
    val ownershipError: Boolean = false,
    val loadingOffers: Boolean = false,
    val prices: Map<PrepaidPlan, String> = emptyMap(),
    val offersError: Boolean = false,
    val checkoutInProgress: Boolean = false,
    val checkoutError: String? = null,
    val acknowledgementError: Boolean = false
)

/** One Play connection and one entitlement for the process. Entry points and state are main-thread confined. */
internal object SubscriptionManager {
    const val PRODUCT_ID = "remove_ads"

    private data class Offer(val product: ProductDetails, val token: String, val price: String)

    private val main = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow(SubscriptionState())
    val state = mutableState.asStateFlow()

    private lateinit var app: Context
    private lateinit var client: BillingClient
    private var connecting = false
    private var needsOwnership = false
    private var needsOffers = false
    private var queryingOwnership = false
    private var queryingOffers = false
    private var ownershipRevision = 0
    private var offers: Map<PrepaidPlan, Offer> = emptyMap()
    private val acknowledging = mutableSetOf<String>()
    private val failedAcknowledgements = mutableSetOf<String>()
    private val scheduledAcknowledgementRetry = mutableSetOf<String>()

    fun initialize(context: Context) {
        if (::client.isInitialized) return
        app = context.applicationContext
        mutableState.value = SubscriptionState(entitlement = AdEntitlement(AppPreferences.lastKnownSubscribed(app)))
        client = BillingClient.newBuilder(app)
            .setListener { result, purchases -> main.post { onPurchaseUpdate(result, purchases.orEmpty()) } }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().enablePrepaidPlans().build()
            )
            .enableAutoServiceReconnection()
            .build()
        refreshPurchases()
    }

    fun blocksAds(context: Context): Boolean {
        val current = state.value
        // Also guard load/show paths reached from settings before initial ownership settles.
        if (::client.isInitialized && !current.initialCheckComplete) return true
        val entitlement = if (::client.isInitialized) current.entitlement else AdEntitlement(AppPreferences.lastKnownSubscribed(context))
        return entitlement.blocksAds(AppPreferences.adFreePassStore(context).isAdFree())
    }

    fun refreshPurchases() {
        if (!::client.isInitialized || queryingOwnership || needsOwnership) return
        needsOwnership = true
        mutableState.value = state.value.copy(checkingOwnership = true, ownershipError = false)
        connectAndDrain()
    }

    fun loadOffers() {
        if (queryingOffers || needsOffers) return
        needsOffers = true
        offers = emptyMap()
        mutableState.value = state.value.copy(loadingOffers = true, prices = emptyMap(), offersError = false, checkoutError = null)
        connectAndDrain()
    }

    fun buy(activity: Activity, plan: PrepaidPlan) {
        val current = state.value
        val offer = offers[plan] ?: return
        if (activity.isFinishing || activity.isDestroyed || !current.initialCheckComplete ||
            current.checkingOwnership || current.ownershipError ||
            current.entitlement.subscribed || current.entitlement.pending || current.checkoutInProgress) return
        if (!client.isReady) {
            mutableState.value = current.copy(checkoutError = "Google Play disconnected. Try again.")
            return
        }
        val item = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(offer.product).setOfferToken(offer.token).build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build()
        mutableState.value = current.copy(checkoutInProgress = true, checkoutError = null)
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingResponseCode.OK) onPurchaseUpdate(result, emptyList())
    }

    private fun connectAndDrain() {
        if (client.isReady) {
            drainQueries()
        } else if (!connecting) {
            connecting = true
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    main.post {
                        connecting = false
                        if (result.responseCode == BillingResponseCode.OK) drainQueries()
                        else failQueuedQueries()
                    }
                }

                override fun onBillingServiceDisconnected() {
                    // The next foreground refresh or retry will reconnect.
                }
            })
        }
    }

    private fun failQueuedQueries() {
        if (needsOwnership) {
            needsOwnership = false
            completeOwnershipQuery(null)
        }
        if (needsOffers) {
            needsOffers = false
            mutableState.value = state.value.copy(loadingOffers = false, offersError = true)
        }
    }

    private fun drainQueries() {
        if (needsOwnership && !queryingOwnership) {
            needsOwnership = false
            queryingOwnership = true
            val revision = ownershipRevision
            val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
            client.queryPurchasesAsync(params) { result, purchases ->
                main.post {
                    queryingOwnership = false
                    // A newer checkout callback takes precedence over an older query snapshot.
                    if (revision != ownershipRevision) {
                        refreshPurchases()
                        return@post
                    }
                    val owned = purchases.takeIf { result.responseCode == BillingResponseCode.OK }
                    completeOwnershipQuery(owned)
                }
            }
        }
        if (needsOffers && !queryingOffers) {
            needsOffers = false
            queryingOffers = true
            val product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build()
            val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
            client.queryProductDetailsAsync(params) { result, details ->
                main.post {
                    queryingOffers = false
                    val matched = details.productDetailsList.singleOrNull { it.productId == PRODUCT_ID }
                    offers = if (result.responseCode == BillingResponseCode.OK && matched != null) {
                        prepaidOffers(matched)
                    } else emptyMap()
                    mutableState.value = state.value.copy(
                        loadingOffers = false, prices = offers.mapValues { it.value.price }, offersError = offers.isEmpty()
                    )
                }
            }
        }
    }

    private fun prepaidOffers(product: ProductDetails): Map<PrepaidPlan, Offer> =
        product.subscriptionOfferDetails.orEmpty().mapNotNull { offer ->
            val plan = PrepaidPlan.entries.firstOrNull { it.basePlanId == offer.basePlanId } ?: return@mapNotNull null
            val phase = offer.pricingPhases.pricingPhaseList.singleOrNull() ?: return@mapNotNull null
            if (offer.offerId != null || phase.recurrenceMode != ProductDetails.RecurrenceMode.NON_RECURRING ||
                !plan.matchesPeriod(phase.billingPeriod) || phase.formattedPrice.isBlank() || offer.offerToken.isBlank()
            ) return@mapNotNull null
            plan to Offer(product, offer.offerToken, phase.formattedPrice)
        }.toMap()

    private fun onPurchaseUpdate(result: BillingResult, purchases: List<Purchase>) {
        val error = when (result.responseCode) {
            BillingResponseCode.OK, BillingResponseCode.USER_CANCELED, BillingResponseCode.ITEM_ALREADY_OWNED -> null
            else -> "Google Play couldn’t complete checkout. Try again."
        }
        mutableState.value = state.value.copy(checkoutInProgress = false, checkoutError = error)
        if (result.responseCode == BillingResponseCode.OK) {
            val update = purchases.removeAdsPurchases()
            updateEntitlement(state.value.entitlement.mergeUpdate(update.entitlement()))
            acknowledge(update)
        }
        if (result.responseCode == BillingResponseCode.OK || result.responseCode == BillingResponseCode.ITEM_ALREADY_OWNED) {
            ownershipRevision++
            refreshPurchases()
        }
    }

    private fun completeOwnershipQuery(purchases: List<Purchase>?) {
        val owned = purchases?.removeAdsPurchases()
        updateEntitlement(state.value.entitlement.reconcile(owned?.entitlement()))
        if (owned != null) {
            val unacknowledged = owned.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }
                .map { it.purchaseToken }.toSet()
            failedAcknowledgements.retainAll(unacknowledged)
            scheduledAcknowledgementRetry.retainAll(unacknowledged)
        }
        mutableState.value = state.value.copy(
            initialCheckComplete = true, checkingOwnership = false, ownershipError = owned == null,
            acknowledgementError = failedAcknowledgements.isNotEmpty()
        )
        if (owned != null) acknowledge(owned)
    }

    private fun updateEntitlement(entitlement: AdEntitlement) {
        if (entitlement.subscribed != state.value.entitlement.subscribed) {
            AppPreferences.saveLastKnownSubscribed(app, entitlement.subscribed)
        }
        mutableState.value = state.value.copy(entitlement = entitlement)
    }

    private fun acknowledge(purchases: List<Purchase>) {
        purchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && !it.isAcknowledged }.forEach { purchase ->
            val token = purchase.purchaseToken
            if (token.isBlank() || !acknowledging.add(token)) return@forEach
            val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()
            client.acknowledgePurchase(params) { result ->
                main.post {
                    acknowledging.remove(token)
                    if (result.responseCode == BillingResponseCode.OK) {
                        failedAcknowledgements.remove(token)
                        scheduledAcknowledgementRetry.remove(token)
                    } else if (state.value.entitlement.subscribed) {
                        failedAcknowledgements.add(token)
                        // Requery before one automatic retry; later foreground checks can retry again.
                        if (result.responseCode in retryableAcknowledgementErrors && scheduledAcknowledgementRetry.add(token)) {
                            main.postDelayed({ if (token in failedAcknowledgements) refreshPurchases() }, 2_000L)
                        }
                    }
                    mutableState.value = state.value.copy(acknowledgementError = failedAcknowledgements.isNotEmpty())
                }
            }
        }
    }

    private fun List<Purchase>.removeAdsPurchases() = filter { PRODUCT_ID in it.products }

    private fun List<Purchase>.entitlement() = AdEntitlement(
        subscribed = any { it.purchaseState == Purchase.PurchaseState.PURCHASED },
        pending = any { it.purchaseState == Purchase.PurchaseState.PENDING || it.pendingPurchaseUpdate != null }
    )

    private val retryableAcknowledgementErrors = setOf(
        BillingResponseCode.NETWORK_ERROR, BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.ERROR
    )
}
