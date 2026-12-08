package com.ultrahacker.heynoob.billing

import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.ConsumeParams
import com.ultrahacker.heynoob.logging.AppLogger
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google Play Billing façade.
 *
 * Wires up BillingClient but ships with empty product lists — you populate the
 * catalog server-side or via the Play Console, then call [loadCatalog].
 *
 * Premium / coin / remove-ads / VIP products are all driven through here.
 * Real-money validation should happen on your backend before granting
 * consumable rewards; this client just hands off the purchase token.
 */
class BillingManager(private val context: Context) : PurchasesUpdatedListener {

    private var client: BillingClient? = null

    private val _state = MutableStateFlow(BillingState())
    val state: StateFlow<BillingState> = _state

    /** Fired once a purchase is acknowledged, with the productId that was
     * bought. HeyNoobApp wires this to actually grant the reward (coins,
     * etc.) -- BillingManager itself only handles the Play Billing side,
     * it doesn't know about SaveSystem/coins. */
    var onPurchaseCompleted: ((productId: String) -> Unit)? = null

    // Kept as two lists rather than one flat list because Play Billing
    // requires querying subscriptions with ProductType.SUBS, not INAPP --
    // querying heynoob.vip.monthly/yearly as INAPP (the previous single-
    // list version) would mean Play never returns their ProductDetails,
    // so those two would silently never appear as purchasable no matter
    // how correctly they're set up in Play Console.
    private val inAppProducts = listOf(
        "heynoob.coins.small",
        "heynoob.coins.medium",
        "heynoob.coins.large",
        "heynoob.premium_levels",
        "heynoob.remove_ads"
    )
    private val subscriptionProducts = listOf(
        "heynoob.vip.monthly",
        "heynoob.vip.yearly"
    )

    fun start() {
        AppLogger.i("Billing client start requested")
        client = BillingClient.newBuilder(context)
            .setListener(this)
            // enablePendingPurchases() (no-arg) was removed in Play Billing
            // Library 8 -- this is Google's documented direct equivalent
            // for apps that only sell one-time products (coins, remove
            // ads, premium levels), which is all this call ever covered.
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .build()
        client?.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                val connected = result.responseCode == BillingClient.BillingResponseCode.OK
                _state.value = _state.value.copy(connected = connected)
                AppLogger.i("Billing setup finished with code=${result.responseCode}; connected=$connected")
                if (connected) {
                    loadCatalog()
                    restorePendingPurchases()
                }
            }
            override fun onBillingServiceDisconnected() {
                _state.value = _state.value.copy(connected = false)
                AppLogger.w("Billing service disconnected")
            }
        })
    }

    fun loadCatalog() {
        val c = client ?: return
        AppLogger.i("Billing catalog query started")
        // BUGFIX (crash on every launch: "All products should be of the
        // same product type"): Play Billing Library 8.x enforces this at
        // runtime -- a single QueryProductDetailsParams.setProductList()
        // call may only contain products of ONE ProductType. The previous
        // code combined INAPP (coins/remove_ads/premium_levels) and SUBS
        // (vip.monthly/yearly) into one list, which threw this exception
        // synchronously inside onBillingSetupFinished on every single app
        // start -- the whole catalog silently failed to load (Shop always
        // showed no products), even though it looked like this file
        // already accounted for the SUBS/INAPP split by keeping two
        // separate id lists; those two lists still ended up merged into
        // one query. Fixed by issuing two separate queries and merging
        // their results into one product list once both return.
        val inAppParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                inAppProducts.map { id ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(id)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                }
            )
            .build()
        val subsParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                subscriptionProducts.map { id ->
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(id)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                }
            )
            .build()

        var inAppResults: List<com.android.billingclient.api.ProductDetails>? = null
        var subsResults: List<com.android.billingclient.api.ProductDetails>? = null

        fun publishIfBothDone() {
            val inApp = inAppResults ?: return
            val subs = subsResults ?: return
            val combined = inApp + subs
            _state.value = _state.value.copy(products = combined)
            AppLogger.i("Billing catalog query finished; products=${combined.size}")
        }

        // Play Billing Library 8 changed this callback's second parameter
        // from a raw List<ProductDetails> to a QueryProductDetailsResult
        // wrapping that list (plus a new unfetchedProductList -- not used
        // here, since ShopActivity already handles "product not found"
        // gracefully by simply not showing it).
        c.queryProductDetailsAsync(inAppParams) { result, queryResult ->
            inAppResults = queryResult.productDetailsList
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                AppLogger.w("Billing in-app catalog query failed with code=${result.responseCode}")
            }
            publishIfBothDone()
        }
        c.queryProductDetailsAsync(subsParams) { result, queryResult ->
            subsResults = queryResult.productDetailsList
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                AppLogger.w("Billing subscription catalog query failed with code=${result.responseCode}")
            }
            publishIfBothDone()
        }
    }

    /** Re-checks any purchase the player already paid for but that never
     * got fully processed (app killed between payment and consume/grant).
     * Called on every successful connect -- cheap, and it's the difference
     * between "player paid, got nothing" and "player paid, got it next
     * launch." */
    private fun restorePendingPurchases() {
        val c = client ?: return
        val inAppParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        c.queryPurchasesAsync(inAppParams) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                AppLogger.w("Billing restore query failed with code=${result.responseCode}")
                return@queryPurchasesAsync
            }
            purchases.forEach { handlePurchase(it) }
        }
        // Also check subscriptions (VIP monthly/yearly) -- queryPurchasesAsync
        // is scoped to one ProductType per call, so this needs its own
        // query. Previously missing entirely: a VIP purchase interrupted
        // between payment and acknowledge (app killed) would never get
        // acknowledged/granted on a later launch.
        val subsParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        c.queryPurchasesAsync(subsParams) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                AppLogger.w("Billing subscription restore query failed with code=${result.responseCode}")
                return@queryPurchasesAsync
            }
            purchases.forEach { handlePurchase(it) }
        }
    }

    fun purchase(activity: android.app.Activity, productId: String) {
        val c = client ?: return
        val details = _state.value.products.firstOrNull { it.productId == productId } ?: run {
            AppLogger.w("Billing purchase requested for unknown product: $productId")
            return
        }
        AppLogger.i("Billing purchase flow started for $productId")
        val flowParams = com.android.billingclient.api.BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    com.android.billingclient.api.BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        c.launchBillingFlow(activity, flowParams)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            AppLogger.w("Billing purchase update failed with code=${result.responseCode}")
            return
        }
        purchases?.forEach { purchase ->
            AppLogger.i("Billing purchase updated: ${purchase.purchaseToken}")
            handlePurchase(purchase)
        }
    }

    /** Coin packs are consumable: the same product can be bought again, so
     * it must be *consumed* (not just acknowledged) after granting the
     * reward. premium_levels/remove_ads/vip are one-time or subscription
     * entitlements and only need acknowledging. */
    private val consumableProducts = setOf(
        "heynoob.coins.small", "heynoob.coins.medium", "heynoob.coins.large"
    )

    private fun handlePurchase(p: Purchase) {
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val isConsumable = p.products.any { it in consumableProducts }
        if (isConsumable) {
            AppLogger.i("Consuming purchase ${p.purchaseToken}")
            val params = ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
            client?.consumeAsync(params) { result, _ ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    p.products.forEach { productId -> onPurchaseCompleted?.invoke(productId) }
                } else {
                    AppLogger.w("Billing consume failed with code=${result.responseCode}, reward NOT granted for ${p.purchaseToken}")
                }
            }
        } else if (!p.isAcknowledged) {
            AppLogger.i("Acknowledging purchase ${p.purchaseToken}")
            val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
            client?.acknowledgePurchase(params) { result ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    p.products.forEach { productId -> onPurchaseCompleted?.invoke(productId) }
                } else {
                    AppLogger.w("Billing acknowledge failed with code=${result.responseCode}, reward NOT granted for ${p.purchaseToken}")
                }
            }
        }
        // else: non-consumable already acknowledged in a prior session --
        // nothing to do, it was already granted then.
    }

    fun shutdown() {
        AppLogger.i("Billing client shutdown")
        client?.endConnection()
        client = null
    }
}

data class BillingState(
    val connected: Boolean = false,
    val products: List<com.android.billingclient.api.ProductDetails> = emptyList()
)