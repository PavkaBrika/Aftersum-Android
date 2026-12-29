package com.breckneck.debtbook.app

import com.breckneck.debtbook.finance.main.FinanceDialState
import com.breckneck.debtbook.finance.main.chartCategoryAction
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryAnalyticsTest {
    @Test fun chartImpressionsDistinguishTheControlWithoutIdentifyingTheDataPoint() {
        val screen = EntryScreen.FINANCE_ANALYTICS
        val actions = EntryAction.entries.filter { it.screen == screen }
        assertEquals(actions.size, actions.distinctBy { it.impressionKey }.size)
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, params -> events += name to params }
        for (marker in listOf(false, true)) {
            for (selected in listOf(false, true)) {
                val action = chartCategoryAction(marker, selected)
                analytics.actionShown(action)
                analytics.actionPressed(action)
                val expected = mapOf(
                    "screen" to "finance_analytics",
                    "action" to if (selected) "clear_category" else "select_category",
                    "placement" to if (marker) "marker" else "ring",
                )
                assertEquals(listOf("action_shown" to expected, "action_pressed" to expected), events)
                events.clear()
            }
        }
    }

    @Test fun pinningCountsAnAcceptedTapOnlyOnceAndWaitsForSystemConfirmation() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, params -> events += name to params }
        val dial = FinanceDialState(analytics)
        var requests = 0
        dial.open()
        analytics.actionShown(EntryAction.PIN_EXPENSE)
        repeat(2) { dial.pinExpense { requests++ } }
        assertEquals(1, requests)
        val feed = mapOf("screen" to "finances")
        val action = feed + ("action" to "pin_expense")
        assertEquals(listOf(
            "action_pressed" to feed + ("action" to "open_quick_menu"),
            "action_shown" to action, "action_pressed" to action,
        ), events)
        events.clear()
        analytics.expenseShortcutPinned(EntryAction.PIN_EXPENSE)
        analytics.expenseShortcutOpened(continued = false)
        analytics.expenseShortcutOpened(continued = true)
        assertEquals(listOf(
            "expense_shortcut_pinned" to action,
            "expense_shortcut_opened" to feed + ("mode" to "new"),
            "expense_shortcut_opened" to feed + ("mode" to "continue"),
        ), events)
    }

    @Test fun pinningFromTheFinanceMenuReportsItsOwnEntryPoint() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, params -> events += name to params }
        val action = EntryAction.PIN_EXPENSE_MENU
        analytics.actionShown(action)
        analytics.actionPressed(action)
        analytics.expenseShortcutPinned(action)
        val params = mapOf("screen" to "finances", "action" to "pin_expense_menu")
        assertEquals(listOf(
            "action_shown" to params, "action_pressed" to params, "expense_shortcut_pinned" to params,
        ), events)
    }

    @Test fun inlinePreviewActionsIdentifyTheSelectedDevMenuOption() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, params -> events += name to params }
        val options = listOf(EntryAction.INLINE_EXPERIMENT, EntryAction.INLINE_BANNER, EntryAction.INLINE_NATIVE)
        options.forEach {
            analytics.actionShown(it)
            analytics.actionPressed(it)
        }
        val expected = listOf("experiment", "banner", "native").flatMap {
            val params = mapOf("screen" to "dev_menu", "action" to "select_inline_$it")
            listOf("action_shown" to params, "action_pressed" to params)
        }
        assertEquals(expected, events)
    }

    @Test fun adActionsIdentifyTheirOwnScreensWithoutPurchaseData() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, params -> events += name to params }
        analytics.actionShown(EntryAction.OPEN_AD_REMOVAL)
        analytics.actionPressed(EntryAction.OPEN_AD_REMOVAL)
        analytics.actionShown(EntryAction.TOGGLE_MAX_AD_STAGE)
        analytics.actionPressed(EntryAction.TOGGLE_MAX_AD_STAGE)
        val settings = mapOf("screen" to "settings", "action" to "open_ad_removal")
        val dev = mapOf("screen" to "dev_menu", "action" to "toggle_max_ad_stage")
        assertEquals(listOf(
            "action_shown" to settings, "action_pressed" to settings,
            "action_shown" to dev, "action_pressed" to dev,
        ), events)
    }

    @Test fun `disabled tracking skips all reports and SDK errors do not interrupt entry`() {
        val attempts = mutableListOf<String>()
        fun reportAll(enabled: Boolean) {
            val analytics = EntryAnalytics(enabled) { name, _ ->
                attempts.add(name)
                error("SDK unavailable")
            }
            analytics.screenShown(EntryScreen.QUICK_ENTRY)
            analytics.actionShown(EntryAction.SAVE)
            analytics.actionPressed(EntryAction.SAVE)
            analytics.entrySaved(EntryType.INCOME, EntrySource.MAIN, EntryAction.SAVE)
        }
        reportAll(false)
        assertEquals(emptyList<String>(), attempts)
        reportAll(true)
        assertEquals(listOf("screen_shown", "action_shown", "action_pressed", "entry_saved"), attempts)
    }
}
