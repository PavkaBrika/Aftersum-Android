package com.breckneck.debtbook.reminders

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderWeekTest {
    @Test fun regionalOrderKeepsIsoSelection() {
        val cases = mapOf(
            "ru-RU" to listOf(1, 2, 3, 4, 5, 6, 7),
            "en-US" to listOf(7, 1, 2, 3, 4, 5, 6),
            "ar-EG" to listOf(6, 7, 1, 2, 3, 4, 5),
            "en-US-u-fw-sat" to listOf(6, 7, 1, 2, 3, 4, 5),
        )
        for ((tag, order) in cases) {
            val week = reminderWeek(Locale.forLanguageTag(tag))
            assertEquals(tag, order, week.map { it.isoDay })
            assertEquals(tag, listOf(1, 3, 5), week.filter { it.selected(21) }.map { it.isoDay })
            assertEquals(tag, 6, week.single { it.selected(32) }.isoDay)
        }
    }
}
