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

    @Test fun namesInLocalizedCommentsAreSearchableWithoutChangingTheOriginal() = runTest {
        val names = listOf("Dvořák", "Åsa", "Søren", "Aino", "علي", "小林", "陳美玲", "민지", "Anna")
        val ledger = FinanceEntries(listOf(FinanceCategoryWithFinances(
            entries.categories.last().financeCategory,
            financeList = names.mapIndexed { i, name ->
                Finance(i + 1, 10.toBigDecimal(), date, name, 2, "CZK")
            }.toMutableList(),
        )))
        for (name in names) {
            val matches = ledger.search(name.uppercase()).byCurrency.getValue("CZK")
            assertEquals(name, matches.values.single().single().entry.info)
        }
    }

    @Test fun combiningVowelsStayInHindiSuggestions() = runTest {
        val word = "किराना"
        val ledger = FinanceEntries(listOf(FinanceCategoryWithFinances(
            entries.categories.last().financeCategory,
            financeList = mutableListOf(Finance(1, 10.toBigDecimal(), date, word, 2, "INR")),
        )))
        assertEquals(listOf(word), ledger.start().words)
        assertEquals(1, ledger.search(word).count(null))
    }

    @Test fun turkishIFormsMatchCommentsWithoutChangingTheirSpelling() = runTest {
        val rows = listOf("İzmir", "IZMIR", "ızmır", "izmir").mapIndexed { index, text ->
            Finance(index + 1, 10.toBigDecimal(), date, text, 2, "TRY")
        }
        val ledger = FinanceEntries(listOf(FinanceCategoryWithFinances(
            entries.categories.last().financeCategory, financeList = rows.toMutableList(),
        )))
        for (row in rows) assertEquals(4, ledger.search(row.info!!).count(null))
        assertEquals(1, ledger.start().words.size)
        assertTrue(ledger.start().words.single() in rows.map { it.info })
    }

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

    @Test fun showsFiveLatestAcrossCurrenciesAndArchivedCategoriesEvenWithoutComments() = runTest {
        val additions = FinanceCategoryWithFinances(entries.categories.last().financeCategory, financeList = mutableListOf(
            Finance(6, 15.toBigDecimal(), date, "Такси домой", 2, "EUR", "2026-02-14"),
            Finance(7, 32.toBigDecimal(), date, "Обед на работе", 2, "RUB", "2026-02-14"),
            Finance(8, 19.toBigDecimal(), date, null, 2, "RUB", "2026-03-15"),
        ))
        val start = FinanceEntries(entries.categories + additions).start()
        assertEquals(listOf(8, 7, 6, 3, 2), start.recent.map { it.entry.id })
        assertEquals(listOf("2026-03-15", "2026-02-14", "2026-01-21"), start.days.keys.toList())
        assertEquals(listOf("RUB", "EUR"), start.days.getValue("2026-02-14").map { it.entry.currency })
        assertTrue(start.recent.last().category.archived)
    }

    @Test fun repeatedWordsComeFirstAndEverySuggestionFindsAnActualComment() = runTest {
        val notes = listOf("Съемка заказа", "Кофе с собой", "такси до школы", "СЪЁМКА", "👋 Обед в студии",
            "12", "  ", null, "а я", "1234567890", "Покупкадлядлинногокомментария")
        val ledger = ledgerWithNotes(notes)
        val start = ledger.start()
        assertEquals(listOf("СЪЁМКА", "Обед", "такси"), start.words)
        for (word in start.words) assertTrue(ledger.search(word).count(null) > 0)
        assertEquals(2, ledger.search("  съемка  ").count(null))
        assertEquals(2, ledger.search("съём").count(null))
        assertEquals("СЪЁМКА", ledger.search("съемка").byCurrency.values.single().values.single().first().entry.info)
    }

    @Test fun emptyBookAndEntriesWithoutTextOfferNoInventedWords() = runTest {
        val empty = FinanceEntries(emptyList()).start()
        assertTrue(empty.recent.isEmpty() && empty.words.isEmpty())
        val start = ledgerWithNotes(listOf(null, "", "   ", "12.12.2026")).start()
        assertTrue(start.words.isEmpty())
        assertEquals(4, start.recent.size)
    }

    @Test fun suggestionsUseRecentCommentsAndSearchStillFindsTheWholeBook() = runTest {
        val ledger = ledgerWithNotes(List(51) { "История" } + List(50) { "Новый заказ" } + List(70) { null })
        val start = ledger.start()
        assertEquals(listOf("Новый"), start.words)
        assertTrue(start.recent.all { it.entry.info == null })
        assertEquals(51, ledger.search("История").count(null))
    }

    private fun ledgerWithNotes(notes: List<String?>): FinanceEntries {
        val group = FinanceCategoryWithFinances(entries.categories.first().financeCategory, financeList =
            notes.mapIndexedTo(mutableListOf()) { i, note ->
                Finance(i + 1, 1.toBigDecimal(), date, note, 1, "RUB", "2026-03-04")
            })
        return FinanceEntries(listOf(group))
    }

    @Test fun blankQueriesReturnNothingAndPunctuationIsLiteral() = runTest {
        assertTrue(entries.search(" \t ").byCurrency.isEmpty())
        assertTrue(entries.search("Ремонт").byCurrency.isEmpty())
        assertEquals(listOf("USD"), entries.search("%").currencies)
    }
}
