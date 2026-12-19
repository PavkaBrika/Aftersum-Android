package com.breckneck.debtbook.core.subscription

import android.content.Context
import android.os.Build
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.settings.ads.DeviceProduct
import com.breckneck.debtbook.settings.ads.purchaseDevice
import com.breckneck.debtbook.settings.ads.PurchaseAnalytics
import com.breckneck.debtbook.settings.ads.legacyPaymentSocketFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

@Singleton
internal class PlusApi @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val analytics: PurchaseAnalytics,
) : PlusBilling {
    override val origin get() = if (BuildConfig.PLUS_ENABLED) BuildConfig.PAYMENTS_URL else ""

    private val legacyTls by lazy {
        context.resources.openRawResource(R.raw.isrg_root_x1).use(::legacyPaymentSocketFactory)
    }

    private fun device() = purchaseDevice(context, DeviceProduct.PLUS)

    override fun catalog() = request(randomKey(), "").status

    override fun status(code: String, restore: Boolean, replace: String?): PlusStatus {
        val action = when {
            replace != null -> "transfer"
            restore -> "restore"
            else -> "status"
        }
        val payload = JSONObject().put("action", action).put("replace", replace)
            .put("device", if (action == "status") optionalDevice() else device())
        return request(code, "", payload).status
    }

    // Owners can check and cancel renewal even when their Android ID is unavailable.
    private fun optionalDevice() = try {
        device()
    } catch (_: IOException) {
        null
    }

    override fun cancel(code: String): PlusStatus =
        request(code, "/cancel", JSONObject().put("device", optionalDevice())).status

    override suspend fun checkout(code: String, offer: PlusOffer, key: String, source: String): PlusResponse {
        val contextParams = JSONObject().put("screen", "plus").put("placement", source)
            .put("appMetricaDeviceId", analytics.checkoutDeviceId(context))
        val data = JSONObject().put("plan", offer.plan.id).put("priceKopecks", offer.price)
            .put("terms", PLUS_TERMS).put("requestId", key).put("recurring", offer.recurring)
            .put("analytics", contextParams).put("device", device())
        if (offer.recurring) data.put("consent", PLUS_TERMS)
        return request(code, "/checkout", data, offer)
    }

    private fun request(code: String, path: String, data: JSONObject? = null, offer: PlusOffer? = null): PlusResponse {
        check(origin.isNotEmpty())
        val connection = URI.create(origin + "/v1/plus" + path).toURL().openConnection() as HttpURLConnection
        try {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.N_MR1 && connection is HttpsURLConnection) {
                connection.sslSocketFactory = legacyTls
            }
            connection.connectTimeout = 12_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $code")
            connection.setRequestProperty("Accept", "application/json")
            if (data != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(data.toString().toByteArray()) }
            }
            if (connection.responseCode != 200) throw IOException("Plus service unavailable")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                readPlusResponse(JSONObject(it.readText()), BuildConfig.DEBUG, offer)
            }
        } finally {
            connection.disconnect()
        }
    }
}
