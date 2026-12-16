package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState.EXPENSE
import com.breckneck.deptbook.domain.util.FinanceCategoryState.INCOME
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FrequentCategoriesTest {
    @Test fun ranksActiveCategoriesByCountWithinCurrencyDirectionAndDateRange() {
        val days = "2026-03-02".."2026-03-31"
        fun group(id: Int, count: Int, currency: String = "RUB", archived: Boolean = false,
                  income: Boolean = false, day: String = days.start): FinanceCategoryWithFinances {
            val category = FinanceCategory(id, "Test", if (income) INCOME else EXPENSE, "#ffffff", 65, archived = archived)
            val date = requireNotNull(LedgerDate.localDate(day))
            return FinanceCategoryWithFinances(category, financeList = MutableList(count) {
                Finance(it, (1000 / count).toBigDecimal(), date, null, id, currency, if (it == 0) null else day)
            })
        }
        val choices = frequentCategories(listOf(
            group(5, 2), group(4, 2), group(3, 3), group(2, 1), group(1, 4, day = days.endInclusive),
            group(6, 8, archived = true), group(7, 5, "EUR"), group(8, 6, income = true),
            group(9, 10, day = "2026-03-01"), group(10, 9, day = "2026-04-01"),
        ), days)
        assertEquals(listOf(1, 3, 4), choices.getValue("RUB" to EXPENSE).categories.map { it.id })
        assertEquals(7, choices.getValue("EUR" to EXPENSE).categories.single().id)
        assertEquals(8, choices.getValue("RUB" to INCOME).categories.single().id)
    }

    @Test fun suggestsThreeExactAmountsPerCategoryAndCurrencyWithNewestEntryBreakingTies() {
        val date = requireNotNull(LedgerDate.localDate("2026-03-20"))
        fun entry(id: Int, amount: String, currency: String = "RUB", day: String? = null) =
            Finance(id, amount.toBigDecimal(), date, null, 1, currency, day)
        val books = FinanceCategory(1, "Books", EXPENSE, "#ffffff", 65)
        val group = FinanceCategoryWithFinances(books, financeList = mutableListOf(
            entry(1, "350.0"), entry(2, "350.00"), entry(3, "11.50"), entry(4, "12"),
            entry(5, "19"), entry(6, "700", "USD"), entry(7, "0"), entry(8, "1.234"),
            entry(9, "900", day = "2026-01-01"),
        ))
        val result = frequentCategories(listOf(group), "2026-03-02".."2026-03-31")
        assertEquals(listOf("350", "19", "12"),
            result.getValue("RUB" to EXPENSE).amounts.getValue(1).map { it.toPlainString() })
        assertEquals("700", result.getValue("USD" to EXPENSE).amounts.getValue(1).single().toPlainString())
    }
}
