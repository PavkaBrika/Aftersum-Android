package com.breckneck.debtbook.settings.ads

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.BuildConfig
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.StartupParamsCallback
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

@Keep
internal enum class PaywallPlacement(val value: String) {
    Banner("banner"), Settings("settings"), Automatic("automatic"),
}

@Keep
internal enum class PurchaseScreenReason(val value: String) {
    Settings("settings"), BrowserReturn("browser_return"), Restore("restore"),
    Banner("banner"), StatusCheck("status_check"), BrowserError("browser_error"),
}

internal enum class CheckoutScreen(val value: String) {
    Paywall("paywall"), PurchaseScreen("purchase_screen"),
}

internal enum class TransferAction(val value: String) {
    Select("select_device"), Confirm("transfer_access"), Close("close"),
}

internal enum class CheckoutStage(val value: String) {
    OrderCreation("order_creation"), Browser("browser"),
}

internal enum class CheckoutError(val value: String) {
    Network("network"), Timeout("timeout"), Service("service"), InvalidResponse("invalid_response"),
    PriceChanged("price_changed"), NotAvailable("not_available"), NoBrowser("no_browser"), Blocked("blocked"),
}

internal data class PurchaseSource(val screen: CheckoutScreen, val placement: PaywallPlacement?) {
    fun parameters(): Map<String, String> = buildMap {
        put("screen", screen.value)
        placement?.let { put("placement", it.value) }
    }
}

internal data class CheckoutAttempt(val source: PurchaseSource, val continuing: Boolean) {
    fun parameters() = source.parameters() + ("action" to if (continuing) "continue" else "new")
}

internal data class CheckoutLink(val url: String, val orderNumber: String?, val attempt: CheckoutAttempt)

@Singleton
internal class PurchaseAnalytics internal constructor(
    private val reportEvent: (String, Map<String, String>) -> Unit,
    private val flush: () -> Unit = {},
) {
    @Inject constructor() : this(
        reportEvent = { name, parameters ->
            if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) AppMetrica.reportEvent(name, parameters)
        },
        flush = {
            if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) AppMetrica.sendEventsBuffer()
        },
    )

    private val deviceId = CompletableDeferred<String?>()

    // Called after SDK activation, so checkout normally has the value without waiting.
    fun requestDeviceId(context: Context) {
        try {
            AppMetrica.requestStartupParams(context, object : StartupParamsCallback {
                override fun onReceive(result: StartupParamsCallback.Result?) {
                    result?.deviceIdHash?.takeIf { it.toULongOrNull()?.let { hash -> hash > 0uL } == true }
                        ?.let(deviceId::complete)
                }

                override fun onRequestError(
                    reason: StartupParamsCallback.Reason,
                    result: StartupParamsCallback.Result?,
                ) = onReceive(result)
            }, listOf(StartupParamsCallback.APPMETRICA_DEVICE_ID_HASH))
        } catch (_: Exception) {
            Log.w("PurchaseAnalytics", "Unable to request AppMetrica device hash")
        }
    }

    suspend fun checkoutDeviceId(context: Context): String? {
        if (BuildConfig.APPMETRICA_API_KEY.isEmpty()) return null
        if (!deviceId.isCompleted) requestDeviceId(context)
        // Missing analytics must not prevent the payment or change its status.
        return withTimeoutOrNull(1_000) { deviceId.await() }
    }

    fun paywallShown(saved: SavedStateHandle, placement: PaywallPlacement) {
        once(saved, "paywall_shown", mapOf("placement" to placement.value))
    }

    fun paywallDismissed(saved: SavedStateHandle, placement: PaywallPlacement) {
        once(saved, "paywall_dismissed", mapOf("placement" to placement.value))
    }

    fun purchaseScreenShown(
        saved: SavedStateHandle,
        reason: PurchaseScreenReason,
        placement: PaywallPlacement?,
        status: PurchaseState,
        canPay: Boolean,
    ) {
        val state = when (status) {
            PurchaseState.Pending, PurchaseState.Owned -> status.apiName
            PurchaseState.Available, PurchaseState.Refunded, PurchaseState.Moved -> if (canPay) "available" else "unavailable"
        }
        once(saved, "purchase_screen_shown", buildMap {
            put("reason", reason.value)
            put("state", state)
            placement?.let { put("placement", it.value) }
        })
    }

    fun offerLink(screen: CheckoutScreen, pressed: Boolean) = report(
        if (pressed) "action_pressed" else "action_shown",
        mapOf("screen" to screen.value, "action" to "open_offer"),
        sendNow = pressed,
    )

    fun paymentHelp(screen: CheckoutScreen, pressed: Boolean) = report(
        if (pressed) "action_pressed" else "action_shown",
        mapOf("screen" to screen.value, "action" to "open_payment_help"),
    )

    fun transferShown(product: DeviceProduct = DeviceProduct.ADS) =
        report("screen_shown", mapOf("screen" to product.transferScreen))

    fun transferAction(action: TransferAction, pressed: Boolean, product: DeviceProduct = DeviceProduct.ADS) = report(
        if (pressed) "action_pressed" else "action_shown",
        mapOf("screen" to product.transferScreen, "action" to action.value),
    )

    fun transferCompleted(product: DeviceProduct = DeviceProduct.ADS) = report(
        "purchase_transferred", mapOf("screen" to product.transferScreen, "action" to TransferAction.Confirm.value),
        sendNow = true,
    )

    fun purchaseClicked(attempt: CheckoutAttempt) = report("purchase_clicked", attempt.parameters(), sendNow = true)

    fun checkoutOpened(link: CheckoutLink) = report("checkout_opened", buildMap {
        putAll(link.attempt.parameters())
        link.orderNumber?.let { put("order_id", it) }
    }, sendNow = true)

    fun checkoutError(attempt: CheckoutAttempt, stage: CheckoutStage, error: CheckoutError) =
        report("checkout_error", attempt.parameters() + mapOf("stage" to stage.value, "category" to error.value))

    private fun once(saved: SavedStateHandle, event: String, parameters: Map<String, String>) {
        val key = "purchase_analytics_$event"
        if (saved.get<Boolean>(key) == true) return
        saved[key] = true
        report(event, parameters)
    }

    private fun report(name: String, parameters: Map<String, String>, sendNow: Boolean = false) {
        try {
            reportEvent(name, parameters)
            if (sendNow) flush()
        } catch (_: Exception) {
            Log.w("PurchaseAnalytics", "Unable to report $name")
        }
    }
}
