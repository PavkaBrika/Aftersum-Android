package com.breckneck.deptbook.domain.reminders

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.TimeZone

class HabitReminderPolicyTest {
    private val cal = ReminderCalendar(TimeZone.getTimeZone("Europe/Berlin"))
    private val sunday = cal.day("2026-12-06")
    private val expense = ReminderTarget(ReminderKind.EXPENSE)
    private val income = ReminderTarget(ReminderKind.INCOME)
    private val debt = ReminderTarget(ReminderKind.DEBT_REVIEW)
    private val goal = ReminderTarget(ReminderKind.GOAL, 42)
    private val history = ReminderHistory(visitDays = listOf(sunday))
    private val facts = ReminderFacts(
        financeKinds = setOf(ReminderKind.EXPENSE), financeActionKind = ReminderKind.EXPENSE,
        financeActionAt = cal.at(sunday, 600), hasOpenDebt = true, hasUndatedDebt = true,
        openGoals = mapOf(42 to sunday),
    )

    private fun rule(target: ReminderTarget, cadence: ReminderCadence, day: Int = 1, minute: Int = 1200,
                     anchor: Long = 0, enabledAt: Long = cal.at(sunday, 600)) =
        HabitRule(target, cadence, day, minute, enabledAt, anchor)

    private fun policy(day: Long, minute: Int = 0, rules: List<HabitRule> = emptyList(),
                       history: ReminderHistory = this.history, facts: ReminderFacts = this.facts,
                       pause: Boolean = true) = HabitReminderPolicy(cal, cal.at(day, minute), rules,
        cal.at(sunday, 600).takeIf { pause }, facts, history)

    @Test fun `minimum is seven calendar days with little history or a short rhythm`() {
        assertEquals(7L, UnusualPause.threshold(listOf(sunday - 8, sunday - 5, sunday - 2, sunday)))
        assertEquals(7L, UnusualPause.threshold(listOf(sunday - 30, sunday)))
        assertTrue(policy(sunday + 6).candidates(sunday + 6).isEmpty())
        assertEquals(cal.at(sunday + 7, 720), policy(sunday + 6).next()?.at)
    }

    @Test fun `weekly visitors get all Sunday and payday visitors get their full interval`() {
        val weekly = history.copy(visitDays = (3 downTo 0).map { sunday - it * 7 })
        assertEquals(sunday + 8, policy(sunday + 7, history = weekly).next()?.day)
        val fortnightly = history.copy(visitDays = listOf(sunday - 44, sunday - 29, sunday - 14, sunday))
        assertEquals(sunday + 16, policy(sunday + 7, history = fortnightly).next()?.day)
        val monthly = history.copy(visitDays = listOf(sunday - 94, sunday - 63, sunday - 30, sunday))
        assertEquals(sunday + 32, policy(sunday + 7, history = monthly).next()?.day)
    }

    @Test fun `twenty operations or visits on a payday are still a single day`() {
        var visits = ReminderHistory()
        for (day in listOf(sunday - 42, sunday - 28, sunday - 14, sunday)) {
            repeat(20) { visits = visits.visit(day) }
        }
        assertEquals(4, visits.visitDays.size)
        assertEquals(15L, UnusualPause.threshold(visits.visitDays))
    }

    @Test fun `goal on day eight and debt due tomorrow both suppress a day seven pause`() {
        val mondayGoal = rule(goal, ReminderCadence.WEEKLY, day = 1)
        val planned = policy(sunday + 7, rules = listOf(mondayGoal))
        assertTrue(planned.candidates(sunday + 7).isEmpty())
        assertEquals(goal, planned.next()?.target)
        assertEquals(sunday + 8, planned.next()?.day)
        val due = policy(sunday + 7, facts = facts.copy(dueDays = setOf(sunday + 8)))
        assertTrue(due.candidates(sunday + 7).isEmpty())
        assertTrue(due.candidates(sunday + 8).isEmpty())
        val delivered = policy(sunday + 9, facts = facts.copy(deliveredDueDays = setOf(sunday + 8)))
        assertNull(delivered.next())
    }

    @Test fun `no repeat in one uninterrupted pause but a real visit starts another`() {
        val sent = history.copy(pauseSent = true, notificationDays = setOf(sunday + 7))
        assertNull(policy(sunday + 14, history = sent).next())
        assertNull(policy(sunday + 21, history = sent).next())
        val visited = sent.visit(sunday + 15)
        assertEquals(sunday + 22, policy(sunday + 16, history = visited).next()?.day)
    }

    @Test fun `current-day due dates and prior habit claims win over every new reminder`() {
        val day = sunday + 7
        val rules = listOf(rule(goal, ReminderCadence.WEEKLY, 7), rule(expense, ReminderCadence.DAILY, minute = 1350))
        assertEquals(listOf(goal, expense), policy(day, rules = rules).candidates(day).map { it.target })
        assertEquals(goal, policy(day, rules = rules).next()?.target) // Even though general would be at noon.
        assertTrue(policy(day, rules = rules, facts = facts.copy(dueDays = setOf(day))).candidates(day).isEmpty())
        assertTrue(policy(day, rules = rules, history = history.copy(notificationDays = setOf(day))).candidates(day).isEmpty())
        assertNull(policy(day + 1, history = history.copy(lastExplicitDay = day)).next())
    }

    @Test fun `finance check matches the selected direction and debt review counts a view`() {
        val day = sunday + 5
        val rules = listOf(rule(income, ReminderCadence.DAILY), rule(debt, ReminderCadence.FORTNIGHTLY, 5, anchor = day))
        val recorded = facts.copy(financeRecordedToday = setOf(ReminderKind.INCOME), debtViewedDay = day)
        assertTrue(policy(day, rules = rules, facts = recorded).candidates(day).isEmpty())
        val expensesOnly = recorded.copy(financeRecordedToday = setOf(ReminderKind.EXPENSE), debtViewedDay = null)
        assertEquals(listOf(income, debt), policy(day, rules = rules, facts = expensesOnly).candidates(day).map { it.target })
        assertEquals(day + 14, policy(day, rules = listOf(rules.last()), facts = recorded, pause = false).next()?.day)
        assertNull(policy(day, rules = listOf(rules.last()), facts = facts.copy(hasUndatedDebt = false), pause = false).next())
    }

    @Test fun `Saturday top-up skips Sunday only and reached or missing goals cannot ring`() {
        val day = sunday + 7
        val rules = listOf(rule(goal, ReminderCadence.WEEKLY, 7))
        val funded = facts.copy(openGoals = mapOf(goal.goalId to day - 1))
        assertTrue(policy(day, rules = rules, facts = funded, pause = false).candidates(day).isEmpty())
        assertEquals(day + 7, policy(day, rules = rules, facts = funded, pause = false).next()?.day)
        assertNull(policy(day, rules = rules, facts = facts.copy(openGoals = emptyMap()), pause = false).next())
    }

    @Test fun `monthly day clamps and an elapsed slot is not replayed`() {
        val feb = cal.day("2027-02-28")
        val monthly = rule(goal, ReminderCadence.MONTHLY, day = 31)
        assertEquals(feb, policy(feb - 1, rules = listOf(monthly), pause = false).next()?.day)
        assertEquals(cal.day("2027-03-31"), policy(feb, 1320, listOf(monthly), pause = false).next()?.day)
        assertTrue(policy(feb + 1, rules = listOf(monthly), pause = false).candidates(feb).isEmpty())
    }

    @Test fun `pause uses a relevant current goal or debts without silently routing to finance`() {
        val day = sunday + 7
        val goalsOnly = ReminderFacts(openGoals = mapOf(42 to sunday), goalActionAt = cal.at(sunday, 900))
        assertEquals(goal, policy(day, facts = goalsOnly).next()?.target)
        val debtsOnly = ReminderFacts(hasOpenDebt = true, debtActionAt = cal.at(sunday, 1000))
        assertEquals(debt, policy(day, facts = debtsOnly).next()?.target)
        assertNull(policy(day, facts = goalsOnly.copy(openGoals = emptyMap())).next())
    }

    @Test fun `rules follow the local clock through a DST jump`() {
        val dst = cal.day("2027-03-28")
        val daily = rule(expense, ReminderCadence.DAILY, minute = 150)
        val candidate = policy(dst, rules = listOf(daily), pause = false).next()!!
        assertEquals(cal.at(dst, 210), candidate.at)
        assertEquals(dst, candidate.day)
    }
}
