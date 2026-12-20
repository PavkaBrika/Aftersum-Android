package com.breckneck.debtbook.finance.comparison

import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState.EXPENSE
import com.breckneck.deptbook.domain.util.FinanceCategoryState.INCOME
import com.breckneck.deptbook.domain.util.FinanceInterval.*
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.*
import org.junit.Test

class ExpenseComparisonTest {
    private fun group(id: Int, vararg entries: Pair<String, String>, income: Boolean = false) =
        FinanceCategoryWithFinances(
            FinanceCategory(id, "Group $id", if (income) INCOME else EXPENSE, "#FFFFFF", 65, archived = id == 2),
            financeList = entries.mapIndexed { index, (day, amount) ->
                Finance(index + 1, amount.toBigDecimal(), Date(0), null, id, "RUB", day)
            }.toMutableList(),
        )

    @Test fun sameNumberOfDaysInRunningMonthsEvenAfterFebruary() {
        for ((year, end) in listOf("2026" to "28", "2024" to "29")) {
            val day = "$year-03-31"
            val ranges = ComparisonChoice(MONTH, day).ranges(day)
            assertTrue(ranges.shortened)
            assertEquals("$year-03-01".."$year-03-$end", ranges.second)
            assertEquals("$year-02-01".."$year-02-$end", ranges.first)
            val data = listOf(group(1, "$year-03-$end" to "1", "$year-02-$end" to "2", "$year-03-30" to "99"))
            assertEquals((-1).toBigDecimal(), compareExpenses("RUB", ranges, data, data).difference)
        }
        val january = ComparisonChoice(MONTH, "2027-01-01").ranges("2027-01-01")
        assertEquals("2026-12-01".."2026-12-01", january.first)
        assertFalse(january.shortened)
    }

    @Test fun historicalMonthsAreCompleteAndTheCalendarAnchorIsRetained() {
        val march = ComparisonChoice(MONTH, "2026-03-28")
        val ranges = march.ranges("2026-06-02")
        assertEquals("2026-02-01".."2026-02-28", ranges.first)
        assertEquals("2026-03-01".."2026-03-31", ranges.second)
        assertTrue(ranges.unequal)
        assertFalse(ranges.shortened)
    }

    @Test fun twoCompletedWeeksUntilTheUserExplicitlyMovesToTheCurrentWeek() {
        val today = "2027-01-05"
        val choice = ComparisonChoice.forPeriod(FinancePeriod(WEEK, today), today)
        val ranges = choice.ranges(today)
        assertEquals("2026-12-28".."2027-01-03", ranges.second)
        assertEquals("2026-12-21".."2026-12-27", ranges.first)
        val current = choice.moveTo(choice.period.shifted(1))
        assertEquals("2027-01-04".."2027-01-05", current.ranges(today).second)
        assertEquals("2026-12-28".."2026-12-29", current.ranges(today).first)
        assertEquals(ranges, current.moveTo(current.period.shifted(-1)).ranges(today))
        assertEquals(ranges, ComparisonChoice.forPeriod(FinancePeriod(WEEK, "2027-01-03"), today).ranges(today))
    }

    @Test fun calendarYearsKeepMatchingCutoffsAcrossLeapDays() {
        val choice = ComparisonChoice(YEAR, "2024-01-01")
        val february = choice.ranges("2024-02-29")
        assertEquals("2023-01-01".."2023-02-28", february.first)
        assertEquals("2024-01-01".."2024-02-28", february.second)
        assertTrue(february.shortened)
        val march = choice.ranges("2024-03-03")
        assertEquals("2023-01-01".."2023-03-03", march.first)
        assertEquals("2024-01-01".."2024-03-03", march.second)
        assertTrue(march.unequal)
        assertFalse(march.shortened)
        val wholeYear = choice.ranges("2026-05-03")
        assertEquals("2024-01-01".."2024-12-31", wholeYear.second)
        assertEquals("2023-01-01".."2023-12-31", wholeYear.first)
    }

    @Test fun manualDatesMoveTogetherAndTheAdvanceFallsInTheSecondPeriod() {
        val today = "2026-12-20"
        val advance = ComparisonChoice.aroundPayday("2026-12-11", 10)
        val ranges = advance.ranges(today)
        assertEquals("2026-12-01".."2026-12-10", ranges.first)
        assertEquals("2026-12-11".."2026-12-20", ranges.second)
        assertTrue(ranges.payday)
        assertFalse(ranges.overlap)
        val fromFeed = ComparisonChoice.forPeriod(FinancePeriod(DATE_RANGE, "2026-12-11", today), today)
        assertEquals(ranges.copy(payday = false), fromFeed.ranges(today))
        val unequal = ComparisonChoice(DATE_RANGE, "2026-04-10", "2026-04-15", "2026-02-27", "2026-02-28")
        val shifted = unequal.moveTo(unequal.period.shifted(1)).ranges(today)
        assertTrue(shifted.unequal)
        assertEquals("2026-03-05".."2026-03-06", shifted.first)
        assertEquals("2026-04-16".."2026-04-21", shifted.second)
    }

    @Test fun archivedCategoriesAndLegacyEntriesFollowTheFeedWithoutCombiningCurrenciesOrDirections() {
        val ranges = ComparisonChoice.aroundPayday("2026-12-11", 10).ranges("2026-12-20")
        val transport = group(1, "2026-12-06" to "920", "2026-12-10" to "420")
        transport.financeList += Finance(3, 780.toBigDecimal(), requireNotNull(LedgerDate.localDate("2026-12-11")), null, 1, "RUB")
        transport.financeList += Finance(4, BigDecimal.TEN, Date(), null, 1, "EUR", "2026-12-10")
        val data = listOf(
            transport, group(2, "2026-12-01" to "350", "2026-12-20" to "2810"),
            group(3, "2026-12-13" to "15000", income = true),
        )
        val report = compareExpenses("RUB", ranges, data, data)
        assertEquals(1690.toBigDecimal(), report.first)
        assertEquals(3590.toBigDecimal(), report.second)
        assertEquals(1900.toBigDecimal(), report.difference)
        assertEquals(listOf(2, 1), report.changes.map { it.category.id })
        assertEquals((-560).toBigDecimal(), report.changes.last().difference)
        assertEquals(report.difference, report.changes.sumOf { it.difference })
        assertEquals(listOf("2026-12-10", "2026-12-06"), report.changes.last().first.days.keys.toList())
        assertTrue(report.changes.first().category.archived)
    }

    @Test fun sharedDayCountsInBothRangesAndKeepsNewestFirstWithoutRounding() {
        val data = listOf(group(1, "2026-12-09" to "0.015", "2026-12-10" to "1.1", "2026-12-10" to "0.005"))
        val ranges = ComparisonRanges("2026-12-07".."2026-12-10", "2026-12-10".."2026-12-11")
        val report = compareExpenses("RUB", ranges, data, data)
        assertTrue(ranges.overlap)
        assertTrue(ranges.unequal)
        assertEquals("1.120".toBigDecimal(), report.first)
        assertEquals("1.105".toBigDecimal(), report.second)
        assertEquals("-0.015".toBigDecimal(), report.difference)
        assertEquals(listOf(3, 2), report.changes.single().second.days.getValue("2026-12-10").map { it.entry.id })
    }

    @Test fun aMissingPeriodIsDifferentFromUnchangedSpending() {
        val day = "2026-12-12"
        val ranges = ComparisonChoice(DAY, day).ranges(day)
        val data = listOf(group(1, day to "20.00", "2026-12-11" to "20"))
        assertNull(compareExpenses("RUB", ranges, emptyList(), data).difference)
        assertNull(compareExpenses("EUR", ranges, data, data).second)
        val report = compareExpenses("RUB", ranges, data, data)
        assertEquals(0, report.difference?.signum())
        assertEquals(0, report.changes.single().difference.signum())
    }
}
