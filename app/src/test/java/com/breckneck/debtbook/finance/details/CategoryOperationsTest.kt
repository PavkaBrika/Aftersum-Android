package com.breckneck.debtbook.finance.details

import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.signedTotal
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryOperationsTest {
    private val category = FinanceCategory(7, "Cafe", FinanceCategoryState.EXPENSE, "#ffffff", 65)
    private val day = "2026-12-14"
    private val yesterday = "2026-12-13"
    private val date = requireNotNull(LedgerDate.localDate(yesterday))
    private val first = Finance(1, "12.05".toBigDecimal(), date, null, category.id, "RUB", day)
    private val second = first.copy(id = 2, sum = "0.10".toBigDecimal())
    private val legacy = first.copy(id = 3, calendarDay = null)
    private val operations = categoryOperations(
        listOf(first, legacy, second, first.copy(id = 4, currency = "USD")), category, "RUB",
    )

    @Test fun historyUsesLedgerDaysAndFiltersCurrencyBeforeSumming() {
        val range = FinancePeriod(FinanceInterval.DATE_RANGE, yesterday, day)
        val history = operations.during(range)
        assertEquals(listOf(day, yesterday), history.days.keys.toList())
        assertEquals(listOf(second, first), history.days.getValue(day).map { it.entry })
        assertEquals("-12.15".toBigDecimal(), history.days.getValue(day).signedTotal())
        assertEquals(3, history.count)
        assertEquals("24.20".toBigDecimal(), history.total)
        assertEquals(operations.during(null).total, history.total)
        assertTrue(operations.during(range.shifted(-1)).days.isEmpty())
    }

    @Test fun deletingTheLastEntryRemovesItsDayFromEveryPeriod() {
        val today = FinancePeriod(FinanceInterval.DAY, day)
        val remaining = operations.without(second)
        assertEquals(first.sum, remaining.during(today).total)
        val earlier = remaining.without(first)
        assertTrue(earlier.during(today).days.isEmpty())
        assertEquals(listOf(yesterday), earlier.during(null).days.keys.toList())
        assertEquals(legacy.sum, earlier.total)
        assertEquals(0, earlier.without(legacy).count)
    }
}
