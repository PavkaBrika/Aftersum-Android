package com.breckneck.deptbook.domain.util

import com.breckneck.deptbook.domain.model.Goal
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class MonthlyGoalContribution private constructor(
    val remaining: BigDecimal,
    val currency: String,
    val today: String,
    val deadline: String,
) {
    data class Plan(
        val amount: BigDecimal,
        val count: Int,
        val firstDay: String,
        val lastDay: String,
    )

    fun calculate(firstDay: String): Plan? {
        if (firstDay !in today..deadline || LedgerDate.canonical(firstDay) != firstDay) return null

        val first = calendar(firstDay)
        val end = calendar(deadline)
        val monthOffset = (end.get(Calendar.YEAR) - first.get(Calendar.YEAR)) * 12 +
            end.get(Calendar.MONTH) - first.get(Calendar.MONTH)
        val candidate = contributionDay(first, monthOffset)
        val includesDeadlineMonth = candidate <= deadline
        val lastDay = if (includesDeadlineMonth) candidate else contributionDay(first, monthOffset - 1)
        val count = if (includesDeadlineMonth) monthOffset + 1 else monthOffset
        val amount = if (count == 1) remaining else {
            remaining.divide(count.toBigDecimal(), MoneyPolicy.scale(currency), RoundingMode.CEILING)
        }
        return Plan(amount, count, firstDay, lastDay)
    }

    private fun contributionDay(first: Calendar, monthOffset: Int): String {
        // Start from the chosen date every time so a short month cannot shift the following dates.
        val date = (first.clone() as Calendar).apply { add(Calendar.MONTH, monthOffset) }
        return LedgerDate.day(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))
    }

    companion object {
        private val utc = TimeZone.getTimeZone("UTC")

        fun forGoal(goal: Goal, today: String = LedgerDate.today()): MonthlyGoalContribution? {
            val remaining = goal.sum - goal.savedSum
            if (remaining.signum() <= 0) return null

            val deadline = goal.goalDay?.let(LedgerDate::canonical)
                ?: goal.goalDate?.let(LedgerDate::fromDate)?.let(LedgerDate::canonical)
                ?: return null
            if (deadline <= today) return null

            return MonthlyGoalContribution(remaining, goal.currency, today, deadline)
        }

        private fun calendar(day: String): Calendar = Calendar.getInstance(utc, Locale.ROOT).apply {
            timeInMillis = LedgerDate.pickerMillis(day)
        }
    }
}
