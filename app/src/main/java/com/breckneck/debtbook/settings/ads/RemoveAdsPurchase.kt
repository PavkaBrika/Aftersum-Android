package com.breckneck.debtbook.settings.ads

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import androidx.core.net.toUri
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private val recoveryCodePattern = Regex("[0-9a-f]{32}")
private val orderNumberPattern = Regex("[1-9][0-9]{0,15}")
internal const val DEFAULT_REMOVE_ADS_PRICE_KOPECKS = 29_900

internal enum class PurchaseState(val apiName: String) {
    Available("available"),
    Pending("pending"),
    Owned("owned"),
    Refunded("refunded"),
}

internal data class RemoveAdsStatus(
    val state: PurchaseState,
    val priceKopecks: Int,
    val checkoutUrl: String? = null,
    val recoveryCode: String? = null,
    val showRecoverySheet: Boolean = false,
    val order: RemoveAdsOrder? = null,
    val paymentIssue: RemoveAdsPaymentIssue? = null,
)

internal data class RemoveAdsOrder(val number: String, val amountKopecks: Int?)
internal data class RemoveAdsPaymentIssue(val order: RemoveAdsOrder?)

@Singleton
internal class RemoveAdsPurchase @Inject constructor(@ApplicationContext context: Context) {
    private val endpoint = BuildConfig.PAYMENTS_URL.takeIf { it.isNotEmpty() }
    private val legacySocketFactory by lazy {
        context.resources.openRawResource(R.raw.isrg_root_x1).use(::legacyPaymentSocketFactory)
    }
    private val file = AtomicFile(File(context.noBackupFilesDir, "robokassa-remove-ads.json"))
    private val mutex = Mutex()
    @Volatile private var local = readLocal()
    private val _owned = MutableStateFlow(local?.let { it.origin == endpoint && it.state == PurchaseState.Owned } == true)
    val owned = _owned.asStateFlow()
    val available: Boolean get() = endpoint != null
    val hasPendingOrder: Boolean get() = currentLocal()?.state == PurchaseState.Pending

    suspend fun cachedStatus(): RemoveAdsStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = currentLocal()
            val state = saved?.state ?: PurchaseState.Available
            val price = saved?.order?.amountKopecks?.takeIf { state == PurchaseState.Pending } ?: DEFAULT_REMOVE_ADS_PRICE_KOPECKS
            RemoveAdsStatus(state, price, order = saved?.order).withLocalDetails()
        }
    }

    suspend fun status(): RemoveAdsStatus = withLocalPurchase { code ->
        updateStatus(code, request(code))
    }

    suspend fun startCheckout(expectedPriceKopecks: Int): RemoveAdsStatus = withLocalPurchase { savedCode ->
        // A repurchase needs its own code so the refunded order stays revoked.
        val code = if (currentLocal()?.state == PurchaseState.Refunded) newCode() else savedCode
        if (!owned.value) saveOwnership(code, PurchaseState.Pending, order = currentLocal()?.order)
        updateStatus(code, request(code, expectedPriceKopecks))
    }

    suspend fun restore(input: String): RemoveAdsStatus? {
        val code = input.filterNot { it.isWhitespace() || it == '-' }.lowercase()
        if (!recoveryCodePattern.matches(code)) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val saved = currentLocal()
                if (saved?.state == PurchaseState.Owned) return@withLock null
                val purchase = request(code)
                if (purchase.state != PurchaseState.Owned) return@withLock null
                // A payment confirmation can still arrive for the checkout started on this device.
                val pending = saved?.takeIf { it.state == PurchaseState.Pending && it.code != code }
                    ?.let { PendingCheckout(it.code, it.order) }
                saveOwnership(code, purchase.state, order = purchase.order, pendingCheckout = pending)
                purchase.withLocalDetails()
            }
        }
    }

    suspend fun acknowledgeRecoveryCode(code: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = currentLocal() ?: return@withLock
            if (saved.showRecoverySheet && formatCode(saved.code) == code) {
                saveOwnership(saved.code, saved.state, order = saved.order, pendingCheckout = saved.pendingCheckout)
            }
        }
    }

    private fun formatCode(code: String) = code.chunked(8).joinToString("-")

    suspend fun refreshSavedPurchase() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = currentLocal() ?: return@withLock
            if (saved.state != PurchaseState.Pending && saved.state != PurchaseState.Owned) return@withLock
            try {
                updateStatus(saved.code, request(saved.code))
            } catch (_: IOException) {
                // Preserve verified ownership and the pending purchase when offline.
            }
        }
    }

    suspend fun resetTestPurchase() {
        check(BuildConfig.DEBUG && available)
        withContext(Dispatchers.IO) {
            mutex.withLock { newCode() }
        }
    }

    private fun updateStatus(code: String, status: RemoveAdsStatus): RemoveAdsStatus {
        val previous = currentLocal()
        val pending = previous?.pendingCheckout
        if (status.state == PurchaseState.Refunded && pending != null) {
            // Resume the earlier checkout once the restored purchase stops granting access.
            saveOwnership(pending.code, PurchaseState.Pending, order = pending.order)
            return RemoveAdsStatus(
                PurchaseState.Pending,
                pending.order?.amountKopecks ?: DEFAULT_REMOVE_ADS_PRICE_KOPECKS,
                order = pending.order,
            ).withLocalDetails()
        }
        val state = if (previous?.state == PurchaseState.Owned && status.state != PurchaseState.Refunded) {
            PurchaseState.Owned
        } else {
            status.state
        }
        val showRecoverySheet = state == PurchaseState.Owned &&
            (previous?.state == PurchaseState.Pending || previous?.showRecoverySheet == true)
        val order = status.order ?: previous?.order?.takeIf { previous.code == code && state != PurchaseState.Available }
        saveOwnership(code, state, showRecoverySheet, order, pending)
        return status.copy(
            state = state,
            checkoutUrl = status.checkoutUrl.takeIf { state == PurchaseState.Pending },
            order = order,
        ).withLocalDetails()
    }

    private fun RemoveAdsStatus.withLocalDetails(): RemoveAdsStatus {
        val saved = currentLocal() ?: return this
        val active = state == PurchaseState.Owned
        val issue = if (state == PurchaseState.Pending) {
            RemoveAdsPaymentIssue(order)
        } else {
            saved.pendingCheckout?.let { RemoveAdsPaymentIssue(it.order) }
        }
        return copy(
            recoveryCode = if (active) formatCode(saved.code) else null,
            showRecoverySheet = active && saved.showRecoverySheet,
            paymentIssue = issue,
        )
    }

    private suspend fun <T> withLocalPurchase(block: (String) -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                block(currentLocal()?.code ?: newCode())
            }
        }

    private fun currentLocal() = local?.takeIf { it.origin == endpoint }

    private fun newCode(): String =
        UUID.randomUUID().toString().replace("-", "").also { saveOwnership(it, PurchaseState.Available) }

    private fun saveOwnership(
        code: String,
        state: PurchaseState,
        showRecoverySheet: Boolean = false,
        order: RemoveAdsOrder? = null,
        pendingCheckout: PendingCheckout? = null,
    ) {
        val origin = endpoint ?: throw IOException("Purchase unavailable")
        val next = LocalPurchase(origin, code, state, showRecoverySheet, order, pendingCheckout)
        if (local == next) return
        val output = file.startWrite()
        try {
            val data = JSONObject()
                .put("origin", next.origin)
                .put("code", next.code)
                .put("state", next.state.apiName)
                .put("showRecoverySheet", next.showRecoverySheet)
                .put("orderNumber", next.order?.number)
                .put("orderAmountKopecks", next.order?.amountKopecks)
                .put("pendingCheckout", next.pendingCheckout?.let {
                    JSONObject().put("code", it.code)
                        .put("orderNumber", it.order?.number)
                        .put("orderAmountKopecks", it.order?.amountKopecks)
                })
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
        local = next
        _owned.value = next.state == PurchaseState.Owned
    }

    private fun readLocal(): LocalPurchase? = try {
        val data = JSONObject(String(file.readFully(), Charsets.UTF_8))
        val state = PurchaseState.entries.single { it.apiName == data.getString("state") }
        LocalPurchase(
            origin = data.getString("origin"),
            code = data.getString("code"),
            state = state,
            showRecoverySheet = data.optBoolean("showRecoverySheet"),
            order = readOrder(data),
            pendingCheckout = data.optJSONObject("pendingCheckout")?.let { pending ->
                val code = pending.optString("code")
                code.takeIf(recoveryCodePattern::matches)?.let { PendingCheckout(it, readOrder(pending)) }
            },
        ).takeIf { recoveryCodePattern.matches(it.code) }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    } catch (_: NoSuchElementException) {
        null
    }

    private fun request(code: String, expectedPriceKopecks: Int? = null): RemoveAdsStatus {
        val origin = endpoint ?: throw IOException("Purchase unavailable")
        val path = if (expectedPriceKopecks != null) "/v1/remove-ads/checkout" else "/v1/remove-ads"
        val connection = URI.create(origin + path).toURL().openConnection() as HttpURLConnection
        return try {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.N_MR1 && connection is HttpsURLConnection) {
                connection.sslSocketFactory = legacySocketFactory
            }
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $code")
            connection.setRequestProperty("Accept", "application/json")
            if (expectedPriceKopecks != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { stream ->
                    val body = JSONObject().put("priceKopecks", expectedPriceKopecks)
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            if (connection.responseCode != 200) throw IOException("Purchase status unavailable")
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val body = JSONObject(reader.readText())
                val price = body.getInt("priceKopecks")
                val state = PurchaseState.entries.singleOrNull { it.apiName == body.getString("state") }
                val mode = if (BuildConfig.DEBUG) "test" else "live"
                if (state == null || price <= 0 || body.getString("mode") != mode) {
                    throw IOException("Invalid purchase status")
                }
                val url = body.optString("checkoutUrl").takeIf { it.isNotEmpty() }?.let(::checkedCheckoutUrl)
                RemoveAdsStatus(
                    state = state,
                    priceKopecks = price,
                    checkoutUrl = url,
                    order = readOrder(body),
                )
            }
        } catch (error: JSONException) {
            throw IOException("Invalid purchase status", error)
        } finally {
            connection.disconnect()
        }
    }

    private fun readOrder(data: JSONObject): RemoveAdsOrder? {
        val number = data.optString("orderNumber").takeIf(orderNumberPattern::matches) ?: return null
        return RemoveAdsOrder(number, data.optInt("orderAmountKopecks").takeIf { it > 0 })
    }

    private fun checkedCheckoutUrl(url: String): String {
        val uri = try {
            URI.create(url)
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid checkout URL", error)
        }
        if (uri.scheme != "https" || uri.rawAuthority != "auth.robokassa.ru" ||
            uri.rawPath != "/Merchant/Index.aspx" || uri.rawFragment != null
        ) {
            throw IOException("Invalid checkout URL")
        }
        val expectedFlags = if (BuildConfig.DEBUG) listOf("1") else emptyList()
        if (url.toUri().getQueryParameters("IsTest") != expectedFlags) throw IOException("Invalid checkout mode")
        return url
    }

    private data class LocalPurchase(
        val origin: String,
        val code: String,
        val state: PurchaseState,
        val showRecoverySheet: Boolean,
        val order: RemoveAdsOrder?,
        val pendingCheckout: PendingCheckout?,
    )

    private data class PendingCheckout(val code: String, val order: RemoveAdsOrder?)
}
