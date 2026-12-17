package com.breckneck.debtbook.finance.comparison

import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class ExpenseComparisonTest {
    private fun compareExpenses(
        groups: List<FinanceCategoryWithFinances>, currency: String, day: String, subscribed: Boolean,
    ) = compareExpenses(groups, currency, expenseRanges(day, weekly = false), subscribed)

    @Test fun weeksUseTwoCompleteMondayToSundayPeriodsAcrossYears() {
        val ranges = expenseRanges("2027-01-04", weekly = true)
        assertEquals("2026-12-28".."2027-01-03", ranges.current)
        assertEquals("2026-12-21".."2026-12-27", ranges.previous)
        assertEquals(ranges, expenseRanges("2027-01-10", weekly = true))
        val data = listOf(
            group(1, "2026-12-21" to "400", "2026-12-25" to "400", "2026-12-28" to "400",
                "2026-12-28" to "400", "2027-01-03" to "1600", "2027-01-04" to "5000"),
            group(2, "2026-12-27" to "1600", "2026-12-20" to "100"),
            group(3, "2027-01-02" to "700", income = true),
        )
        val paid = compareExpenses(data, "RUB", ranges, true)
        assertEquals(paid.copy(changes = null), compareExpenses(data, "RUB", ranges, false))
        assertEquals(2, paid.current.daysWithExpenses)
        assertEquals(3, paid.previous.daysWithExpenses)
        assertEquals(2400.toBigDecimal(), paid.current.total)
        assertEquals(BigDecimal.ZERO, paid.difference)
        assertEquals(listOf(1600, -1600), requireNotNull(paid.changes).map { it.difference.toInt() })
        assertNull(compareExpenses(data, "EUR", ranges, true).current.total)
    }

    @Test fun aSingleRecordedDayOrEmptyWeekShowsTotalsOnly() {
        val ranges = expenseRanges("2026-11-18", weekly = true)
        val cafe = group(1, "2026-11-09" to "150", "2026-11-09" to "10")
        val missing = compareExpenses(listOf(cafe), "RUB", ranges, true)
        assertNull(missing.previous.total)
        assertEquals(160.toBigDecimal(), missing.current.total)
        val data = listOf(cafe, group(2, "2026-11-02" to "900", "2026-11-03" to "300"))
        val report = compareExpenses(data, "RUB", ranges, true)
        assertEquals(1, report.current.daysWithExpenses)
        assertEquals(1200.toBigDecimal(), report.previous.total)
        assertNull(report.difference)
        assertNull(report.changes)
    }

    private fun group(id: Int, vararg entries: Pair<String, String>, income: Boolean = false) =
        FinanceCategoryWithFinances(
            FinanceCategory(
                id, "Group $id", if (income) FinanceCategoryState.INCOME else FinanceCategoryState.EXPENSE,
                "#FFFFFF", 65, archived = id == 2,
            ),
            financeList = entries.mapIndexed { index, (day, amount) ->
                Finance(index + 1, amount.toBigDecimal(), Date(0), null, id, "RUB", day)
            }.toMutableList(),
        )

    @Test fun totalsRemainFreeButOnlySubscribersReceiveTheBreakdownAndPurchases() {
        val cafe = group(1, "2026-11-01" to "2400", "2026-11-20" to "2900", "2026-10-06" to "2100",
            "2026-10-25" to "500", "2026-11-21" to "800")
        cafe.financeList.add(Finance(6, BigDecimal.TEN, Date(), null, 1, "EUR", "2026-11-20"))
        val data = listOf(
            group(2, "2026-11-12" to "13100", "2026-10-19" to "12900"), cafe,
            group(3, "2026-11-05" to "15000", income = true),
        )
        val free = compareExpenses(data, "RUB", "2026-11-20", subscribed = false)
        val paid = compareExpenses(data, "RUB", "2026-11-20", subscribed = true)
        assertEquals(paid.copy(changes = null), free)
        assertEquals(18400.toBigDecimal(), free.current.total)
        assertEquals(15000.toBigDecimal(), free.previous.total)
        assertEquals(3400.toBigDecimal(), free.difference)
        assertFalse(paid.shortened)
        val changes = requireNotNull(paid.changes)
        assertEquals(listOf(1, 2), changes.map { it.category.id })
        assertEquals(3200.toBigDecimal(), changes.first().difference)
        assertEquals(listOf(2, 1), changes.first().current.map { it.id })
        assertEquals(listOf(3), changes.first().previous.map { it.id })
        assertEquals(free.difference, changes.sumOf { it.difference })
    }

    @Test fun usesEqualInclusiveRangesEvenAfterFebruaryAndAcrossNewYear() {
        for ((year, end) in listOf("2026" to "28", "2024" to "29")) {
            val data = listOf(group(1, "$year-03-$end" to "1", "$year-02-$end" to "2", "$year-03-30" to "99"))
            val report = compareExpenses(data, "RUB", "$year-03-31", true)
            assertEquals("$year-03-01".."$year-03-$end", report.current.days)
            assertEquals("$year-02-01".."$year-02-$end", report.previous.days)
            assertTrue(report.shortened)
            assertEquals((-1).toBigDecimal(), report.difference)
        }
        val january = compareExpenses(emptyList(), "USD", "2027-01-01", true)
        assertEquals("2026-12-01".."2026-12-01", january.previous.days)
        assertFalse(january.shortened)
    }

    @Test fun sortsByMagnitudeIncludesOneSidedCategoriesAndIgnoresScaleOnlyChanges() {
        val data = listOf(
            group(1, "2026-01-01" to "0.015"),
            group(2, "2025-12-01" to "0.025"),
            group(3, "2026-01-01" to "3.00", "2025-12-01" to "3"),
        )
        val result = compareExpenses(data, "RUB", "2026-01-01", true)
        val changes = requireNotNull(result.changes)
        assertEquals(listOf(2, 1), changes.map { it.category.id })
        assertEquals(BigDecimal.ZERO, changes.first().currentTotal)
        assertEquals(BigDecimal.ZERO, changes.last().previousTotal)
        assertEquals("-0.010".toBigDecimal(), result.difference)
    }

    @Test fun missingPeriodIsDifferentFromZeroChange() {
        val group = group(1, "2026-11-01" to "7")
        val data = listOf(group)
        for (today in listOf("2026-11-04", "2026-12-04", "2027-01-04")) {
            val incomplete = compareExpenses(data, "RUB", today, true)
            assertNull(incomplete.difference)
            assertNull(incomplete.changes)
        }
        group.financeList.add(Finance(2, 7.toBigDecimal(), requireNotNull(LedgerDate.localDate("2026-10-04")), null, 1, "RUB"))
        val complete = compareExpenses(data, "RUB", "2026-11-04", true)
        assertEquals(BigDecimal.ZERO, complete.difference)
        assertTrue(requireNotNull(complete.changes).isEmpty())
    }
}
