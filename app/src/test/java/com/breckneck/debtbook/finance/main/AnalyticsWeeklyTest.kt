package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.util.Date
import java.util.concurrent.TimeUnit

class AnalyticsWeeklyTest {
    @Test fun calendarWeeksAreClippedToTheMonthAndKeepEmptyWeeks() {
        val november = FinancePeriod(FinanceInterval.MONTH, "2026-11-14")
        val weeks = analyticsWeeks(november, FinanceSelection())
        assertEquals(
            listOf("01" to "01", "02" to "08", "09" to "15", "16" to "22", "23" to "29", "30" to "30"),
            weeks.map { it.period.day.takeLast(2) to it.period.endDay.takeLast(2) },
        )
        assertTrue(weeks.all { it.period.interval == FinanceInterval.DATE_RANGE })
        assertTrue(weeks.all { it.income == BigDecimal.ZERO && it.expenses == BigDecimal.ZERO })
        assertTrue(weeks.all { it.totalsFor(FinanceCategoryState.EXPENSE).categories.isEmpty() })
    }

    @Test fun rangeCrossingNewYearCountsEveryDayOnceAndPreservesTheCurrencyAndPrecision() {
        val range = FinancePeriod(FinanceInterval.DATE_RANGE, "2026-12-26", "2027-01-05")
        fun group(id: Int, direction: FinanceCategoryState, vararg amounts: Pair<String, String>) =
            FinanceCategoryWithFinances(
                FinanceCategory(id, "Group $id", direction, "#ffffff", 65),
                financeList = amounts.mapIndexed { i, (day, amount) ->
                    Finance(id * 10 + i, amount.toBigDecimal(), Date(0), null, id, "RUB", day)
                }.toMutableList(),
            )
        val rent = group(1, FinanceCategoryState.EXPENSE, "2026-12-25" to "50", "2026-12-26" to "0.015",
            "2026-12-27" to "0.015", "2026-12-28" to "1", "2027-01-03" to "2", "2027-01-06" to "70")
        val books = group(2, FinanceCategoryState.EXPENSE, "2027-01-01" to "1", "2027-01-03" to "0.5")
        val pay = group(3, FinanceCategoryState.INCOME, "2026-12-31" to "250", "2027-01-04" to "300",
            "2027-01-05" to "500")
        pay.financeList.last().currency = "USD"

        val summary = summarizeFinances(listOf(rent, books, pay), "RUB", range)
        val weeks = analyticsWeeks(range, summary)
        assertEquals(
            listOf("2026-12-26".."2026-12-27", "2026-12-28".."2027-01-03", "2027-01-04".."2027-01-05"),
            weeks.map { it.period.days() },
        )
        assertEquals(listOf("0.030", "4.5", "0"), weeks.map { it.expenses.toPlainString() })
        assertEquals(listOf("0", "250", "300"), weeks.map { it.income.toPlainString() })
        val categories = weeks[1].totalsFor(FinanceCategoryState.EXPENSE).categories
        assertEquals(listOf(1, 2), categories.map { it.category.id })
        assertEquals(listOf("66.7", "33.3"), categories.map { it.percent.toPlainString() })
        FinanceCategoryState.entries.forEach { direction ->
            assertEquals(summary.totals.getValue(direction).total, weeks.sumOf { it.totalsFor(direction).total })
        }
    }

    @Test fun dayAndWeekSelectionsKeepTheExactRange() {
        for (interval in listOf(FinanceInterval.DAY, FinanceInterval.WEEK)) {
            val period = FinancePeriod(interval, "2024-02-29")
            assertEquals(period.days(), analyticsWeeks(period, FinanceSelection()).single().period.days())
        }
    }

    @Test fun leapYearCanHaveFiftyFourConsecutiveCalendarWeeks() {
        val weeks = analyticsWeeks(FinancePeriod(FinanceInterval.YEAR, "2012-03-01"), FinanceSelection())
        assertEquals(54, weeks.size)
        assertEquals("2012-01-01".."2012-01-01", weeks.first().period.days())
        assertEquals("2012-12-31".."2012-12-31", weeks.last().period.days())
        weeks.zipWithNext().forEach { (prior, next) ->
            assertEquals(TimeUnit.DAYS.toMillis(1),
                LedgerDate.pickerMillis(next.period.day) - LedgerDate.pickerMillis(prior.period.endDay))
        }
    }

    @Test fun axisLimitCoversThePeakEvenForSubunitOrVeryLargeAmounts() {
        listOf("0" to "1", "0.000015" to "0.00002", "1" to "1", "45450" to "50000",
            "99999999999999999999" to "100000000000000000000").forEach { (peak, expected) ->
            assertEquals(expected, weeklyAxisLimit(peak.toBigDecimal()).toPlainString())
        }
    }
}
