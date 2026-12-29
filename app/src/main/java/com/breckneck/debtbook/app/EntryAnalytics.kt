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
    COMPARISON("expense_comparison"),
    COMPARISON_PERIOD("comparison_period"),
    COMPARISON_DATE("comparison_date"),
    COMPARISON_CATEGORY("comparison_category"),
    FINANCES("finances"),
    FINANCE_ANALYTICS("finance_analytics"),
    FINANCE_SEARCH("finance_search"),
    LIMITS("monthly_limits"),
    LIMIT("limit_details"),
    LIMIT_EDITOR("limit_editor"),
    LIMIT_DELETE("limit_delete"),
    FINANCE_FORM("finance_form"),
    SETTINGS("settings"),
    LANGUAGE("language"),
    DEV_MENU("dev_menu"),
    QUICK_ENTRY("finance_quick_entry"),
}

internal enum class EntryAction(
    val eventValue: String,
    val screen: EntryScreen = EntryScreen.QUICK_ENTRY,
    private val placement: String? = null,
) {
    SHOW_WEEKLY_CHART("show_weekly_chart", EntryScreen.FINANCE_ANALYTICS),
    SHOW_RING_CHART("show_ring_chart", EntryScreen.FINANCE_ANALYTICS),
    EXPAND_CATEGORIES_RING("expand_categories", EntryScreen.FINANCE_ANALYTICS, "ring"),
    EXPAND_CATEGORIES_BUTTON("expand_categories", EntryScreen.FINANCE_ANALYTICS, "button"),
    COLLAPSE_CATEGORIES_HEADER("collapse_categories", EntryScreen.FINANCE_ANALYTICS, "header"),
    COLLAPSE_CATEGORIES_BUTTON("collapse_categories", EntryScreen.FINANCE_ANALYTICS, "button"),
    SELECT_RING_CATEGORY("select_category", EntryScreen.FINANCE_ANALYTICS, "ring"),
    SELECT_MARKER_CATEGORY("select_category", EntryScreen.FINANCE_ANALYTICS, "marker"),
    CLEAR_RING_CATEGORY("clear_category", EntryScreen.FINANCE_ANALYTICS, "ring"),
    CLEAR_MARKER_CATEGORY("clear_category", EntryScreen.FINANCE_ANALYTICS, "marker"),
    CHART_CATEGORY_HISTORY("view_category", EntryScreen.FINANCE_ANALYTICS, "group"),
    SELECT_CHART_WEEK("select_week", EntryScreen.FINANCE_ANALYTICS),
    CLEAR_CHART_WEEK_BAR("clear_week", EntryScreen.FINANCE_ANALYTICS, "bar"),
    CLEAR_CHART_WEEK_BUTTON("clear_week", EntryScreen.FINANCE_ANALYTICS, "button"),
    OPEN_SEARCH("open_search", EntryScreen.FINANCES),
    CLOSE_SEARCH("close", EntryScreen.FINANCE_SEARCH),
    CLEAR_SEARCH("clear_search", EntryScreen.FINANCE_SEARCH),
    SELECT_SEARCH_WORD("select_search_word", EntryScreen.FINANCE_SEARCH),
    OPEN_RECENT_ENTRY("open_recent_entry", EntryScreen.FINANCE_SEARCH),
    OPEN_SEARCH_RESULT("open_search_result", EntryScreen.FINANCE_SEARCH),
    COMPARISON_BACK("back", EntryScreen.COMPARISON),
    COMPARISON_RETRY("retry", EntryScreen.COMPARISON),
    COMPARE_WEEK("compare_week", EntryScreen.COMPARISON),
    COMPARE_MONTH("compare_month", EntryScreen.COMPARISON),
    COMPARE_YEAR("compare_year", EntryScreen.COMPARISON),
    COMPARISON_PREVIOUS("previous_period", EntryScreen.COMPARISON),
    COMPARISON_NEXT("next_period", EntryScreen.COMPARISON),
    COMPARISON_TODAY("current_period", EntryScreen.COMPARISON),
    COMPARISON_PERIOD("select_period", EntryScreen.COMPARISON),
    COMPARISON_DATES("edit_ranges", EntryScreen.COMPARISON),
    COMPARISON_CATEGORY("view_category", EntryScreen.COMPARISON),
    COMPARE_RANGES("compare_ranges", EntryScreen.COMPARISON_PERIOD),
    COMPARE_PAYDAY("compare_payday", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_FIRST_START("first_start", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_FIRST_END("first_end", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_SECOND_START("second_start", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_SECOND_END("second_end", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_PAYDAY("pick_payday", EntryScreen.COMPARISON_PERIOD),
    COMPARISON_LENGTH("select_length", EntryScreen.COMPARISON_PERIOD),
    APPLY_COMPARISON("apply_period", EntryScreen.COMPARISON_PERIOD),
    CLOSE_COMPARISON_PERIOD("close", EntryScreen.COMPARISON_PERIOD),
    APPLY_COMPARISON_DATE("apply_date", EntryScreen.COMPARISON_DATE),
    CANCEL_COMPARISON_DATE("cancel", EntryScreen.COMPARISON_DATE),
    CATEGORY_PERIOD("select_period", EntryScreen.COMPARISON_CATEGORY),
    COMPARISON_ENTRY("view_entry", EntryScreen.COMPARISON_CATEGORY),
    CLOSE_COMPARISON_CATEGORY("close", EntryScreen.COMPARISON_CATEGORY),
    OPEN_COMPARISON("compare_expenses", EntryScreen.FINANCES),
    OPEN_LIMITS("open_limits", EntryScreen.FINANCES),
    LIMIT_CURRENCY("select_currency", EntryScreen.LIMITS),
    VIEW_LIMIT("view_limit", EntryScreen.LIMITS),
    NEW_LIMIT("new_limit", EntryScreen.LIMITS),
    LIMITS_BACK("back", EntryScreen.LIMITS),
    LIMITS_RETRY("retry", EntryScreen.LIMITS),
    LIMIT_BACK("back", EntryScreen.LIMIT),
    LIMIT_RETRY("retry", EntryScreen.LIMIT),
    EDIT_LIMIT("edit_limit", EntryScreen.LIMIT),
    REMOVE_LIMIT("remove_limit", EntryScreen.LIMIT),
    LIMIT_EXPENSE("add_expense", EntryScreen.LIMIT),
    LIMIT_ENTRY("view_entry", EntryScreen.LIMIT),
    SAVE_LIMIT("save_limit", EntryScreen.LIMIT_EDITOR),
    CLOSE_LIMIT("close", EntryScreen.LIMIT_EDITOR),
    CONFIRM_LIMIT_DELETE("confirm_delete", EntryScreen.LIMIT_DELETE),
    CANCEL_LIMIT_DELETE("cancel", EntryScreen.LIMIT_DELETE),
    OPEN_MENU("open_quick_menu", EntryScreen.FINANCES),
    CLOSE_MENU("close_quick_menu", EntryScreen.FINANCES),
    SELECT_CATEGORY("select_quick_category", EntryScreen.FINANCES),
    PIN_EXPENSE("pin_expense", EntryScreen.FINANCES),
    PIN_EXPENSE_MENU("pin_expense_menu", EntryScreen.FINANCES),
    SELECT_AMOUNT("select_suggested_amount"),
    SHOW_DETAILS("show_details"),
    HIDE_DETAILS("hide_details"),
    PICK_DATE("pick_date"),
    PREVIOUS_DAY("previous_day"),
    NEXT_DAY("next_day"),
    CLOSE("close"),
    SAVE("save"),
    SAVE_ANOTHER("save_and_add_another", EntryScreen.FINANCE_FORM),
    OPEN_LANGUAGE("open_language", EntryScreen.SETTINGS),
    SELECT_LANGUAGE("select_language", EntryScreen.LANGUAGE),
    USE_SYSTEM_LANGUAGE("use_system_language", EntryScreen.LANGUAGE),
    OPEN_LANGUAGE_SEARCH("open_search", EntryScreen.LANGUAGE),
    CLEAR_LANGUAGE_SEARCH("clear_search", EntryScreen.LANGUAGE),
    CLOSE_LANGUAGE_SEARCH("close", EntryScreen.LANGUAGE),
    LANGUAGE_BACK("back", EntryScreen.LANGUAGE),
    OPEN_AD_REMOVAL("open_ad_removal", EntryScreen.SETTINGS),
    TOGGLE_MAX_AD_STAGE("toggle_max_ad_stage", EntryScreen.DEV_MENU),
    INLINE_EXPERIMENT("select_inline_experiment", EntryScreen.DEV_MENU),
    INLINE_BANNER("select_inline_banner", EntryScreen.DEV_MENU),
    INLINE_NATIVE("select_inline_native", EntryScreen.DEV_MENU),
    ;

    val impressionKey = placement?.let { "$eventValue/$it" } ?: eventValue

    val parameters get() = buildMap {
        put("screen", screen.eventValue)
        put("action", eventValue)
        placement?.let { put("placement", it) }
    }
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

    fun expenseShortcutPinned(source: EntryAction) = report("expense_shortcut_pinned", source.parameters)

    fun expenseShortcutOpened(continued: Boolean) = report(
        "expense_shortcut_opened",
        mapOf("screen" to EntryScreen.FINANCES.eventValue, "mode" to if (continued) "continue" else "new"),
    )

    fun limitSaved() = report("limit_saved", EntryAction.SAVE_LIMIT.parameters)

    fun entrySaved(
        type: EntryType,
        source: EntrySource,
        action: EntryAction? = null,
        fromShortcut: Boolean = false,
    ) = report(
        "entry_saved",
        buildMap {
            put("type", type.eventValue)
            put("source", source.eventValue)
            if (fromShortcut) put("origin", "expense_shortcut")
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
