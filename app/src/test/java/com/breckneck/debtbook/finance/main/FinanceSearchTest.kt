package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceSearchTest {
    private val date = requireNotNull(LedgerDate.localDate("2025-04-18"))
    private val entries = FinanceEntries(listOf(
        FinanceCategoryWithFinances(
            FinanceCategory(1, "Ремонт", FinanceCategoryState.EXPENSE, "#ffffff", 65, archived = true),
            financeList = mutableListOf(
                Finance(5, 3900.toBigDecimal(), date, "Чистка кофемашины — сервис Бодро", 1, "RUB"),
                Finance(2, 12.toBigDecimal(), date, "Фильтр КОФЕМАШИНЫ", 1, "EUR", "2026-01-21"),
            ),
        ),
        FinanceCategoryWithFinances(
            FinanceCategory(2, "Кофемашины", FinanceCategoryState.INCOME, "#ffffff", 66),
            financeList = mutableListOf(
                Finance(3, 10.toBigDecimal(), date, "Возврат 5% за кофемашину", 2, "USD", "2026-01-21"),
                Finance(4, 90.toBigDecimal(), date, null, 2, "EUR"),
            ),
        ),
    ))

    @Test fun searchesOnlyCommentsAcrossCategoriesDirectionsAndCurrenciesInFeedOrder() {
        val matches = entries.search("  КОФЕМАШИН  ")
        assertEquals(listOf(3, 2, 5), matches.map { it.entry.id })
        assertEquals(listOf("USD", "EUR", "RUB"), matches.map { it.entry.currency })
        assertEquals("2025-04-18", matches.last().day)
    }

    @Test fun blankQueriesReturnNothingAndPunctuationIsLiteral() {
        assertTrue(entries.search(" \t ").isEmpty())
        assertTrue(entries.search("Ремонт").isEmpty())
        assertEquals(3, entries.search("%").single().entry.id)
    }
}
