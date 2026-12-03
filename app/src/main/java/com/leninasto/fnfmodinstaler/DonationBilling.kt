package com.leninasto.fnfmodinstaler

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

class DonationBilling(private val activity: MainActivity) {
    private val productId = "donation_100"
    private val recognizedIds = setOf(productId, "donation_030", "donation_050", "donation_200", "donation_300", "donation_500")
    var products by mutableStateOf<List<ProductDetails>>(emptyList())
        private set
    var message by mutableStateOf<Int?>(null)
        private set
    private var connected = false
    private var connecting = false
    private var wantProducts = false
    private val preferences = activity.getSharedPreferences("support_purchase", 0)
    var adFree by mutableStateOf(preferences.getBoolean("ad_free", false))
        private set
    var purchaseStatusKnown by mutableStateOf(adFree)
        private set
    private val acknowledging = mutableSetOf<String>()
    private val client = BillingClient.newBuilder(activity)
        .setListener { result, purchases ->
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> purchases?.forEach(::process)
                BillingClient.BillingResponseCode.USER_CANCELED -> Unit
                else -> message = R.string.donation_unavailable
            }
        }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun refreshPurchases() {
        if (connected) queryPurchases() else connect()
    }

    fun loadProducts() {
        products = emptyList()
        message = R.string.donation_loading
        wantProducts = true
        if (connected) { queryPurchases(); queryProducts() } else connect()
    }

    private fun connect() {
        if (connecting) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                connected = result.responseCode == BillingClient.BillingResponseCode.OK
                if (connected) {
                    queryPurchases()
                    if (wantProducts) queryProducts()
                } else if (wantProducts) message = R.string.donation_unavailable
            }

            override fun onBillingServiceDisconnected() { connected = false }
        })
    }

    private fun queryProducts() {
        wantProducts = false
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder().setProductId(productId)
                .setProductType(BillingClient.ProductType.INAPP).build()
        )).build()
        client.queryProductDetailsAsync(params) { result, details ->
            products = if (result.responseCode == BillingClient.BillingResponseCode.OK)
                details.productDetailsList else emptyList()
            message = if (products.isEmpty()) R.string.donation_unavailable else null
        }
    }

    private fun queryPurchases() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                adFree = purchases.any { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any { id -> id in recognizedIds } }
                preferences.edit().putBoolean("ad_free", adFree).apply()
                purchaseStatusKnown = true
                purchases.forEach(::process)
            } else if (!purchaseStatusKnown) message = R.string.donation_unavailable
        }
    }

    private fun process(purchase: Purchase) {
        if (purchase.products.none { it in recognizedIds }) return
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            message = R.string.donation_pending
        } else if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
            adFree = true
            purchaseStatusKnown = true
            preferences.edit().putBoolean("ad_free", true).apply()
            message = R.string.donation_thanks
            if (!purchase.isAcknowledged && acknowledging.add(purchase.purchaseToken)) {
                val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                client.acknowledgePurchase(params) {
                    acknowledging.remove(purchase.purchaseToken)
                }
            }
        }
    }

    fun purchase(product: ProductDetails) {
        if (adFree || !purchaseStatusKnown) return
        val offer = product.oneTimePurchaseOfferDetails ?: return
        val itemBuilder = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product)
        offer.offerToken?.let(itemBuilder::setOfferToken)
        val item = itemBuilder.build()
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK) message = R.string.donation_unavailable
    }

    fun close() = client.endConnection()
}
