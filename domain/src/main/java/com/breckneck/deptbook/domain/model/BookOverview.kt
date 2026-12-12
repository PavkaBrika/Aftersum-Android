package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

data class GoalDeadline(val goal: Goal, val day: String?) {
    val remaining = goal.sum - goal.savedSum
}

/** A single currency and calendar day for every section. The sections are never summed together. */
class BookOverview(
    val today: String,
    defaultCurrency: String,
    selected: String?,
    debts: DebtBook,
    goals: List<Goal>,
    finances: FinanceBook,
    limits: List<ExpenseLimit>,
    subscribed: Boolean,
) {
    private val weekEnd = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(today) + 6 * 86_400_000L)
    private val activeGoals = goals.filter { it.isUnfinished }
    private val usedCodes = (
        debts.people.map { it.currency } + activeGoals.map { it.currency } +
            finances.currencies + limits.map { it.currency }
        ).distinct()
    val currency = selected?.takeIf { it in usedCodes || it == defaultCurrency }
        ?: defaultCurrency.takeIf { it in usedCodes } ?: usedCodes.firstOrNull() ?: defaultCurrency
    val currencies = (listOf(defaultCurrency) + usedCodes + currency).distinct()

    private val dated = debts.dated.filter { it.person.currency == currency }
    val urgent = dated.firstOrNull { it.dueDay <= weekEnd }
    val upcoming = if (urgent == null || urgent.dueDay < today) dated.firstOrNull { it.dueDay >= today } else null
    private val balances = debts.people.filter { it.currency == currency }.map { debts.balances.getValue(it.id) }
    val showDebts = balances.isNotEmpty()
    val payable = balances.filter { it.signum() < 0 }.sumOf { it }.abs()
    val receivable = balances.filter { it.signum() > 0 }.sumOf { it }

    val goal = activeGoals.asSequence().filter { it.currency == currency }.map {
        GoalDeadline(it, it.goalDay ?: it.goalDate?.let(LedgerDate::fromDate))
    }.minWithOrNull(compareBy<GoalDeadline>(
        { when {
            it.day == null -> 2
            it.day < today -> 1
            else -> 0
        } },
        { it.day },
        { it.goal.id },
    ))

    private val monitored = finances.progress(limits, subscribed, today).filter { it.limit.currency == currency }
    val priorityLimit = monitored.firstOrNull()
    val limitCount = monitored.size
    val chooseLimit = !subscribed && limits.size > 1 && limits.none { it.selected } && limits.any { it.currency == currency }
    val days = monthToDate(today)
    val expenses: BigDecimal? = if (currency in finances.currencies) {
        finances.expenses(currency, days).sumOf { it.finance.sum }
    } else null

    val expensesFirst = urgent == null && (priorityLimit?.remaining?.signum() ?: 0) >= 0 &&
        goal?.day?.let { it <= weekEnd } != true
    val empty = !showDebts && goal == null && expenses == null && priorityLimit == null && !chooseLimit
}
