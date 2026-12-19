package com.breckneck.debtbook.finance.comparison

import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

internal data class ExpensePeriod(val days: ClosedRange<String>, val total: BigDecimal?, val daysWithExpenses: Int)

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
    val weekly: Boolean,
    // Only subscribers receive the breakdown and the underlying transactions.
    val changes: List<CategoryChange>?,
) {
    val difference = if (current.total != null && previous.total != null &&
        (!weekly || minOf(current.daysWithExpenses, previous.daysWithExpenses) >= 2)
    ) current.total - previous.total else null
}

internal data class ComparisonRanges(
    val current: ClosedRange<String>,
    val previous: ClosedRange<String>,
    val weekly: Boolean,
    val shortened: Boolean,
)

internal fun expenseRanges(today: String, weekly: Boolean): ComparisonRanges {
    if (weekly) {
        val week = FinancePeriod(FinanceInterval.WEEK, today)
        return ComparisonRanges(week.shifted(-1).days(), week.shifted(-2).days(), true, false)
    }
    val month = FinancePeriod(FinanceInterval.MONTH, today)
    val previous = month.shifted(-1).days()
    // Ledger days are ISO dates. Clamp both ranges to the same inclusive day.
    val lastDay = minOf(today.takeLast(2), previous.endInclusive.takeLast(2))
    val end = today.dropLast(2) + lastDay
    return ComparisonRanges(
        month.days().start..end, previous.start..(previous.start.dropLast(2) + lastDay), false, end < today,
    )
}

internal fun compareExpenses(
    categories: List<FinanceCategoryWithFinances>,
    currency: String,
    ranges: ComparisonRanges,
    subscribed: Boolean,
): ExpenseComparison {
    val currentDays = mutableSetOf<String>()
    val previousDays = mutableSetOf<String>()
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
            when (val day = entry.ledgerDay) {
                in ranges.current -> {
                    currentDays.add(day)
                    currentTotal = (currentTotal ?: BigDecimal.ZERO) + entry.sum
                    if (subscribed) current.add(entry)
                }
                in ranges.previous -> {
                    previousDays.add(day)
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
    val report = ExpenseComparison(
        currency = currency,
        current = ExpensePeriod(ranges.current, currentTotal, currentDays.size),
        previous = ExpensePeriod(ranges.previous, previousTotal, previousDays.size),
        shortened = ranges.shortened,
        weekly = ranges.weekly,
        changes = null,
    )
    if (report.difference == null || changes == null) return report
    return report.copy(changes = changes.sortedByDescending { it.difference.abs() })
}

private val Finance.ledgerDay get() = calendarDay ?: LedgerDate.fromDate(date)
private val newestFirst = compareByDescending<Finance> { it.ledgerDay }.thenByDescending { it.id }
