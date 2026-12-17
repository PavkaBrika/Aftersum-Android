package com.breckneck.debtbook.overview

import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.*
import org.junit.Test

class OverviewDataTest {
    private val today = "2026-11-20"
    private fun loan(id: Int, offset: Int?, amount: Int = 4200, person: Int = 1) =
        DebtDomain(id, amount.toBigDecimal(), person, "Билеты", today,
            dueDay = offset?.let(today::shiftDays), recordedAsLoan = true)
    private fun goal(id: Int, offset: Int?, saved: Int = 12000) =
        Goal(id, "Наушники", 18000.toBigDecimal(), saved.toBigDecimal(), "RUB", null,
            Date(), null, goalDay = offset?.let(today::shiftDays))
    private fun view(
        rows: List<DebtDomain> = emptyList(), goals: List<Goal> = emptyList(),
        currencies: List<String> = listOf("RUB"), journal: Map<Int, BigDecimal> = emptyMap(),
    ): OverviewData {
        val people = currencies.mapIndexed { i, code ->
            HumanDomain(i + 1, "Михаил", rows.filter { it.idHuman == i + 1 }.sumOf { it.effectiveSum }, code)
        }
        return OverviewData(OverviewSnapshot(people, rows, journal, goals, emptyList()), today, "EUR")
    }

    @Test fun deadlinesAndStableTies() {
        val rows = listOf(loan(1, 0), loan(2, 0, -1), loan(3, 7), loan(4, 8), loan(5, null),
            loan(6, -1), loan(7, -2), loan(8, -3), loan(9, -4), loan(10, 1))
        val data = view(rows, listOf(goal(1, -5), goal(2, 7), goal(3, 8), goal(4, null), goal(5, -6, 18000)))
        assertEquals(listOf(9,8,7,6,2,1,10,3), data.urgentLoans.map { it.id })
        assertTrue(data.goalsFirst)
        assertFalse(view(rows, listOf(goal(1, -4))).goalsFirst)
        assertEquals(listOf(1,2), data.urgentGoals.map { it.goalId })
        assertEquals(3, data.featured?.goalId)
        assertEquals("2027-01-06", "2026-12-30".shiftDays(7))
    }

    @Test fun separateLoansAndNetBalances() {
        val rows = listOf(loan(1,-2,-4200), loan(2,0,12400), loan(3,1,-500,2),
            loan(4,0,1200).copy(repaymentOfId = 1), loan(5,0,-2400).copy(repaymentOfId = 2))
        val data = view(rows, currencies = listOf("RUB","RUB"), journal = mapOf(2 to 20.toBigDecimal()))
        assertEquals(listOf(3000,10000,500), data.urgentLoans.map { it.amount.toInt() })
        assertEquals(7000, data.debtTotals.single().receivable.toInt())
        assertEquals(-480, data.debtTotals.single().payable.toInt())
        val paid = rows + loan(6,0,3000).copy(repaymentOfId = 1)
        assertEquals(listOf(2,3), view(paid, currencies = listOf("RUB","RUB")).urgentLoans.map { it.id })
        assertEquals(1, view(rows + paid.last().copy(cancelled = true)).urgentLoans.first().id)
        assertTrue(data.financeTotals.isEmpty())
    }

    @Test fun ranksOpenLoansEvenWithoutDates() {
        val rows = listOf(loan(1,null), loan(2,2,person=2), loan(3,1,person=3), loan(4,5,person=2))
        val codes = listOf("CAD","EUR","USD")
        assertEquals(listOf("EUR","USD","CAD"), view(rows, currencies=codes).debtTotals.map { it.currency })
        val closed = view(listOf(rows[0], loan(7,null,-4200).copy(repaymentOfId=1)))
        assertEquals(0, closed.debtTotals.single().total.signum())
        assertFalse(closed.hasOpenLoans)
    }

    @Test fun hiddenGoalsNeverRepeat() {
        val goals = (1..6).map { goal(it,it) }
        assertNull(view(goals=goals).featured)
        assertEquals(7, view(goals=goals + goal(7,null)).featured?.goalId)
        assertEquals(99, view(goals=listOf(goal(1,0,17999))).urgentGoals.single().percent)
        assertTrue(view(goals=listOf(goal(1,0,18001))).featured!!.isReached)
    }

    @Test fun financeDemoIncludesArchivedExpensesAndZeroDays() {
        fun group(income: Boolean, entries: List<Pair<Int,Int>>, code: String) = FinanceCategoryWithFinances(
            FinanceCategory(1, "", if (income) FinanceCategoryState.INCOME else FinanceCategoryState.EXPENSE, "", 0, archived = true),
            financeList = entries.mapTo(mutableListOf()) { (d,amount) ->
                Finance(0, amount.toBigDecimal(), LedgerDate.localDate(today.shiftDays(d-20))!!, null, 1, code)
            })
        val entries = listOf(1 to 350,3 to 560,4 to 280,6 to 720,8 to 600,9 to 180,10 to 440,
            12 to 520,13 to 620,15 to 230,17 to 610,18 to 270,20 to 350,20 to 120)
        val snapshot = OverviewSnapshot(emptyList(), emptyList(), emptyMap(), emptyList(), listOf(
            group(false,entries,"RUB"), group(true,listOf(5 to 74000),"RUB"),
            group(false,listOf(3 to 34),"EUR"), group(true,listOf(1 to 500),"USD")))
        val data = OverviewData(snapshot,today,"CAD")
        assertEquals(listOf("RUB","USD","EUR"), data.financeTotals.map { it.code })
        assertEquals(Spending(BigDecimal.ZERO,5380.toBigDecimal()), data.spending[18])
        assertEquals(Spending(470.toBigDecimal(),5850.toBigDecimal()), data.spending[19])
        val week = OverviewRange(today.shiftDays(-6),today,PeriodChoice.WEEK)
        assertEquals(1580, OverviewData(snapshot,today,"RUB",week).spending.total.toInt())
        assertEquals("EUR", OverviewData(snapshot,today,"EUR").currency)
        val inactive = OverviewData(snapshot, today, "RUB", week, "USD")
        assertEquals("RUB", inactive.currency)
        assertEquals(1580, inactive.spending.total.toInt())
        assertEquals(listOf("RUB"), inactive.financeTotals.map { it.code })
        assertEquals(inactive.financeTotals, inactive.financePreview)
        assertEquals("RUB", OverviewData(snapshot, today, "EUR", week).currency)
        val incomeDay = OverviewRange("2026-11-01", "2026-11-02", PeriodChoice.CUSTOM)
        assertEquals(listOf("RUB", "USD"), OverviewData(snapshot, today, "RUB", incomeDay).financePreview.map { it.code })
        val empty = OverviewRange("2026-10-01", "2026-10-02", PeriodChoice.CUSTOM)
        val emptyPeriod = OverviewData(snapshot, today, "RUB", empty)
        assertTrue(emptyPeriod.hasFinances)
        assertTrue(emptyPeriod.financeTotals.isEmpty())
        assertTrue(emptyPeriod.financePreview.isEmpty())
        assertEquals(0, emptyPeriod.spending.total.signum())
        val zeros = OverviewSnapshot(emptyList(), emptyList(), emptyMap(), emptyList(), listOf(
            group(false, listOf(1 to 0), "EUR"), group(true, listOf(2 to 0), "EUR"),
            group(false, listOf(1 to 100), "RUB"), group(true, listOf(2 to 100), "RUB"),
            group(true, listOf(1 to 50), "USD")))
        val active = OverviewData(zeros, today, "EUR", selectedCurrency = "USD")
        assertEquals(listOf("USD", "RUB"), active.financeTotals.map { it.code })
        assertEquals(0, active.spending.total.signum())
    }

    @Test fun monthLabelIncludesCompleteHistoricalMonthsAndThisMonthToDate() {
        fun interval(start: String, end: String) = OverviewRange(start, end, PeriodChoice.CUSTOM)
            .labelPeriod(today).interval
        assertEquals(FinanceInterval.MONTH, OverviewRange.resolve(today).labelPeriod(today).interval)
        assertEquals(FinanceInterval.MONTH, interval("2026-02-01", "2026-02-28"))
        assertEquals(FinanceInterval.MONTH, interval("2024-02-01", "2024-02-29"))
        assertEquals(FinanceInterval.DATE_RANGE, interval("2024-02-01", "2024-02-28"))
        assertEquals(FinanceInterval.DATE_RANGE, interval("2026-11-02", today))
        assertEquals(FinanceInterval.DATE_RANGE, interval("2025-12-01", "2026-01-31"))
    }

    @Test fun restoreRejectsSingleDaysAndFutureRanges() {
        val defaults = OverviewRange.resolve(today)
        for (end in listOf(today,today.shiftDays(1))) {
            assertEquals(defaults, OverviewRange.resolve(today,OverviewRange(today,end,PeriodChoice.CUSTOM)))
        }
        val pair = OverviewRange(today.shiftDays(-1),today,PeriodChoice.CUSTOM)
        assertEquals(pair,OverviewRange.resolve(today,pair))
        assertEquals("2026-12-26",OverviewRange.resolve("2027-01-01").start)
        val long = SpendingSeries(pair.copy(start="1900-01-01"),mapOf(today to BigDecimal.ONE))
        assertEquals(BigDecimal.ZERO,long[long.lastIndex-1].cumulative)
        assertEquals(BigDecimal.ONE,long[long.lastIndex].daily)
    }
}

class GreetingTest {
    @Test fun boundariesAndRounds() {
        assertEquals(listOf(DayPart.NIGHT, DayPart.MORNING, DayPart.MORNING, DayPart.DAY,
            DayPart.DAY, DayPart.EVENING, DayPart.EVENING, DayPart.NIGHT),
            listOf(4,5,11,12,17,18,22,23).map(::dayPart))
        var history = ""
        repeat(100) {
            val next = nextGreeting(history)
            assertNotEquals(history.lastOrNull(), next.last())
            assertEquals(it % 4 + 1, next.toSet().size)
            history = next
        }
    }
}
