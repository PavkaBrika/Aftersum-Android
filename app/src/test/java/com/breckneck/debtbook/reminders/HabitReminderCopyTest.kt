package com.breckneck.debtbook.reminders

import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.reminders.HabitOccurrence
import com.breckneck.deptbook.domain.reminders.ReminderFacts
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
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

    @Test fun financeCopyDependsOnEntriesButDoesNotReplaceAPause() {
        val finance = HabitOccurrence(ReminderTarget(ReminderKind.FINANCE), day = 100, at = 0)
        val recorded = ReminderFacts(financeRecordedToday = setOf(ReminderKind.INCOME))
        assertEquals(HabitReminderCopy.FINANCE, HabitReminders.scenario(listOf(finance), ReminderFacts()))
        assertEquals(HabitReminderCopy.CHECK, HabitReminders.scenario(listOf(finance), recorded))
        val pause = finance.copy(target = ReminderTarget(ReminderKind.EXPENSE), afterPause = true)
        assertEquals(HabitReminderCopy.PAUSE_EXPENSE, HabitReminders.scenario(listOf(pause), recorded))
    }

    @Test fun oneGoalUsesTheScheduledDeadlineDayEvenAlongsideATopUp() {
        val topUp = HabitOccurrence(ReminderTarget(ReminderKind.GOAL, 1), day = 100, at = 0)
        val week = topUp.copy(deadline = 107)
        val due = week.copy(day = 107)
        val facts = ReminderFacts()
        assertEquals(HabitReminderCopy.SCHEDULED_GOAL, HabitReminders.scenario(listOf(topUp), facts))
        assertEquals(HabitReminderCopy.WEEK_BEFORE_DEADLINE, HabitReminders.scenario(listOf(week), facts))
        assertEquals(HabitReminderCopy.WEEK_BEFORE_DEADLINE, HabitReminders.scenario(listOf(topUp, week), facts))
        assertEquals(HabitReminderCopy.DEADLINE, HabitReminders.scenario(listOf(due), facts))
        assertEquals(HabitReminderCopy.DEADLINE, HabitReminders.scenario(listOf(due, topUp.copy(day = 107)), facts))
    }

    @Test fun differentGoalsOverrideBothDeadlineMessages() {
        val first = HabitOccurrence(ReminderTarget(ReminderKind.GOAL, 1), day = 100, at = 0, deadline = 107)
        val second = first.copy(target = ReminderTarget(ReminderKind.GOAL, 2), deadline = 100)
        assertEquals(HabitReminderCopy.GROUP, HabitReminders.scenario(listOf(first, second), ReminderFacts()))
        assertEquals(HabitReminderCopy.GROUP, HabitReminders.scenario(listOf(second, first), ReminderFacts()))
    }

    @Test fun fixedNotificationsUseTheirOwnTitleAndBody() {
        val fixed = mapOf(
            HabitReminderCopy.WEEK_BEFORE_DEADLINE to ReminderCopy(R.string.goal_week_title, R.string.goal_week_message),
            HabitReminderCopy.DEADLINE to ReminderCopy(R.string.goal_due_title, R.string.goal_due_message),
            HabitReminderCopy.GROUP to ReminderCopy(R.string.goal_group_title, R.string.goal_group_detail),
        )
        for ((scenario, pair) in fixed) {
            assertNull(scenario.nextAlternate(null))
            assertEquals(pair, scenario.text(false))
            assertEquals(pair, scenario.text(true))
        }
        assertEquals(ReminderCopy(R.string.due_today_notification_title, R.string.due_notification_text), debtDueCopy)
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
