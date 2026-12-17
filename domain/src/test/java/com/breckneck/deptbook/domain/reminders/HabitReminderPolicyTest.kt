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
        financeActionAt = cal.at(sunday, 600), hasOpenDebt = true,
        openGoals = mapOf(42 to sunday),
    )

    private fun rule(target: ReminderTarget, cadence: ReminderCadence, day: Int = 1, minute: Int = 1200,
                     enabledAt: Long = cal.at(sunday, 600)) =
        HabitRule(target, cadence, if (cadence == ReminderCadence.DAILY) 127 else 1 shl (day - 1), minute, enabledAt)

    private fun policy(day: Long, minute: Int = 0, rules: List<HabitRule> = emptyList(),
                       history: ReminderHistory = this.history, facts: ReminderFacts = this.facts) =
        HabitReminderPolicy(cal, cal.at(day, minute), rules, facts, history)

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

    @Test fun `legacy exhausted pause resets after a visit`() {
        val sent = history.copy(pauseSent = true, notificationDays = setOf(sunday + 7))
        assertNull(policy(sunday + 14, history = sent).next())
        assertNull(policy(sunday + 21, history = sent).next())
        val visited = sent.visit(sunday + 15)
        assertEquals(sunday + 22, policy(sunday + 16, history = visited).next()?.day)
    }

    @Test fun `debt and prior publications leave user schedules independent`() {
        val day = sunday + 7
        val rules = listOf(rule(goal, ReminderCadence.WEEKLY, 7), rule(expense, ReminderCadence.DAILY, minute = 1350))
        assertEquals(listOf(goal, expense), policy(day, rules = rules).candidates(day).map { it.target })
        assertEquals(goal, policy(day, rules = rules).next()?.target) // Even though general would be at noon.
        assertEquals(rules.size, policy(day, rules = rules, facts = facts.copy(dueDays = setOf(day))).candidates(day).size)
        assertEquals(rules.size, policy(day, rules = rules, history = history.copy(notificationDays = setOf(day))).candidates(day).size)
        assertNull(policy(day + 1, history = history.copy(lastExplicitDay = day)).next())
    }

    @Test fun `finance still arrives after either kind of entry`() {
        val day = sunday + 5
        val rules = listOf(rule(income, ReminderCadence.DAILY))
        val recorded = facts.copy(financeRecordedToday = setOf(ReminderKind.INCOME))
        assertEquals(rules.size, policy(day, rules = rules, facts = recorded).candidates(day).size)
        val expensesOnly = recorded.copy(financeRecordedToday = setOf(ReminderKind.EXPENSE))
        assertEquals(listOf(income), policy(day, rules = rules, facts = expensesOnly).candidates(day).map { it.target })
    }

    @Test fun `debts do not have a standalone recurring schedule`() {
        assertThrows(IllegalArgumentException::class.java) { rule(debt, ReminderCadence.WEEKLY) }
    }

    @Test fun `Saturday top-up skips Sunday only and reached or missing goals cannot ring`() {
        val day = sunday + 7
        val rules = listOf(rule(goal, ReminderCadence.WEEKLY, 7))
        val funded = ReminderFacts(openGoals = mapOf(goal.goalId to day - 1))
        assertTrue(policy(day, rules = rules, facts = funded).candidates(day).isEmpty())
        assertEquals(day + 7, policy(day, rules = rules, facts = funded).next()?.day)
        assertNull(policy(day, rules = rules, facts = ReminderFacts()).next())
    }

    @Test fun `a Monday top up does not silence Friday but a later top up does`() {
        val days = rule(goal, ReminderCadence.WEEKLY).copy(dayMask = 17)
        val monday = sunday + 1
        val friday = monday + 4
        val schedule = policy(monday, rules = listOf(days), facts = facts.copy(openGoals = mapOf(42 to monday)))
        assertTrue(schedule.explicitOn(monday).isEmpty())
        assertEquals(friday, schedule.next()?.day)
        assertTrue(schedule.explicitOn(monday + 1).isEmpty())
        val later = policy(friday, rules = listOf(days), facts = facts.copy(openGoals = mapOf(42 to friday - 1)))
        assertEquals(monday + 7, later.next()?.day)
    }

    @Test fun `a top up after midnight cancels a snooze only within its original period`() {
        fun remains(day: Long, cadence: ReminderCadence, mask: Int): Boolean {
            val alarm = rule(goal, cadence, minute = 1425).copy(dayMask = mask)
            val paid = facts.copy(openGoals = mapOf(42 to day + 1))
            return policy(day + 1, 45, listOf(alarm), facts = paid).explicitOn(day).isNotEmpty()
        }
        assertFalse(remains(sunday + 1, ReminderCadence.WEEKLY, 1))
        assertFalse(remains(cal.day("2027-02-01"), ReminderCadence.MONTHLY, 1))
        assertTrue(remains(sunday + 7, ReminderCadence.WEEKLY, 1 shl 6))
        assertTrue(remains(cal.day("2027-02-28"), ReminderCadence.MONTHLY, 1 shl 30))
        assertTrue(remains(sunday + 1, ReminderCadence.WEEKLY, 1 or 2))
        assertTrue(remains(cal.day("2027-02-01"), ReminderCadence.MONTHLY, 1 or 2))
    }

    @Test fun `after midnight only the funded goal leaves a group and its deadline stays`() {
        val day = sunday + 1
        val second = ReminderTarget(ReminderKind.GOAL, 43)
        val rules = listOf(goal, second).map { rule(it, ReminderCadence.WEEKLY, minute = 1425) }
        val paid = facts.copy(openGoals = mapOf(42 to day + 1, 43 to null),
            deadlines = mapOf(42 to day + 7), deadlineEnabledAt = cal.at(sunday, 0))
        val slots = policy(day + 1, 45, rules, facts = paid).explicitOn(day)
        assertEquals(second, slots.single { it.deadline == null }.target)
        assertEquals(goal, slots.single { it.deadline != null }.target)
    }

    @Test fun `monthly selections clamp once and reset at the calendar boundary`() {
        val days = rule(goal, ReminderCadence.MONTHLY).copy(dayMask = 1 or (1 shl 28) or (1 shl 30))
        for (last in listOf("2027-02-28", "2028-02-29", "2027-04-30")) {
            val end = cal.day(last)
            val start = cal.monthStart(end)
            val schedule = policy(start, rules = listOf(days), facts = facts.copy(openGoals = mapOf(42 to start)))
            assertTrue(schedule.explicitOn(start).isEmpty())
            assertEquals(goal, schedule.explicitOn(end).single().target)
            assertEquals(goal, schedule.explicitOn(end + 1).single().target)
        }
        assertThrows(IllegalArgumentException::class.java) { days.copy(dayMask = 0) }
        assertThrows(IllegalArgumentException::class.java) { days.copy(cadence = ReminderCadence.WEEKLY) }
    }

    @Test fun `monthly day clamps and an elapsed slot is not replayed`() {
        val feb = cal.day("2027-02-28")
        val monthly = rule(goal, ReminderCadence.MONTHLY, day = 31)
        assertEquals(feb, policy(feb - 1, rules = listOf(monthly)).next()?.day)
        assertEquals(cal.day("2027-03-31"), policy(feb, 1320, listOf(monthly), facts = ReminderFacts(openGoals = facts.openGoals)).next()?.day)
        assertTrue(policy(feb + 1, rules = listOf(monthly)).candidates(feb).isEmpty())
    }

    @Test fun `pause uses a relevant current goal or debts without silently routing to finance`() {
        val day = sunday + 7
        val goalsOnly = ReminderFacts(openGoals = mapOf(42 to sunday), goalActionAt = cal.at(sunday, 900))
        assertEquals(goal, policy(day, facts = goalsOnly).next()?.target)
        val debtsOnly = ReminderFacts(hasOpenDebt = true, debtActionAt = cal.at(sunday, 1000))
        val debtPause = policy(sunday, facts = debtsOnly).next()
        assertEquals(debt, debtPause?.target)
        assertEquals(day, debtPause?.day)
        assertTrue(debtPause?.afterPause == true)
        assertNull(policy(day, facts = debtsOnly.copy(hasOpenDebt = false)).next())
        assertNull(policy(day, facts = goalsOnly.copy(openGoals = emptyMap())).next())
    }

    @Test fun `rules follow the local clock through a DST jump`() {
        val dst = cal.day("2027-03-28")
        val daily = rule(expense, ReminderCadence.DAILY, minute = 150)
        val candidate = policy(dst, rules = listOf(daily)).next()!!
        assertEquals(cal.at(dst, 210), candidate.at)
        assertEquals(dst, candidate.day)
    }

    @Test fun `a full year never starves equal weekly goals`() {
        val rules = listOf(rule(expense, ReminderCadence.DAILY, minute = 1020),
            rule(goal, ReminderCadence.WEEKLY, 5, 1080),
            rule(goal.copy(goalId = 43), ReminderCadence.WEEKLY, 5, 1080))
        val events = (1..364).flatMap {
            policy(sunday + it, rules = rules, facts = facts.copy(openGoals = mapOf(42 to null, 43 to null)))
                .candidates(sunday + it)
        }
        assertEquals(listOf(364, 52, 52), rules.map { r -> events.count { it.target == r.target } })
    }

    @Test fun `late alarm groups goals only by original minute and filters claims`() {
        val day = sunday + 5
        val rules = (42..44).map { rule(goal.copy(goalId = it), ReminderCadence.WEEKLY, 5, if (it == 44) 1081 else 1080) } +
            rule(expense, ReminderCadence.DAILY, minute = 1080)
        val ready = policy(day, 1090, rules, facts = facts.copy(openGoals = (42..44).associateWith { null }))
            .candidates(day)
        assertEquals(listOf(1, 2, 1), ready.batches().map { it.size })
        val claimed = ready.map { it.key }.toSet()
        assertEquals(4, claimed.size)
        assertTrue(ready.none { it.key !in claimed })
    }

    @Test fun `a top up does not suppress the deadline and enabling late never catches up`() {
        val day = sunday + 7
        val due = facts.copy(deadlines = mapOf(42 to day), deadlineEnabledAt = cal.at(sunday, 540),
            openGoals = mapOf(42 to day))
        val rules = listOf(rule(goal, ReminderCadence.WEEKLY, 7, 540))
        assertTrue(policy(sunday, rules = rules, facts = due).explicitOn(sunday).isEmpty())
        assertEquals(day, policy(day, rules = rules, facts = due).explicitOn(day).single().deadline)
        assertEquals(2, policy(day, rules = rules, facts = due.copy(openGoals = mapOf(42 to null)))
            .explicitOn(day).batches().single().size)
    }

    @Test fun `repeat only on day ten unless another reminder or a visit intervenes`() {
        val first = sunday + 7
        val second = first + 3
        assertEquals(first, policy(first).next()?.day)
        val sent = history.copy(firstPause = first, notificationDays = setOf(first))
        assertEquals(second, policy(first, 721, history = sent).next()?.day)
        assertNull(policy(first, 721, history = sent, facts = facts.copy(dueDays = setOf(second + 1))).next())
        assertTrue(policy(second, history = sent.visit(first + 1)).candidates(second).isEmpty())
        assertNull(policy(sunday + 40, history = sent).next())
        assertNull(policy(second, history = sent.copy(pauseSent = true)).next())
    }
}
