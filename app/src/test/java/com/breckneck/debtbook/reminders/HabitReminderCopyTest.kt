package com.breckneck.debtbook.reminders

import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.reminders.ReminderKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class HabitReminderCopyTest {
    @Test fun scheduledAndPauseCopyStayInTheirScenarios() {
        assertEquals(HabitReminderCopy.FINANCE, HabitReminderCopy.forScenario(ReminderKind.EXPENSE, false))
        assertEquals(HabitReminderCopy.FINANCE, HabitReminderCopy.forScenario(ReminderKind.INCOME, false))
        assertEquals(HabitReminderCopy.SCHEDULED_GOAL, HabitReminderCopy.forScenario(ReminderKind.GOAL, false))
        assertNull(HabitReminderCopy.forScenario(ReminderKind.DEBT_REVIEW, false))
        assertEquals(HabitReminderCopy.PAUSE_EXPENSE, HabitReminderCopy.forScenario(ReminderKind.EXPENSE, true))
        assertEquals(HabitReminderCopy.PAUSE_INCOME, HabitReminderCopy.forScenario(ReminderKind.INCOME, true))
        assertEquals(HabitReminderCopy.PAUSE_GOAL, HabitReminderCopy.forScenario(ReminderKind.GOAL, true))
        assertEquals(HabitReminderCopy.PAUSE_DEBT, HabitReminderCopy.forScenario(ReminderKind.DEBT_REVIEW, true))
    }

    @Test fun eachRotatingScenarioCanStartWithEitherPairAndNeverRepeatsIt() {
        val groups = HabitReminderCopy.entries.filter { it.hasAlternate }
        assertEquals(7, groups.size)
        for (group in groups) {
            val random = Random(2026)
            assertEquals(setOf(false, true), List(20) { group.nextAlternate(null, random) }.toSet())
            for (first in listOf(true, false)) {
                val second = group.nextAlternate(first, random)
                assertEquals(!first, second)
                assertNotEquals(group.text(first).title, group.text(second).title)
                assertNotEquals(group.text(first).body, group.text(second).body)
                assertEquals(first, group.nextAlternate(second, random))
            }
        }
    }
}
