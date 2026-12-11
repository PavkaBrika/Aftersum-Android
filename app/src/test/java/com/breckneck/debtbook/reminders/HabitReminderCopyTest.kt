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
        assertEquals(HabitReminderCopy.SCHEDULED_EXPENSE, HabitReminderCopy.forScenario(ReminderKind.EXPENSE, false))
        assertEquals(HabitReminderCopy.SCHEDULED_INCOME, HabitReminderCopy.forScenario(ReminderKind.INCOME, false))
        assertEquals(HabitReminderCopy.SCHEDULED_GOAL, HabitReminderCopy.forScenario(ReminderKind.GOAL, false))
        assertNull(HabitReminderCopy.forScenario(ReminderKind.DEBT_REVIEW, false))
        assertEquals(HabitReminderCopy.PAUSE_EXPENSE, HabitReminderCopy.forScenario(ReminderKind.EXPENSE, true))
        assertEquals(HabitReminderCopy.PAUSE_INCOME, HabitReminderCopy.forScenario(ReminderKind.INCOME, true))
        assertEquals(HabitReminderCopy.PAUSE_GOAL, HabitReminderCopy.forScenario(ReminderKind.GOAL, true))
        assertEquals(HabitReminderCopy.PAUSE_DEBT, HabitReminderCopy.forScenario(ReminderKind.DEBT_REVIEW, true))
    }

    @Test fun eachRotatingScenarioCanStartWithEitherPairAndNeverRepeatsIt() {
        val groups = HabitReminderCopy.entries.filter { it.hasAlternate }
        assertEquals(5, groups.size)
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

    @Test fun scheduledFinanceKeepsTheOriginalFixedCopy() {
        val expense = HabitReminderCopy.SCHEDULED_EXPENSE
        val income = HabitReminderCopy.SCHEDULED_INCOME
        assertNull(expense.nextAlternate(null))
        assertNull(income.nextAlternate(null))
        assertEquals(ReminderCopy(R.string.reminder_expense_notification_title, R.string.reminder_expense_notification), expense.text(null))
        assertEquals(ReminderCopy(R.string.reminder_income_notification_title, R.string.reminder_income_notification), income.text(null))
    }
}
