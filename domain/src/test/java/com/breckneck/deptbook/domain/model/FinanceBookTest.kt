package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Date

class FinanceBookTest {
    private fun entry(id: Int, value: Int, day: String, comment: String? = null, currency: String = "RUB") =
        Finance(id, value.toBigDecimal(), Date(0), comment, 1, currency, day)

    private fun book(vararg purchases: Finance) = FinanceBook(listOf(
        FinanceCategoryWithFinances(
            FinanceCategory(1, "Cafe", FinanceCategoryState.EXPENSE, "#000000", 1, archived = true),
            financeList = purchases.toMutableList(),
        ),
        FinanceCategoryWithFinances(
            FinanceCategory(2, "Salary", FinanceCategoryState.INCOME, "#000000", 1),
            financeList = mutableListOf(entry(8, 25000, "2026-11-19", "Кофемашина").copy(financeCategoryId = 2)),
        ),
    ))

    @Test fun `search keeps old archived rows all currencies and Cyrillic without matching the category`() {
        val book = book(
            entry(1, 3900, "2025-04-18", "Чистка кофемашины"),
            entry(2, 12, "2026-01-01", "Фильтр КОФЕмашины", "EUR"),
            entry(3, 15, "2026-01-02"),
        )
        assertEquals(listOf(8, 2, 1), book.search(" КОФЕМАШИН ").map { it.finance.id })
        assertTrue(book.search("cafe").isEmpty())
        assertTrue(book.search("  ").isEmpty())
    }

    @Test fun `one month's progress changes on edits and resets with the same plan`() {
        val purchases = arrayOf(
            entry(1, 960, "2026-11-01"), entry(2, 100, "2026-10-31"),
            entry(3, 17, "2026-11-04", currency = "USD"), entry(4, 123, "2026-11-21"),
        )
        val limit = ExpenseLimit(1, "RUB", 2400.toBigDecimal())
        fun progress(day: String, vararg extra: Finance) =
            book(*purchases, *extra).progress(listOf(limit), false, day).single()
        val next = entry(5, 600, "2026-11-20")
        assertEquals(1440.toBigDecimal(), progress("2026-11-20").remaining)
        assertEquals(840.toBigDecimal(), progress("2026-11-20", next).remaining)
        assertEquals(940.toBigDecimal(), progress("2026-11-20", next.copy(sum = 500.toBigDecimal())).remaining)
        assertEquals(2400.toBigDecimal(), progress("2026-12-01", next).remaining)
        assertEquals((-60).toBigDecimal(), progress("2026-11-20", next.copy(sum = 1500.toBigDecimal())).remaining)
    }

    @Test fun `direct costs are deducted from actual receipts only once`() {
        val delivery = entry(2, 900, "2026-11-02")
        val book = book(entry(1, 8600, "2026-11-01"), delivery)
        val order = WorkOrder(1, "Kitchen", "RUB")
        val links = listOf(OrderLink(1, 1), OrderLink(8, 1))
        assertEquals(16400.toBigDecimal(), book.reports(listOf(order), links).single().difference)
        val result = book.reports(listOf(order), links + OrderLink(2, 1)).single()
        assertEquals(15500.toBigDecimal(), result.difference)
        assertEquals(9500.toBigDecimal(), result.spent)
        assertEquals(3, book.entries.size)
    }
}
