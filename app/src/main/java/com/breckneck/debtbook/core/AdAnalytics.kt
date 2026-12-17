package com.breckneck.debtbook.core

import com.breckneck.debtbook.BuildConfig
import io.appmetrica.analytics.AppMetrica

internal enum class AdFormat(val value: String) { Banner("banner"), Interstitial("interstitial") }

internal enum class AdScreen(val value: String) {
    Overview("overview"), Debts("debts"), Person("debt_person"), Finances("finances"), History("finance_history"),
    Goals("goals"), Goal("goal_details"), Settings("settings"), Appearance("appearance"), Other("other"),
}

internal enum class SkipReason(val value: String) {
    Cooldown("cooldown"), Limit("limit"), Showing("showing"), Empty("no_ad"), Loading("loading"),
    Screen("ineligible_screen"), Changed("target_changed"), Busy("ui_busy"),
}

internal class AdAnalytics(
    private val report: (String, Map<String, String>) -> Unit = { name, params ->
        if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) {
            AppMetrica.reportEvent(name, params)
            if (BuildConfig.DEBUG) android.util.Log.d("AdAnalytics", "$name $params")
        }
    },
) {
    private fun event(
        name: String,
        format: AdFormat = AdFormat.Interstitial,
        source: String? = "yandex",
        screen: AdScreen? = null,
        index: Int? = null,
        extra: Map<String, String> = emptyMap(),
    ) {
        val params = buildMap {
            put("distribution", BuildConfig.DISTRIBUTION)
            put("ad_format", format.value)
            source?.let { put("source", it) }
            screen?.let { put("screen", it.value) }
            index?.let { put("show_index", it.toString()) }
            putAll(extra)
        }
        try {
            report(name, params)
        } catch (_: RuntimeException) {
            // Analytics must never affect ad delivery or saved progress.
        }
    }

    fun threshold() = event("ad_threshold_reached", source = null)

    fun skipped(reason: SkipReason, screen: AdScreen, format: AdFormat = AdFormat.Interstitial) =
        event("ad_show_skipped", format, source = null, screen = screen, extra = mapOf("reason" to reason.value))

    fun impression(format: AdFormat, screen: AdScreen, index: Int? = null) =
        event("ad_impression", format, screen = screen, index = index)

    fun dismissed(screen: AdScreen, index: Int) = event("ad_dismissed", screen = screen, index = index)

    fun showFailed(screen: AdScreen, exception: Boolean) = event(
        "ad_show_failed", screen = screen,
        extra = mapOf("error_code" to if (exception) "exception" else "sdk"),
    )

    fun ownBanner(screen: AdScreen) = event("ad_replaced_by_banner", AdFormat.Banner, "own", screen)
    fun automatic(screen: AdScreen, index: Int) =
        event("ad_replaced_by_paywall", source = "own", screen = screen, index = index)

    private fun loadParams(attempt: Int?) = buildMap {
        put("load_type", when (attempt) {
            null -> "refresh"
            0 -> "initial"
            else -> "retry"
        })
        attempt?.let { put("attempt", it.toString()) }
    }

    fun requested(format: AdFormat, attempt: Int) =
        event("ad_load_requested", format, extra = loadParams(attempt))

    fun loaded(format: AdFormat, attempt: Int?) =
        event("ad_load_success", format, extra = loadParams(attempt))

    fun failed(format: AdFormat, attempt: Int?, code: Int?, retry: Boolean) =
        event("ad_load_failed", format, extra = loadParams(attempt) + mapOf(
            "error_code" to (code?.toString() ?: "exception"),
            "will_retry" to retry.toString(),
        ))
}
