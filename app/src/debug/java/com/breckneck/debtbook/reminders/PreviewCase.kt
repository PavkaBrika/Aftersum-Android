package com.breckneck.debtbook.reminders

import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.deptbook.domain.reminders.*
import java.util.TimeZone

internal enum class PreviewCase(
    val label: Int,
    val kind: ReminderKind,
    val copy: HabitReminderCopy?,
    val pause: Boolean = false,
) {
    EMPTY(R.string.dev_empty_day, ReminderKind.FINANCE, HabitReminderCopy.FINANCE),
    RECORDED(R.string.dev_recorded_day, ReminderKind.FINANCE, HabitReminderCopy.CHECK),
    TOP_UP(R.string.reminder_goal, ReminderKind.GOAL, HabitReminderCopy.SCHEDULED_GOAL),
    WEEK_BEFORE_DEADLINE(R.string.dev_goal_week, ReminderKind.GOAL, HabitReminderCopy.WEEK_BEFORE_DEADLINE),
    DEADLINE(R.string.dev_goal_due, ReminderKind.GOAL, HabitReminderCopy.DEADLINE),
    GROUP(R.string.dev_group, ReminderKind.GOAL, HabitReminderCopy.GROUP),
    DEBT(R.string.due_channel, ReminderKind.DEBT_REVIEW, null),
    EXPENSE(R.string.dev_pause_expense, ReminderKind.EXPENSE, HabitReminderCopy.PAUSE_EXPENSE, true),
    INCOME(R.string.dev_pause_income, ReminderKind.INCOME, HabitReminderCopy.PAUSE_INCOME, true),
    OPEN_DEBTS(R.string.dev_pause_debts, ReminderKind.DEBT_REVIEW, HabitReminderCopy.PAUSE_DEBT, true),
    SAVINGS(R.string.dev_pause_goal, ReminderKind.GOAL, HabitReminderCopy.PAUSE_GOAL, true);

    val channel get() = when {
        pause -> HabitReminders.PAUSE
        this == DEBT -> DebtReminders.CHANNEL
        else -> HabitReminders.CHANNEL
    }
    val variants get() = if (copy?.hasAlternate == true) listOf(false, true) else listOf(false)
    fun text(alternate: Boolean) = copy?.text(alternate) ?: debtDueCopy

    // Run the real pause policy on a separate short history. Never advance the ledger clock.
    fun simulatePause(repeat: Boolean): HabitOccurrence? {
        require(pause)
        val calendar = ReminderCalendar(TimeZone.getDefault())
        val last = calendar.day(System.currentTimeMillis())
        val at = calendar.at(last, 600)
        val facts = when (kind) {
            ReminderKind.GOAL -> ReminderFacts(openGoals = mapOf(1 to last), goalActionAt = at)
            ReminderKind.DEBT_REVIEW -> ReminderFacts(hasOpenDebt = true, debtActionAt = at)
            else -> ReminderFacts(financeKinds = setOf(kind), financeActions = mapOf(kind to at))
        }
        fun candidate(day: Long, first: Long?) = HabitReminderPolicy(
            calendar, calendar.at(day, 660), emptyList(), facts, ReminderHistory(listOf(last), firstPause = first),
        ).candidates(day).singleOrNull { it.afterPause && it.target.kind == kind }
        val initial = candidate(last + 7, null) ?: return null
        return if (repeat) candidate(last + 10, initial.day) else initial
    }
}
