package com.breckneck.debtbook.finance.csv

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FinanceCsvTest {
    @Test fun templateIncludesTheDefaultCurrencyAndASecondCurrency() {
        for ((currency, expected) in mapOf(
            "VND" to listOf("VND", "USD"),
            "JPY" to listOf("JPY", "USD"),
            "USD" to listOf("USD", "EUR"),
            "QZZ" to listOf("USD", "EUR"),
        )) {
            val csv = parseFinanceCsv(financeCsvTemplate(currency))
            assertTrue(csv.errors.isEmpty(), "Template for $currency must be importable")
            assertEquals(expected, csv.operations.map { it.currency }.distinct())
        }
    }

    @Test fun preservesDuplicateRowsAndQuotedComments() {
        val csv = parseFinanceCsv(
            "\uFEFFdate,amount,currency,category,comment\r\n" +
                "2026-10-01,15000,RUB,Подработка\r\n" +
                "2026-10-31,-340,RUB,Кафе,\"Кофе, \"\"с собой\"\"\r\nза двоих\"\r\n" +
                "2026-10-31,-340,RUB,Кафе,\"Кофе, \"\"с собой\"\"\r\nза двоих\"\r\n"
        )
        assertTrue(csv.errors.isEmpty())
        assertEquals(listOf(2, 3, 5), csv.operations.map { it.line })
        assertEquals("Кофе, \"с собой\"\nза двоих", csv.operations[1].comment)
        assertEquals(csv.operations[1], csv.operations[2].copy(line = 3))
    }

    @Test fun reportsPhysicalRowNumbersForBadDatesAmountsCurrenciesAndQuoting() {
        val csv = parseFinanceCsv(
            """date,amount,currency,category
                |2026-10-01,-4,JPY,Food
                |2026-02-29,-2,JPY,Food
                |2026-10-02,-0.25,JPY,Food
                |2026-10-03,0,JPY,Food
                |2026-10-04,-2,EUR,Food
                |2026-10-05,-2,QZZ,Food
                |2026-10-06,-2,JPY,
                |2026-10-07,-2,JPY,foo"bar
                |2026-10-08,-2,JPY,"open
            """.trimMargin()
        )
        assertEquals(listOf("JPY", "EUR"), csv.operations.map { it.currency })
        assertEquals(
            listOf(
                CsvError(3, CsvProblem.DATE),
                CsvError(4, CsvProblem.AMOUNT),
                CsvError(5, CsvProblem.AMOUNT),
                CsvError(7, CsvProblem.CURRENCY),
                CsvError(8, CsvProblem.CATEGORY),
                CsvError(9, CsvProblem.CSV),
                CsvError(10, CsvProblem.CSV),
            ),
            csv.errors,
        )
    }

    @Test fun keepsCurrencyAndPrecisionForEachRow() {
        val csv = parseFinanceCsv(
            """date,amount,currency,category
                |2026-10-01,-4,jpy,Food
                |2026-10-02,-2.75,EUR,Food
                |2026-10-03,-0.125,KWD,Food
            """.trimMargin()
        )
        assertTrue(csv.errors.isEmpty())
        assertEquals(listOf("JPY", "EUR", "KWD"), csv.operations.map { it.currency })
        assertEquals(listOf("-4", "-2.75", "-0.125"), csv.operations.map { it.amount.toPlainString() })
    }

    @Test fun detectsEmptyAndUnsupportedFiles() {
        assertEquals(listOf(CsvError(null, CsvProblem.EMPTY)), parseFinanceCsv("date,amount,currency,category\n").errors)
        assertEquals(listOf(CsvError(1, CsvProblem.HEADER)), parseFinanceCsv("day,amount,currency,category").errors)
    }
}
