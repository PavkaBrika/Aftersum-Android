package com.breckneck.debtbook.app

import org.junit.Assert.assertEquals
import org.junit.Test

class EntryAnalyticsTest {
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
