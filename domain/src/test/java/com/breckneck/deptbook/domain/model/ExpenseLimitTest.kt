package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Date

class ExpenseLimitTest {
    private val archived = FinanceCategory(4, "Food", FinanceCategoryState.EXPENSE, "#123456", 1, archived = true)
    private val current = archived.copy(id = 5, archived = false)
    private val categories = listOf(archived, current, current.copy(id = 6, state = FinanceCategoryState.INCOME))
    private val limit = ExpenseLimit(4, "RUB", "200.25".toBigDecimal())
    private fun purchase(id: Int, day: String, amount: String, category: Int = 4, currency: String = "RUB") =
        Finance(id, amount.toBigDecimal(), Date(0), null, category, currency, day)

    @Test fun `the same month and currency apply to every entry point including past edits`() {
        val limits = listOf(limit, limit.copy(currency = "EUR"), limit.copy(categoryId = 5))
        val payments = listOf(
            purchase(1, "2024-01-31", "1000"),
            purchase(2, "2024-02-01", "100.05"),
            purchase(3, "2024-02-29", "80.20"),
            purchase(4, "2024-02-29", "50"),
            purchase(5, "2024-03-01", "2000"),
            purchase(6, "2024-02-10", "40", currency = "EUR"),
            purchase(7, "2024-02-11", "999", category = 6),
            purchase(8, "2024-02-01", "10", category = 5).copy(
                date = requireNotNull(LedgerDate.localDate("2024-02-11")), calendarDay = null,
            ),
        )
        val results = monthlyLimitProgress(limits, categories, payments, "2024-02-01")
        assertEquals(results, monthlyLimitProgress(limits, categories, payments, "2024-02-29"))
        assertEquals(3, results.size)
        val progress = results.single { it.limit == limit }
        assertTrue(progress.category.archived)
        assertEquals(listOf(4, 3, 2), progress.purchases.map { it.finance.id })
        assertEquals("-30.00".toBigDecimal(), progress.remaining)
        assertEquals("40".toBigDecimal(), results.single { it.limit.currency == "EUR" }.spent)
        assertEquals("10".toBigDecimal(), results.single { it.category.id == 5 }.spent)
        val editing = monthlyLimitProgress(listOf(limit), categories, payments, "2024-02-01", excludeFinanceId = 2)
        assertEquals("70.05".toBigDecimal(), editing.single().remaining)
        val reset = monthlyLimitProgress(listOf(limit), categories, payments, "2025-02-01").single()
        assertTrue(reset.purchases.isEmpty())
        assertEquals(limit.amount, reset.remaining)
    }

    @Test fun `positive amounts obey the selected currency precision`() {
        assertEquals("0.001", limit.copy(currency = "KWD", amount = "0.001".toBigDecimal()).amount.toPlainString())
        assertThrows(IllegalArgumentException::class.java) { limit.copy(currency = "JPY") }
        assertThrows(IllegalArgumentException::class.java) { limit.copy(categoryId = 0) }
        assertThrows(IllegalArgumentException::class.java) { limit.copy(currency = "eur") }
        for (text in listOf("0", "-5", "0.001", "1000000000000000000")) {
            assertThrows(IllegalArgumentException::class.java) { limit.copy(amount = text.toBigDecimal()) }
        }
    }
}
