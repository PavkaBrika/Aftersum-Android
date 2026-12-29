package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.TimeUnit

internal data class AnalyticsWeek(
    val period: FinancePeriod,
    val totals: Map<FinanceCategoryState, FinanceTotals>,
) {
    fun totalsFor(direction: FinanceCategoryState): FinanceTotals = totals.getValue(direction)
    val income get() = totalsFor(FinanceCategoryState.INCOME).total
    val expenses get() = totalsFor(FinanceCategoryState.EXPENSE).total
}

private val oneDay = TimeUnit.DAYS.toMillis(1)
private val oneWeek = oneDay * 7
private val emptyWeek = FinanceCategoryState.entries.associateWith { FinanceTotals() }

// Use the ledger's calendar days, not transaction timestamps. UTC picker dates are
// exactly 24 hours apart even when the device crosses a daylight saving boundary.
internal fun analyticsWeeks(period: FinancePeriod, selection: FinanceSelection): List<AnalyticsWeek> {
    val range = period.days()
    val monday = FinancePeriod(FinanceInterval.WEEK, range.start).days().start
    val origin = LedgerDate.pickerMillis(monday)
    fun index(day: String) = ((LedgerDate.pickerMillis(day) - origin) / oneWeek).toInt()
    val last = index(range.endInclusive)
    val amounts = mutableMapOf<Int, MutableMap<FinanceCategory, BigDecimal>>()
    for ((day, entries) in selection.days) {
        if (day !in range) continue
        val categories = amounts.getOrPut(index(day)) { mutableMapOf() }
        for (row in entries) {
            categories[row.category] = (categories[row.category] ?: BigDecimal.ZERO) + row.entry.sum
        }
    }
    return List(last + 1) { index ->
        val start = origin + index * oneWeek
        val week = FinancePeriod(
            FinanceInterval.DATE_RANGE,
            if (index == 0) range.start else LedgerDate.dayFromPickerMillis(start),
            if (index == last) range.endInclusive else LedgerDate.dayFromPickerMillis(start + oneWeek - oneDay),
        )
        val categories = amounts[index]?.map { (category, amount) -> CategoryTotal(category, amount) }
        val totals = if (categories == null) emptyWeek else FinanceCategoryState.entries.associateWith { direction ->
            summarizeCategoryAmounts(categories.filter { it.category.state == direction }, decimals = 1)
        }
        AnalyticsWeek(week, totals)
    }
}

// Round up to the next leading digit. This keeps both axes on one scale without
// rounding tiny or legacy amounts to zero or converting large amounts to Float.
internal fun weeklyAxisLimit(peak: BigDecimal): BigDecimal =
    if (peak.signum() <= 0) BigDecimal.ONE
    else peak.setScale(peak.scale() - peak.precision() + 1, RoundingMode.CEILING)
