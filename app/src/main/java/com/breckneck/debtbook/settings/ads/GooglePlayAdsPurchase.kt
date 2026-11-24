package com.breckneck.debtbook.settings.ads

import android.app.Activity
import android.content.Context
import android.util.AtomicFile
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.breckneck.debtbook.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject

private const val PRODUCT_ID = "remove_ads"
private const val BILLING_TIMEOUT = 8_000L

internal data class PlayAdsOffer(
    val price: String,
    val details: ProductDetails,
    val offerToken: String,
)

@Singleton
internal class GooglePlayAdsPurchase @Inject constructor(@ApplicationContext context: Context) {
    private val endpoint = BuildConfig.PAYMENTS_URL
    private val mode = if (BuildConfig.DEBUG) "test" else "live"
    val available = BuildConfig.PLAY_PAYMENTS_BUILD && endpoint.isNotEmpty()
    private val file = AtomicFile(File(context.noBackupFilesDir, "play-remove-ads.json"))
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val billingConnection = Mutex()
    private val verification = Mutex()
    private var local = if (available) readLocal() else null
    private val _state = MutableStateFlow(local?.state ?: PurchaseState.Available)
    val state = _state.asStateFlow()

    private val billing by lazy {
        BillingClient.newBuilder(context)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .setListener { result, purchases ->
                if (result.responseCode == BillingResponseCode.OK && !purchases.isNullOrEmpty()) {
                    applicationScope.launch { runCatchingPurchase { reconcile(purchases) } }
                }
            }
            .build()
    }

    suspend fun route(): PaymentRoute {
        if (!BuildConfig.PLAY_PAYMENTS_BUILD) return PaymentRoute.Robokassa
        val country = if (available && connect()) withTimeoutOrNull(BILLING_TIMEOUT) {
            suspendCancellableCoroutine<String?> { continuation ->
                billing.getBillingConfigAsync(GetBillingConfigParams.newBuilder().build()) { result, config ->
                    if (continuation.isActive) {
                        continuation.resume(config?.countryCode.takeIf { result.responseCode == BillingResponseCode.OK })
                    }
                }
            }
        } else null
        return paymentRoute(BuildConfig.PLAY_PAYMENTS_BUILD, country)
    }

    suspend fun offer(): PlayAdsOffer? {
        if (!request().optBoolean("enabled") || !connect()) return null
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.INAPP).build(),
            ),
        ).build()
        val product = withTimeoutOrNull(BILLING_TIMEOUT) { billing.queryProductDetails(params) }
            ?.takeIf { it.billingResult.responseCode == BillingResponseCode.OK }
            ?.productDetailsList?.singleOrNull() ?: return null
        val offer = product.oneTimePurchaseOfferDetailsList?.singleOrNull() ?: return null
        return PlayAdsOffer(offer.formattedPrice, product, offer.offerToken ?: return null)
    }

    suspend fun launch(activity: Activity, offer: PlayAdsOffer) {
        if (!connect() || activity.isFinishing || activity.isDestroyed) throw IOException("Play checkout unavailable")
        val details = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(offer.details).setOfferToken(offer.offerToken).build()
        val result = billing.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(details)).build(),
        )
        when (result.responseCode) {
            BillingResponseCode.OK, BillingResponseCode.USER_CANCELED -> Unit
            BillingResponseCode.ITEM_ALREADY_OWNED -> refresh()
            else -> throw IOException("Play checkout unavailable")
        }
    }

    suspend fun refresh(queryAccount: Boolean = true): Boolean {
        if (!available) return false
        var accountChecked = false
        verification.withLock {
            val saved = local
            if (saved != null && saved.state in activeStates) verify(saved.token)
            if (queryAccount && _state.value != PurchaseState.Owned && connect()) {
                val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
                val result = withTimeoutOrNull(BILLING_TIMEOUT) { billing.queryPurchasesAsync(params) }
                if (result?.billingResult?.responseCode == BillingResponseCode.OK) {
                    updateFromPlay(result.purchasesList)
                    accountChecked = true
                }
            }
        }
        return accountChecked
    }

    suspend fun refreshSavedPurchase() {
        if (_state.value in activeStates) runCatchingPurchase { refresh() }
    }

    private suspend fun reconcile(purchases: List<Purchase>) = verification.withLock {
        updateFromPlay(purchases)
    }

    private suspend fun updateFromPlay(purchases: List<Purchase>) {
        val matching = purchases.filter { PRODUCT_ID in it.products }
        val purchase = matching.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            ?: matching.firstOrNull { it.purchaseState == Purchase.PurchaseState.PENDING }
            ?: return
        if (local?.state != PurchaseState.Owned || local?.token == purchase.purchaseToken) {
            if (local?.token != purchase.purchaseToken) save(purchase.purchaseToken, PurchaseState.Pending)
            verify(purchase.purchaseToken)
        }
    }

    private suspend fun verify(token: String) {
        val next = when (request(token).getStringOrNull("state")) {
            "owned" -> PurchaseState.Owned
            "pending" -> if (_state.value == PurchaseState.Owned) return else PurchaseState.Pending
            "refunded" -> PurchaseState.Refunded
            else -> throw IOException("Unknown Play purchase state")
        }
        save(token, next)
    }

    private suspend fun connect() = withTimeoutOrNull(BILLING_TIMEOUT) {
        billingConnection.withLock {
            if (billing.isReady) return@withLock true
            suspendCancellableCoroutine { continuation ->
                billing.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (continuation.isActive) continuation.resume(result.responseCode == BillingResponseCode.OK)
                    }

                    override fun onBillingServiceDisconnected() {
                        if (continuation.isActive) continuation.resume(false)
                    }
                })
            }
        }
    } == true

    private suspend fun request(token: String? = null): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI.create("$endpoint/v1/play/remove-ads").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 25_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            if (token != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(JSONObject().put("token", token).toString().toByteArray()) }
            }
            if (connection.responseCode != 200) throw IOException("Play verification unavailable")
            val response = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            if (response.getStringOrNull("mode") != mode) throw IOException("Invalid Play verification mode")
            response
        } catch (error: JSONException) {
            throw IOException("Invalid Play verification response", error)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun save(token: String, state: PurchaseState) {
        val next = LocalPurchase(token, state)
        if (local == next) return
        withContext(Dispatchers.IO) {
            val output = file.startWrite()
            try {
                val data = JSONObject().put("origin", endpoint).put("token", token).put("state", state.apiName)
                output.write(data.toString().toByteArray())
                file.finishWrite(output)
            } catch (error: IOException) {
                file.failWrite(output)
                throw error
            }
        }
        local = next
        _state.value = state
    }

    private fun readLocal(): LocalPurchase? = try {
        val data = JSONObject(String(file.readFully()))
        val state = PurchaseState.entries.singleOrNull { it.apiName == data.getString("state") }
        val token = data.getString("token")
        if (data.getString("origin") == endpoint && state != null && token.isNotBlank()) LocalPurchase(token, state)
        else null
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun JSONObject.getStringOrNull(key: String) = optString(key).takeIf { it.isNotEmpty() && !isNull(key) }

    private data class LocalPurchase(val token: String, val state: PurchaseState)

    private companion object {
        val activeStates = setOf(PurchaseState.Pending, PurchaseState.Owned)

        suspend fun runCatchingPurchase(action: suspend () -> Unit) {
            try {
                action()
            } catch (_: IOException) {
                // The stored entitlement remains usable until the next successful verification.
            }
        }
    }
}
