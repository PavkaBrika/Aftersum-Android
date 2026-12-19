package com.breckneck.debtbook.app

import org.junit.Assert.assertEquals
import org.junit.Test

class EntryAnalyticsTest {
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
