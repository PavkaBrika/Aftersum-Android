package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class FinancePeriodTest {
    @Test fun freshLaunchUsesOnlyThePreferredCalendarUnit() {
        val today = "2026-12-14"
        fun launch(choice: String?) = feedPeriod(null, null, null, choice, today)
        assertEquals(FinancePeriod(FinanceInterval.MONTH, today), launch(null))
        assertEquals(FinancePeriod(FinanceInterval.DAY, today), launch("DAY"))
        assertEquals(launch(null), launch("invalid"))
        assertEquals(launch(null), launch("DATE_RANGE"))
        assertEquals(launch(null), launch("2026-12-12"))
        assertEquals("2026-12-14".."2026-12-20", launch("WEEK").days())
        assertEquals(FinancePeriod(FinanceInterval.DATE_RANGE, "2026-11-28", "2026-12-12"),
            feedPeriod(FinanceInterval.DATE_RANGE, "2026-11-28", "2026-12-12", "WEEK", today))
    }

    @Test fun newEntryUsesTodayWithinThePeriodAndItsStartOtherwise() {
        val month = FinancePeriod(FinanceInterval.MONTH, "2026-12-12")
        assertEquals("2026-12-14", month.entryDay("2026-12-14"))
        assertEquals("2026-12-01", month.entryDay("2027-01-01"))
        assertEquals("2026-12-14", month.shifted(-1).shifted(1).entryDay("2026-12-14"))
    }

    @Test fun weekCrossesYearAndMonthStopsBeforeNextMidnight() {
        val week = FinancePeriod(FinanceInterval.WEEK, "2027-01-01")
        assertEquals("2026-12-28".."2027-01-03", week.days())
        assertEquals("2027-01-08", week.shifted(1).day)
        val month = FinancePeriod(FinanceInterval.MONTH, "2024-01-31")
        assertEquals("2024-02-01", month.shifted(1).day)
        assertEquals("2024-02-01".."2024-02-29", month.shifted(1).days())
        val category = FinanceCategory(4, "Books", FinanceCategoryState.EXPENSE, "#ffffff", 65)
        val entries = listOf("2024-01-01", "2024-01-31", "2024-02-01").mapIndexed { index, day ->
            Finance(index + 1, "0.015".toBigDecimal(), Date(), "", 4, "RUB", day)
        }.toMutableList()
        val data = listOf(FinanceCategoryWithFinances(category, financeList = entries))
        repeat(2) {
            val result = summarizeFinances(data, "RUB", month).totals.getValue(category.state)
            assertEquals(0, result.total.compareTo("0.030".toBigDecimal()))
            assertEquals(0, 100.toBigDecimal().compareTo(result.categories.single().percent))
        }
    }

    @Test fun feedUsesLedgerDaysAndNewestIdAcrossCategories() {
        val day = "2026-11-20"
        val period = FinancePeriod(FinanceInterval.MONTH, day)
        fun group(id: Int, type: FinanceCategoryState, vararg ids: Int) = FinanceCategoryWithFinances(
            FinanceCategory(id, "Test", type, "#ffffff", 65),
            financeList = ids.map {
                Finance(it, it.toBigDecimal(), Date(0), null, id, if (it == 5) "USD" else "RUB",
                    when (it) { 4 -> "2026-11-01"; 6 -> "2026-10-31"; else -> day })
            }.toMutableList(),
        )
        val data = listOf(group(1, FinanceCategoryState.EXPENSE, 1, 3, 4, 6), group(2, FinanceCategoryState.INCOME, 2, 5))
        val result = summarizeFinances(data, "RUB", period)
        assertEquals(listOf(3, 2, 1, 4), result.days.values.flatten().map { it.entry.id })
        assertEquals(listOf(3, 1, 4), result.daysFor(FinanceCategoryState.EXPENSE).values.flatten().map { it.entry.id })
        assertEquals(listOf(day), result.daysFor(FinanceCategoryState.INCOME).keys.toList())
        assertEquals(result.days, result.daysFor(null))
        assertEquals(FinanceCategoryState.EXPENSE, result.analyticsDirection)
        assertEquals(8.toBigDecimal(), result.totals.getValue(FinanceCategoryState.EXPENSE).total)
        assertEquals(FinanceCategoryState.INCOME, summarizeFinances(data, "USD", period).analyticsDirection)
        assertTrue(summarizeFinances(data, "EUR", period).days.isEmpty())
    }

    @Test fun dailyTotalsFollowEditsDeletionsCurrencyAndDirection() {
        val day = "2026-11-20"
        fun group(id: Int, state: FinanceCategoryState, vararg amounts: String) =
            FinanceCategoryWithFinances(FinanceCategory(id, "Cafe", state, "#ffffff", 65),
                financeList = amounts.mapIndexed { index, amount ->
                    Finance(10 * id + index, amount.toBigDecimal(), Date(), null, id,
                        if (index == 3) "USD" else "RUB", if (index == 2) "2026-11-07" else day)
                }.toMutableList())
        val food = group(1, FinanceCategoryState.EXPENSE, "1260", "2820", "2340.055", "35")
        val income = group(2, FinanceCategoryState.INCOME, "6000")
        fun selection() = summarizeFinances(listOf(food, income), "RUB", FinancePeriod(FinanceInterval.MONTH, day))
        fun today(direction: FinanceCategoryState? = null) = selection().daysFor(direction).getValue(day).signedTotal()
        assertEquals(1920.toBigDecimal(), today())
        assertEquals((-4080).toBigDecimal(), today(FinanceCategoryState.EXPENSE))
        assertEquals(6000.toBigDecimal(), today(FinanceCategoryState.INCOME))
        val result = selection()
        assertEquals(result.totals.getValue(FinanceCategoryState.INCOME).total -
            result.totals.getValue(FinanceCategoryState.EXPENSE).total, result.days.values.sumOf { it.signedTotal() })
        food.financeList[0] = food.financeList[0].copy(sum = 3180.toBigDecimal())
        assertEquals(0, today().signum())
        food.financeList.removeAt(0)
        assertEquals(3180.toBigDecimal(), today())
    }

    @Test fun aCalendarPeriodIsCurrentWhenItContainsToday() {
        val week = FinancePeriod(FinanceInterval.WEEK, "2026-12-31")
        assertTrue(week.isCurrent("2027-01-03"))
        assertFalse(week.isCurrent("2027-01-04"))
        assertTrue(FinancePeriod(FinanceInterval.MONTH, "2024-02-01").isCurrent("2024-02-29"))
        assertTrue(FinancePeriod(FinanceInterval.YEAR, "2024-01-01").isCurrent("2024-12-31"))
    }

    @Test fun resultPeriodIncludesTheSavedDayWithoutDiscardingTheExistingInterval() {
        val day = FinancePeriod(FinanceInterval.DAY, "2026-12-07")
        assertEquals("2026-12-03".."2026-12-03", day.including("2026-12-03").days())
        val month = FinancePeriod(FinanceInterval.MONTH, "2026-12-07")
        assertEquals(month, month.including("2026-12-03"))
        assertEquals("2027-01-01".."2027-01-31", month.including("2027-01-03").days())
        val range = FinancePeriod(FinanceInterval.DATE_RANGE, "2026-12-05", "2026-12-07")
        assertEquals("2026-12-03".."2026-12-05", range.including("2026-12-03").days())
        assertEquals("2026-12-08".."2026-12-10", range.including("2026-12-10").days())
    }

    @Test fun customRangeShiftsCalendarDaysAndEndsAtToday() {
        val range = FinancePeriod(FinanceInterval.DATE_RANGE, "2024-02-28", "2024-03-01")
        assertEquals("2024-02-25".."2024-02-27", range.shifted(-1).days())
        assertEquals("2024-03-02".."2024-03-04", range.shifted(1).days())
        val current = range.atToday("2024-03-11")
        assertEquals("2024-03-09".."2024-03-11", current.days())
        assertTrue(current.isCurrent("2024-03-11"))
        assertFalse(current.isCurrent("2024-03-10"))
        assertEquals("2024-03-11", current.entryDay("2024-03-11"))
        assertEquals("2024-02-28", range.entryDay("2024-03-11"))
    }
}
