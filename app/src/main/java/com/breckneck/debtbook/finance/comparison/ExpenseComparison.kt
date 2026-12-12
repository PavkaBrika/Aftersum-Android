package com.breckneck.debtbook.finance.comparison

import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

internal data class ExpensePeriod(val days: ClosedRange<String>, val total: BigDecimal?)

internal data class CategoryChange(
    val category: FinanceCategory,
    val current: List<Finance>,
    val previous: List<Finance>,
) {
    val currentTotal = current.sumOf { it.sum }
    val previousTotal = previous.sumOf { it.sum }
    val difference = currentTotal - previousTotal
}

internal data class ExpenseComparison(
    val currency: String,
    val current: ExpensePeriod,
    val previous: ExpensePeriod,
    val shortened: Boolean,
    // Only subscribers receive the breakdown and the underlying transactions.
    val changes: List<CategoryChange>?,
) {
    val difference = if (current.total != null && previous.total != null) current.total - previous.total else null
}

internal fun compareExpenses(
    categories: List<FinanceCategoryWithFinances>,
    currency: String,
    today: String,
    subscribed: Boolean,
): ExpenseComparison {
    val month = FinancePeriod(FinanceInterval.MONTH, today)
    val previousMonth = month.shifted(-1).days()
    // Ledger days are ISO dates. Clamp both ranges to the same inclusive day.
    val lastDay = minOf(today.takeLast(2), previousMonth.endInclusive.takeLast(2))
    val currentDays = month.days().start..(today.dropLast(2) + lastDay)
    val previousDays = previousMonth.start..(previousMonth.start.dropLast(2) + lastDay)
    var currentTotal: BigDecimal? = null
    var previousTotal: BigDecimal? = null
    val changes = if (subscribed) mutableListOf<CategoryChange>() else null

    for (group in categories) {
        val category = group.financeCategory
        if (category.state != FinanceCategoryState.EXPENSE) continue
        val current = mutableListOf<Finance>()
        val previous = mutableListOf<Finance>()
        for (entry in group.financeList) {
            if (entry.currency != currency) continue
            when (entry.ledgerDay) {
                in currentDays -> {
                    currentTotal = (currentTotal ?: BigDecimal.ZERO) + entry.sum
                    if (subscribed) current.add(entry)
                }
                in previousDays -> {
                    previousTotal = (previousTotal ?: BigDecimal.ZERO) + entry.sum
                    if (subscribed) previous.add(entry)
                }
            }
        }
        if (changes == null || (current.isEmpty() && previous.isEmpty())) continue
        val change = CategoryChange(category, current, previous)
        if (change.difference.signum() == 0) continue
        current.sortWith(newestFirst)
        previous.sortWith(newestFirst)
        changes.add(change)
    }
    val comparable = currentTotal != null && previousTotal != null
    return ExpenseComparison(
        currency = currency,
        current = ExpensePeriod(currentDays, currentTotal),
        previous = ExpensePeriod(previousDays, previousTotal),
        shortened = currentDays.endInclusive < today,
        changes = if (comparable) changes?.sortedByDescending { it.difference.abs() } else null,
    )
}

private val Finance.ledgerDay get() = calendarDay ?: LedgerDate.fromDate(date)
private val newestFirst = compareByDescending<Finance> { it.ledgerDay }.thenByDescending { it.id }
