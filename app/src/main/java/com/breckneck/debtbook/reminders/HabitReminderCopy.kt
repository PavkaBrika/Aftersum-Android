package com.breckneck.debtbook.reminders

import androidx.annotation.StringRes
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.reminders.ReminderKind
import kotlin.random.Random

internal data class ReminderCopy(@param:StringRes val title: Int, @param:StringRes val body: Int)

internal enum class HabitReminderCopy(private val first: ReminderCopy, private val second: ReminderCopy? = null) {
    GROUP(ReminderCopy(R.string.goal_group_title, R.string.goal_group_detail)),
    WEEK_BEFORE_DEADLINE(ReminderCopy(R.string.goal_week_title, R.string.goal_week_message)),
    DEADLINE(ReminderCopy(R.string.goal_due_title, R.string.goal_due_message)),
    FINANCE(ReminderCopy(R.string.finance_log_title, R.string.finance_log),
        ReminderCopy(R.string.finance_log_alt_title, R.string.finance_log_alt)),
    CHECK(ReminderCopy(R.string.finance_check_title, R.string.finance_check),
        ReminderCopy(R.string.finance_check_alt_title, R.string.finance_check_alt)),
    SCHEDULED_GOAL(
        ReminderCopy(R.string.reminder_goal_notification_title, R.string.reminder_goal_notification),
        ReminderCopy(R.string.reminder_goal_notification_alt_title, R.string.reminder_goal_notification_alt),
    ),
    PAUSE_DEBT(
        ReminderCopy(R.string.reminder_pause_debt_title, R.string.reminder_pause_debt),
        ReminderCopy(R.string.reminder_pause_debt_alt_title, R.string.reminder_pause_debt_alt),
    ),
    PAUSE_GOAL(
        ReminderCopy(R.string.reminder_pause_goal_title, R.string.reminder_pause_goal),
        ReminderCopy(R.string.reminder_pause_goal_alt_title, R.string.reminder_pause_goal_alt),
    ),
    PAUSE_EXPENSE(
        ReminderCopy(R.string.reminder_pause_expense_title, R.string.reminder_pause_expense),
        ReminderCopy(R.string.reminder_pause_expense_alt_title, R.string.reminder_pause_expense_alt),
    ),
    PAUSE_INCOME(
        ReminderCopy(R.string.reminder_pause_income_title, R.string.reminder_pause_income),
        ReminderCopy(R.string.reminder_pause_income_alt_title, R.string.reminder_pause_income_alt),
    );

    val hasAlternate get() = second != null

    /** Choose the first version at random, then use the other version to avoid consecutive repeats. */
    fun nextAlternate(lastAlternate: Boolean?, random: Random = Random.Default): Boolean? =
        if (hasAlternate) lastAlternate?.not() ?: random.nextBoolean() else null

    fun text(alternate: Boolean?) = if (alternate == true) second ?: first else first

    companion object {
        fun forScenario(kind: ReminderKind, afterPause: Boolean): HabitReminderCopy? = if (afterPause) when (kind) {
            ReminderKind.FINANCE -> null
            ReminderKind.EXPENSE -> PAUSE_EXPENSE
            ReminderKind.INCOME -> PAUSE_INCOME
            ReminderKind.DEBT_REVIEW -> PAUSE_DEBT
            ReminderKind.GOAL -> PAUSE_GOAL
        } else when (kind) {
            ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> FINANCE
            ReminderKind.DEBT_REVIEW -> null
            ReminderKind.GOAL -> SCHEDULED_GOAL
        }
    }
}
