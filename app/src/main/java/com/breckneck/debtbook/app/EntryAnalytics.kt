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

internal enum class EntryScreen(val eventValue: String) {
    FINANCES("finances"),
    FINANCE_SEARCH("finance_search"),
    FINANCE_FORM("finance_form"),
    SETTINGS("settings"),
    DEV_MENU("dev_menu"),
    QUICK_ENTRY("finance_quick_entry"),
}

internal enum class EntryAction(val eventValue: String, val screen: EntryScreen = EntryScreen.QUICK_ENTRY) {
    OPEN_SEARCH("open_search", EntryScreen.FINANCES),
    CLOSE_SEARCH("close", EntryScreen.FINANCE_SEARCH),
    CLEAR_SEARCH("clear_search", EntryScreen.FINANCE_SEARCH),
    SELECT_SEARCH_WORD("select_search_word", EntryScreen.FINANCE_SEARCH),
    OPEN_RECENT_ENTRY("open_recent_entry", EntryScreen.FINANCE_SEARCH),
    OPEN_SEARCH_RESULT("open_search_result", EntryScreen.FINANCE_SEARCH),
    OPEN_MENU("open_quick_menu", EntryScreen.FINANCES),
    CLOSE_MENU("close_quick_menu", EntryScreen.FINANCES),
    SELECT_CATEGORY("select_quick_category", EntryScreen.FINANCES),
    SELECT_AMOUNT("select_suggested_amount"),
    SHOW_DETAILS("show_details"),
    HIDE_DETAILS("hide_details"),
    PICK_DATE("pick_date"),
    PREVIOUS_DAY("previous_day"),
    NEXT_DAY("next_day"),
    CLOSE("close"),
    SAVE("save"),
    SAVE_ANOTHER("save_and_add_another", EntryScreen.FINANCE_FORM),
    OPEN_AD_REMOVAL("open_ad_removal", EntryScreen.SETTINGS),
    TOGGLE_MAX_AD_STAGE("toggle_max_ad_stage", EntryScreen.DEV_MENU),
    ;

    val parameters get() = mapOf("screen" to screen.eventValue, "action" to eventValue)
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

    fun saveAnotherShown() = actionShown(EntryAction.SAVE_ANOTHER)

    fun saveAnotherPressed() = actionPressed(EntryAction.SAVE_ANOTHER)

    fun screenShown(screen: EntryScreen) = report("screen_shown", mapOf("screen" to screen.eventValue))

    fun actionShown(action: EntryAction) = report("action_shown", action.parameters)

    fun actionPressed(action: EntryAction) = report("action_pressed", action.parameters)

    fun entrySaved(type: EntryType, source: EntrySource, action: EntryAction? = null) = report(
        "entry_saved",
        buildMap {
            put("type", type.eventValue)
            put("source", source.eventValue)
            if (action != null) putAll(action.parameters)
        },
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
