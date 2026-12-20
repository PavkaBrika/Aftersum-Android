package com.breckneck.debtbook.finance.comparison

import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinanceRow
import com.breckneck.debtbook.finance.main.groupByDay
import com.breckneck.debtbook.overview.daysUntil
import com.breckneck.debtbook.overview.shiftDays
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.io.Serializable
import java.math.BigDecimal

/** Keep only the choice in saved state. Recalculate the current cut-off on every visit. */
internal data class ComparisonChoice(
    val interval: FinanceInterval,
    val day: String,
    val endDay: String = day,
    val firstDay: String? = null,
    val firstEnd: String? = null,
    val payday: Boolean = false,
) : Serializable {
    val period get() = FinancePeriod(interval, day, endDay)

    // Move both manually chosen ranges by the same number of days, keeping their gap or overlap.
    fun moveTo(next: FinancePeriod): ComparisonChoice {
        val offset = daysUntil(day, next.day)
        return copy(
            day = next.day, endDay = next.endDay,
            firstDay = firstDay?.shiftDays(offset), firstEnd = firstEnd?.shiftDays(offset),
        )
    }

    fun ranges(today: String): ComparisonRanges {
        val current = period.days()
        val previous = if (firstDay != null && firstEnd != null) firstDay..firstEnd else period.shifted(-1).days()
        // Explicit dates and past calendar periods include every selected day.
        if (today !in current || interval == FinanceInterval.DATE_RANGE) {
            return ComparisonRanges(previous, current, payday)
        }
        val end = when (interval) {
            FinanceInterval.YEAR -> {
                val last = if (today.endsWith("-02-29")) "02-28" else today.takeLast(5)
                return ComparisonRanges(
                    previous.start..(previous.start.dropLast(5) + last),
                    current.start..(today.dropLast(5) + last),
                    shortened = today.endsWith("-02-29"),
                )
            }
            else -> minOf(daysUntil(current.start, today), daysUntil(previous.start, previous.endInclusive))
        }
        val last = current.start.shiftDays(end)
        return ComparisonRanges(previous.start..previous.start.shiftDays(end), current.start..last, shortened = last < today)
    }

    companion object {
        fun aroundPayday(day: String, length: Int): ComparisonChoice = ComparisonChoice(
            FinanceInterval.DATE_RANGE, day, day.shiftDays(length - 1),
            day.shiftDays(-length), day.shiftDays(-1), payday = true,
        )

        fun forPeriod(period: FinancePeriod, today: String): ComparisonChoice {
            // The weekly report initially compares the two last complete Monday–Sunday weeks.
            val target = if (period.interval == FinanceInterval.WEEK && period.isCurrent(today)) {
                period.shifted(-1)
            } else period
            return ComparisonChoice(target.interval, target.day, target.endDay)
        }
    }
}

internal data class ComparisonRanges(
    val first: ClosedRange<String>,
    val second: ClosedRange<String>,
    val payday: Boolean = false,
    val shortened: Boolean = false,
) {
    val overlap get() = first.start <= second.endInclusive && second.start <= first.endInclusive
    val unequal get() = daysUntil(first.start, first.endInclusive) != daysUntil(second.start, second.endInclusive)
}

internal data class CategoryExpenses(val days: Map<String, List<FinanceRow>>) {
    val total: BigDecimal = days.values.sumOf { rows -> rows.sumOf { it.entry.sum } }
}

internal data class CategoryChange(
    val category: FinanceCategory,
    val first: CategoryExpenses,
    val second: CategoryExpenses,
) {
    val difference = second.total - first.total
}

internal data class ExpenseComparison(
    val currency: String,
    val ranges: ComparisonRanges,
    val changes: List<CategoryChange>,
) {
    // An empty book for either period does not establish that the user spent zero.
    val first = changes.takeIf { it.any { change -> change.first.days.isNotEmpty() } }?.sumOf { it.first.total }
    val second = changes.takeIf { it.any { change -> change.second.days.isNotEmpty() } }?.sumOf { it.second.total }
    val difference = if (first != null && second != null) second - first else null
}

internal fun compareExpenses(
    currency: String,
    ranges: ComparisonRanges,
    first: List<FinanceCategoryWithFinances>,
    second: List<FinanceCategoryWithFinances>,
): ExpenseComparison {
    fun groupByCategory(groups: List<FinanceCategoryWithFinances>, range: ClosedRange<String>) = buildMap {
        for ((category, _, _, entries) in groups) {
            if (category.state != FinanceCategoryState.EXPENSE) continue
            val rows = mutableListOf<FinanceRow>()
            for (entry in entries) {
                if (entry.currency != currency) continue
                // Period queries also return undated legacy rows. Resolve them as in the feed.
                val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
                if (day in range) rows += FinanceRow(entry, category, day)
            }
            if (rows.isNotEmpty()) put(category.id, category to CategoryExpenses(rows.groupByDay()))
        }
    }

    val before = groupByCategory(first, ranges.first)
    val after = groupByCategory(second, ranges.second)
    val empty = CategoryExpenses(emptyMap())
    val changes = (before.keys + after.keys).map { id ->
        val a = before[id]
        val b = after[id]
        CategoryChange((a ?: requireNotNull(b)).first, a?.second ?: empty, b?.second ?: empty)
    }
    return ExpenseComparison(currency, ranges, changes.sortedByDescending { it.difference.abs() })
}
