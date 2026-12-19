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
// Temporarily pause ads and the paywall. A late confirmation still belongs to the same order.
private const val PAYMENT_CONFIRMATION_WAIT_MS = 10 * 60_000L

internal fun remainingPaymentConfirmationMillis(
    checkoutStartedAtMillis: Long?,
    nowMillis: Long = System.currentTimeMillis(),
): Long {
    if (checkoutStartedAtMillis == null || checkoutStartedAtMillis !in 1..nowMillis) return 0
    return (PAYMENT_CONFIRMATION_WAIT_MS - (nowMillis - checkoutStartedAtMillis)).coerceAtLeast(0)
}

internal enum class PurchaseState(val apiName: String) {
    Available("available"),
    Pending("pending"),
    Owned("owned"),
    Refunded("refunded"),
    Moved("moved"),
}

internal data class RemoveAdsStatus(
    val state: PurchaseState,
    val priceKopecks: Int,
    val checkoutUrl: String? = null,
    val recoveryCode: String? = null,
    val showRecoverySheet: Boolean = false,
    val order: RemoveAdsOrder? = null,
    val checkoutStartedAtMillis: Long? = null,
)

internal data class RemoveAdsOrder(val number: String, val amountKopecks: Int?, val source: PurchaseSource? = null)

internal class CheckoutRequestException(val category: CheckoutError, cause: Throwable? = null) :
    IOException("Checkout request failed", cause)

@Singleton
internal class RemoveAdsPurchase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val analytics: PurchaseAnalytics,
) {
    private val endpoint = BuildConfig.PAYMENTS_URL.takeIf { it.isNotEmpty() }
    private val legacySocketFactory by lazy {
        context.resources.openRawResource(R.raw.isrg_root_x1).use(::legacyPaymentSocketFactory)
    }
    private val file = AtomicFile(File(context.noBackupFilesDir, "robokassa-remove-ads.json"))
    private val mutex = Mutex()
    @Volatile private var local = readLocal()
    private val _owned = MutableStateFlow(local?.let { it.origin == endpoint && it.state == PurchaseState.Owned } == true)
    val owned = _owned.asStateFlow()
    private val _offerPrice = MutableStateFlow(DEFAULT_REMOVE_ADS_PRICE_KOPECKS)
    val offerPrice = _offerPrice.asStateFlow()
    val available: Boolean get() = endpoint != null
    private val _checkoutStartedAt = MutableStateFlow(currentLocal()?.checkoutStartedAtMillis)
    val checkoutStartedAt = _checkoutStartedAt.asStateFlow()
    val isAwaitingPaymentConfirmation: Boolean
        get() = remainingPaymentConfirmationMillis(checkoutStartedAt.value) > 0

    suspend fun cachedStatus(): RemoveAdsStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = currentLocal()
            val state = saved?.state ?: PurchaseState.Available
            val price = saved?.order?.amountKopecks?.takeIf { state == PurchaseState.Pending } ?: offerPrice.value
            RemoveAdsStatus(
                state,
                price,
                order = saved?.order,
                checkoutStartedAtMillis = saved?.checkoutStartedAtMillis,
            ).withRecoveryCode()
        }
    }

    suspend fun status(): RemoveAdsStatus = withLocalPurchase { code ->
        updateStatus(code, request(code))
    }

    suspend fun startCheckout(expectedPriceKopecks: Int, source: PurchaseSource): RemoveAdsStatus {
        val deviceId = analytics.checkoutDeviceId(context)
        return withLocalPurchase { savedCode ->
            // A new purchase must not reuse a refunded or transferred entitlement.
            val saved = currentLocal()
            val code = when (saved?.state) {
                PurchaseState.Refunded, PurchaseState.Moved -> newCode()
                else -> savedCode
            }
            if (saved?.state != PurchaseState.Pending && !owned.value) {
                saveOwnership(code, PurchaseState.Pending)
            }
            updateStatus(code, request(code, expectedPriceKopecks, source, deviceId))
        }
    }

    suspend fun restore(input: String, replace: String? = null): RemoveAdsStatus? {
        val code = input.filterNot { it.isWhitespace() || it == '-' }.lowercase()
        if (!recoveryCodePattern.matches(code)) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val saved = currentLocal()
                if (saved?.state == PurchaseState.Owned) return@withLock null
                val purchase = request(code, restoring = true, replace = replace)
                if (purchase.state != PurchaseState.Owned) return@withLock null
                // A payment confirmation can still arrive for the checkout started on this device.
                val pending = saved?.takeIf { it.state == PurchaseState.Pending && it.code != code }
                    ?.let { PendingCheckout(it.code, it.order, it.checkoutStartedAtMillis) }
                saveOwnership(code, purchase.state, order = purchase.order, pendingCheckout = pending)
                purchase.withRecoveryCode()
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
        if (status.state == PurchaseState.Available) _offerPrice.value = status.priceKopecks
        val previous = currentLocal()
        val pending = previous?.pendingCheckout
        val revoked = status.state == PurchaseState.Refunded || status.state == PurchaseState.Moved
        if (revoked && pending != null) {
            // Resume the earlier checkout once the restored purchase stops granting access.
            saveOwnership(
                pending.code,
                PurchaseState.Pending,
                order = pending.order,
                checkoutStartedAtMillis = pending.checkoutStartedAtMillis,
            )
            return RemoveAdsStatus(
                PurchaseState.Pending,
                pending.order?.amountKopecks ?: DEFAULT_REMOVE_ADS_PRICE_KOPECKS,
                order = pending.order,
                checkoutStartedAtMillis = pending.checkoutStartedAtMillis,
            )
        }
        val state = if (previous?.state == PurchaseState.Owned && !revoked) {
            PurchaseState.Owned
        } else {
            status.state
        }
        val showRecoverySheet = state == PurchaseState.Owned &&
            (previous?.state == PurchaseState.Pending || previous?.showRecoverySheet == true)
        val order = status.order ?: previous?.order?.takeIf { previous.code == code && state != PurchaseState.Available }
        val checkoutUrl = status.checkoutUrl.takeIf { state == PurchaseState.Pending }
        val checkoutStartedAtMillis = when {
            state != PurchaseState.Pending -> null
            checkoutUrl != null -> System.currentTimeMillis()
            else -> previous?.takeIf { it.code == code }?.checkoutStartedAtMillis
        }
        saveOwnership(code, state, showRecoverySheet, order, pending, checkoutStartedAtMillis)
        return status.copy(
            state = state,
            checkoutUrl = checkoutUrl,
            order = order,
            checkoutStartedAtMillis = checkoutStartedAtMillis,
        ).withRecoveryCode()
    }

    private fun RemoveAdsStatus.withRecoveryCode(): RemoveAdsStatus {
        if (state != PurchaseState.Owned) return this
        val saved = currentLocal() ?: return this
        return copy(
            recoveryCode = formatCode(saved.code),
            showRecoverySheet = saved.showRecoverySheet,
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
        checkoutStartedAtMillis: Long? = null,
    ) {
        val origin = endpoint ?: throw IOException("Purchase unavailable")
        val next = LocalPurchase(origin, code, state, showRecoverySheet, order, pendingCheckout, checkoutStartedAtMillis)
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
                .put("purchaseSource", next.order?.source?.toJson())
                .put("checkoutStartedAtMillis", next.checkoutStartedAtMillis)
                .put("pendingCheckout", next.pendingCheckout?.let {
                    JSONObject().put("code", it.code)
                        .put("orderNumber", it.order?.number)
                        .put("orderAmountKopecks", it.order?.amountKopecks)
                        .put("purchaseSource", it.order?.source?.toJson())
                        .put("checkoutStartedAtMillis", it.checkoutStartedAtMillis)
                })
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (error: IOException) {
            file.failWrite(output)
            throw error
        }
        local = next
        _owned.value = next.state == PurchaseState.Owned
        _checkoutStartedAt.value = next.checkoutStartedAtMillis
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
            checkoutStartedAtMillis = readCheckoutStartedAt(data).takeIf { state == PurchaseState.Pending },
            pendingCheckout = data.optJSONObject("pendingCheckout")?.let { pending ->
                val code = pending.optString("code")
                code.takeIf(recoveryCodePattern::matches)?.let {
                    PendingCheckout(it, readOrder(pending), readCheckoutStartedAt(pending))
                }
            },
        ).takeIf { recoveryCodePattern.matches(it.code) }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    } catch (_: NoSuchElementException) {
        null
    }

    private fun request(
        code: String,
        expectedPriceKopecks: Int? = null,
        source: PurchaseSource? = null,
        deviceId: String? = null,
        restoring: Boolean = false,
        replace: String? = null,
    ): RemoveAdsStatus {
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
            // Anonymous price checks stay on GET and never register a device.
            if (expectedPriceKopecks != null || restoring || currentLocal()?.state != PurchaseState.Available) {
                val body = JSONObject().put("device", purchaseDevice(context))
                if (expectedPriceKopecks != null) {
                    body.put("priceKopecks", expectedPriceKopecks)
                        .put("analytics", source?.toJson()?.put("appMetricaDeviceId", deviceId))
                } else {
                    val action = when {
                        replace != null -> "transfer"
                        restoring -> "restore"
                        else -> "status"
                    }
                    body.put("action", action).put("replace", replace)
                }
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { stream ->
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            if (connection.responseCode != 200) throw CheckoutRequestException(CheckoutError.Service)
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val body = JSONObject(reader.readText())
                val price = body.getInt("priceKopecks")
                val state = PurchaseState.entries.singleOrNull { it.apiName == body.getString("state") }
                val mode = if (BuildConfig.DEBUG) "test" else "live"
                if (price <= 0 || body.getString("mode") != mode) {
                    throw CheckoutRequestException(CheckoutError.InvalidResponse)
                }
                if (restoring && body.getString("state") == "device_limit") {
                    throw TransferRequired(readTransferOptions(body))
                }
                if (state == null) {
                    throw CheckoutRequestException(CheckoutError.InvalidResponse)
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
            throw CheckoutRequestException(CheckoutError.InvalidResponse, error)
        } finally {
            connection.disconnect()
        }
    }

    private fun readCheckoutStartedAt(data: JSONObject): Long? =
        data.optLong("checkoutStartedAtMillis").takeIf { it > 0 }

    private fun readOrder(data: JSONObject): RemoveAdsOrder? {
        val number = data.optString("orderNumber").takeIf(orderNumberPattern::matches) ?: return null
        val source = data.optJSONObject("purchaseSource")?.let { json ->
            val screen = CheckoutScreen.entries.firstOrNull { it.value == json.optString("screen") }
            val placement = PaywallPlacement.entries.firstOrNull { it.value == json.optString("placement") }
            screen?.let { PurchaseSource(it, placement) }
        }
        return RemoveAdsOrder(number, data.optInt("orderAmountKopecks").takeIf { it > 0 }, source)
    }

    private fun checkedCheckoutUrl(url: String): String {
        val uri = try {
            URI.create(url)
        } catch (error: IllegalArgumentException) {
            throw CheckoutRequestException(CheckoutError.InvalidResponse, error)
        }
        if (uri.scheme != "https" || uri.rawAuthority != "auth.robokassa.ru" ||
            uri.rawPath != "/Merchant/Index.aspx" || uri.rawFragment != null
        ) {
            throw CheckoutRequestException(CheckoutError.InvalidResponse)
        }
        val expectedFlags = if (BuildConfig.DEBUG) listOf("1") else emptyList()
        if (url.toUri().getQueryParameters("IsTest") != expectedFlags) throw CheckoutRequestException(CheckoutError.InvalidResponse)
        return url
    }

    private fun PurchaseSource.toJson() = JSONObject(parameters())

    private data class LocalPurchase(
        val origin: String,
        val code: String,
        val state: PurchaseState,
        val showRecoverySheet: Boolean,
        val order: RemoveAdsOrder?,
        val pendingCheckout: PendingCheckout?,
        val checkoutStartedAtMillis: Long?,
    )

    private data class PendingCheckout(
        val code: String,
        val order: RemoveAdsOrder?,
        val checkoutStartedAtMillis: Long?,
    )
}
