package com.breckneck.debtbook.app

import android.util.Log
import com.breckneck.debtbook.BuildConfig
import io.appmetrica.analytics.AppMetrica
import javax.inject.Inject
import javax.inject.Singleton

internal enum class EntryType(val eventValue: String) {
    EXPENSE("expense"),
    INCOME("income"),
    DEBT("debt"),
    GOAL("goal"),
}

internal enum class EntrySource(val eventValue: String) {
    ONBOARDING("onboarding"),
    MAIN("main"),
}

@Singleton
internal class EntryAnalytics(
    private val enabled: Boolean,
    private val reportEvent: (String, Map<String, String>) -> Unit,
) {
    @Inject
    constructor() : this(
        enabled = BuildConfig.APPMETRICA_API_KEY.isNotEmpty(),
        reportEvent = AppMetrica::reportEvent,
    )

    fun onboardingShown() = report("onboarding_shown")

    fun onboardingActionSelected(type: EntryType) = reportAction(type.eventValue)

    fun onboardingSkipped() = reportAction("skip")

    fun entrySaved(type: EntryType, source: EntrySource) = report(
        "entry_saved",
        mapOf("type" to type.eventValue, "source" to source.eventValue),
    )

    private fun reportAction(action: String) =
        report("onboarding_action_selected", mapOf("action" to action))

    private fun report(name: String, parameters: Map<String, String> = emptyMap()) {
        if (!enabled) return
        try {
            reportEvent(name, parameters)
        } catch (_: Exception) {
            Log.w("EntryAnalytics", "Unable to report $name")
        }
    }
}
