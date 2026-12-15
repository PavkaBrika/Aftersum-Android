package com.breckneck.debtbook.finance.main

import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.test.runTest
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

    @Test fun searchesAcrossCurrenciesWithNewestMatchFirstAndIncludesArchivedLegacyEntries() = runTest {
        val matches = entries.search("  КОФЕМАШИН  ")
        assertEquals(listOf("USD", "EUR", "RUB"), matches.currencies)
        val rub = matches.byCurrency.getValue("RUB")
        assertEquals(5, rub.getValue("2025-04-18").single().entry.id)
        assertEquals(3, matches.byCurrency.getValue("USD").getValue("2026-01-21").single().entry.id)
    }

    @Test fun eachDayTotalsOnlyItsMatchingEntriesInOneCurrency() = runTest {
        val income = entries.categories.last().financeCategory
        val group = FinanceCategoryWithFinances(income, financeList = mutableListOf(
            Finance(6, 8.toBigDecimal(), date, "кофемашина", 2, "EUR", "2026-01-21"),
            Finance(7, 9.toBigDecimal(), date, "кофемашина", 2, "EUR", "2025-04-18"),
            Finance(8, 55.toBigDecimal(), date, "чайник", 2, "EUR", "2026-01-21"),
        ))
        val matches = FinanceEntries(entries.categories + group).search("кофе")
        assertEquals(5, matches.count(null))
        assertEquals(3, matches.count("EUR"))
        assertEquals(1, matches.count("USD"))
        assertEquals(1, matches.count("RUB"))
        val euro = matches.byCurrency.getValue("EUR")
        assertEquals(listOf("2026-01-21", "2025-04-18"), euro.keys.toList())
        assertEquals(listOf(6, 2), euro.getValue("2026-01-21").map { it.entry.id })
        assertEquals((-4).toBigDecimal(), euro.getValue("2026-01-21").signedTotal())
        assertEquals(9.toBigDecimal(), euro.getValue("2025-04-18").signedTotal())
    }

    @Test fun blankQueriesReturnNothingAndPunctuationIsLiteral() = runTest {
        assertTrue(entries.search(" \t ").byCurrency.isEmpty())
        assertTrue(entries.search("Ремонт").byCurrency.isEmpty())
        assertEquals(listOf("USD"), entries.search("%").currencies)
    }
}
