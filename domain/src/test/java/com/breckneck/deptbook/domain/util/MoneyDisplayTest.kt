package com.breckneck.deptbook.domain.util

import java.text.Bidi
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MoneyDisplayTest {
    @Test fun `groups digits by numbering system and writing direction`() {
        val amount = "123456789.12".toBigDecimal()
        val examples = mapOf(
            "ar-EG" to "١٢٣٬٤٥٦٬٧٨٩٫١٢",
            "ar-EG-u-nu-latn" to "123\u202F456\u202F789.12",
            "en-US-u-nu-arab" to "١٢٣٬٤٥٦٬٧٨٩٫١٢",
            "en-US-u-nu-arabext" to "۱۲۳٬۴۵۶٬۷۸۹٫۱۲",
            "hi-IN-u-nu-arab" to "١٢٬٣٤٬٥٦٬٧٨٩٫١٢",
            "hi-IN" to "12 34 56 789.12",
        )
        for ((tag, expected) in examples) {
            val locale = Locale.forLanguageTag(tag)
            assertEquals(expected, MoneyDisplay.format(amount, "USD", locale), tag)
            assertEquals(expected, MoneyDisplay.formatExact(amount, "USD", locale), tag)
        }
    }

    @Test fun `Arabic cards and statements keep all digit groups in one left to right run`() {
        for (tag in listOf("ar-EG-u-nu-latn", "ar-MA-u-nu-latn", "ar-EG-u-nu-arab")) {
            val locale = Locale.forLanguageTag(tag)
            val whole = MoneyDisplay.format(6240.toBigDecimal(), "AED", locale)
            val signed = MoneyDisplay.formatExact("-1242456.325".toBigDecimal(), "USD", locale)
            assertTrue('-' in signed)
            for (line in listOf("$whole\u00A0د.إ.", "+$whole\u00A0$", "المتبقي $signed USD")) {
                val bidi = Bidi(line, Bidi.DIRECTION_RIGHT_TO_LEFT)
                val first = line.indexOfFirst(Char::isDigit)
                val last = line.indexOfLast(Char::isDigit)
                // A plain space becomes an odd-level RTL run between otherwise LTR digits.
                val levels = (first..last).map { bidi.getLevelAt(it) }
                assertTrue(levels.distinct().size == 1 && levels.first() % 2 == 0, "$tag $line $levels")
            }
        }
    }

    @Test fun `displays kopecks and cents with two digits`() {
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("10,50", MoneyDisplay.format("10.5".toBigDecimal(), "RUB", russian))
        assertEquals("-1 010,05", MoneyDisplay.format("-1010.05".toBigDecimal(), "RUB", russian))
        assertEquals("10.50", MoneyDisplay.format("10.5".toBigDecimal(), "EUR", Locale.US))
    }

    @Test fun `uses the minor units of the currency`() {
        assertEquals("10", MoneyDisplay.format("10".toBigDecimal(), "JPY", Locale.US))
        assertEquals("10.500", MoneyDisplay.format("10.5".toBigDecimal(), "KWD", Locale.US))
        assertEquals("10.5000", MoneyDisplay.format("10.5".toBigDecimal(), "CLF", Locale.US))
    }

    @Test fun `omits minor units when the displayed amount is whole`() {
        assertEquals("10", MoneyDisplay.format("10".toBigDecimal(), "EUR", Locale.US))
        assertEquals("-1 000", MoneyDisplay.format("-1000.000".toBigDecimal(), "KWD", Locale.US))
        assertEquals("0", MoneyDisplay.format("0.00".toBigDecimal(), "RUB", Locale.US))
        assertEquals("11", MoneyDisplay.format("10.999".toBigDecimal(), "EUR", Locale.US))
        assertEquals("10", DecimalInput.format("10.00".toBigDecimal(), Locale.US, "RUB"))
    }

    @Test fun `exact ledger labels preserve extra precision and the usual currency formatting`() {
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("0,00001", MoneyDisplay.formatExact("0.000010".toBigDecimal(), "RUB", russian))
        assertEquals("-1 000,00001", MoneyDisplay.formatExact("-1000.00001".toBigDecimal(), "RUB", russian))
        assertEquals("10.015", MoneyDisplay.formatExact("10.015".toBigDecimal(), "JPY", Locale.US))
        assertEquals("10.500", MoneyDisplay.formatExact("10.5".toBigDecimal(), "KWD", Locale.US))
        assertEquals("10,50", MoneyDisplay.formatExact("10.5".toBigDecimal(), "RUB", russian))
        assertEquals("10", MoneyDisplay.formatExact("10.00".toBigDecimal(), "EUR", Locale.US))
    }

    @Test fun `padding input does not change a precise stored amount`() {
        val russian = Locale.forLanguageTag("ru-RU")
        val precise = "10.5123".toBigDecimal()
        assertEquals("10,51", MoneyDisplay.format(precise, "RUB", russian))
        assertEquals("10,50", DecimalInput.format("10.5".toBigDecimal(), russian, "RUB"))
        assertEquals("10,5123", DecimalInput.format(precise, russian, "RUB"))
        assertEquals(precise, DecimalInput.parse(DecimalInput.format(precise, russian, "RUB"), "RUB", previous = precise))
    }
}
