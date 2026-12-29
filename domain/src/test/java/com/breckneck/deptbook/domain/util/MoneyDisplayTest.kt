package com.breckneck.deptbook.domain.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

class MoneyDisplayTest {
    @Test fun currencyPrefixAndPrecisionSurviveSwitchingToCodes() {
        val amount = "9007199254740993.12345".toBigDecimal()
        val digits = "9,007,199,254,740,993.12345"
        repeat(2) {
            val label = MoneyDisplay.symbolLabel(amount, "CAD", Locale.US, exact = true)
            assertEquals("CA\$$digits", label.text)
            assertEquals(label.text.length, label.suffixStart)
            assertEquals("CAD\u00a0$digits", MoneyDisplay.withCode(amount, "CAD", Locale.US))
        }
        assertEquals("OLD\u00a0$digits", MoneyDisplay.withCode(amount, "OLD", Locale.US))
    }

    @Test fun currencySuffixDoesNotSplitGroupedDigitsOrPrefixes() {
        val rubles = MoneyDisplay.symbolLabel("3529.76".toBigDecimal(), "RUB", Locale.forLanguageTag("ru-RU"), signed = true)
        assertEquals("+3\u00a0529,76", rubles.text.take(rubles.suffixStart))
        assertEquals("\u00a0₽", rubles.text.drop(rubles.suffixStart))
        for (tag in listOf("en-US", "nl-NL", "hi-IN")) {
            val label = MoneyDisplay.symbolLabel((-1234567).toBigDecimal(), "USD", Locale.forLanguageTag(tag))
            assertEquals(label.text.length, label.suffixStart, tag)
        }
    }

    @Test fun `groups Arabic digits by numbering system and uses regional separators`() {
        val amount = "123456789.12".toBigDecimal()
        val examples = mapOf(
            "ar-EG" to "١٢٣٬٤٥٦٬٧٨٩٫١٢",
            "ar-EG-u-nu-latn" to "123,456,789.12",
            "en-US-u-nu-arab" to "١٢٣٬٤٥٦٬٧٨٩٫١٢",
            "en-US-u-nu-arabext" to "۱۲۳٬۴۵۶٬۷۸۹٫۱۲",
            "hi-IN-u-nu-arab" to "١٢٬٣٤٬٥٦٬٧٨٩٫١٢",
            "hi-IN" to "12,34,56,789.12",
        )
        for ((tag, expected) in examples) {
            val locale = Locale.forLanguageTag(tag)
            assertEquals(expected, MoneyDisplay.format(amount, "USD", locale), tag)
            assertEquals(expected, MoneyDisplay.formatExact(amount, "USD", locale), tag)
        }
    }

    @Test fun `displays kopecks and cents with two digits`() {
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("10,50", MoneyDisplay.format("10.5".toBigDecimal(), "RUB", russian))
        assertEquals("-1\u00a0010,05", MoneyDisplay.format("-1010.05".toBigDecimal(), "RUB", russian))
        assertEquals("10.50", MoneyDisplay.format("10.5".toBigDecimal(), "EUR", Locale.US))
    }

    @Test fun `uses the minor units of the currency`() {
        assertEquals("10", MoneyDisplay.format("10".toBigDecimal(), "JPY", Locale.US))
        assertEquals("10.500", MoneyDisplay.format("10.5".toBigDecimal(), "KWD", Locale.US))
        assertEquals("10.5000", MoneyDisplay.format("10.5".toBigDecimal(), "CLF", Locale.US))
    }

    @Test fun `omits minor units when the displayed amount is whole`() {
        assertEquals("10", MoneyDisplay.format("10".toBigDecimal(), "EUR", Locale.US))
        assertEquals("-1,000", MoneyDisplay.format("-1000.000".toBigDecimal(), "KWD", Locale.US))
        assertEquals("0", MoneyDisplay.format("0.00".toBigDecimal(), "RUB", Locale.US))
        assertEquals("11", MoneyDisplay.format("10.999".toBigDecimal(), "EUR", Locale.US))
        assertEquals("10", DecimalInput.format("10.00".toBigDecimal(), Locale.US, "RUB"))
    }

    @Test fun `exact ledger labels preserve extra precision and the usual currency formatting`() {
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("0,00001", MoneyDisplay.formatExact("0.000010".toBigDecimal(), "RUB", russian))
        assertEquals("-1\u00a0000,00001", MoneyDisplay.formatExact("-1000.00001".toBigDecimal(), "RUB", russian))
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
        val draft = DecimalInput.format(precise, russian, "RUB")
        for (region in listOf(russian, Locale.US, Locale.GERMANY)) {
            assertEquals(precise, DecimalInput.parse(draft, "RUB", previous = precise, locale = region))
        }
    }

    @Test fun regionalCurrencyAndSigns() {
        val examples = listOf(
            Triple("en-US", "USD", "$1,216.52"),
            Triple("ru-RU", "RUB", "1 216,52 ₽"),
            Triple("de-DE", "EUR", "1.216,52 €"),
            Triple("fr-FR", "EUR", "1 216,52 €"),
            Triple("nl-NL", "EUR", "€ 1.216,52"),
            Triple("pt-BR", "BRL", "R$ 1.216,52"),
            Triple("hi-IN", "INR", "₹12,34,567.50"),
            Triple("ja-JP", "JPY", "￥1,216"),
        )
        repeat(2) {
            for ((tag, code, expected) in examples) {
                val amount = when (code) {
                    "JPY" -> "1216"
                    "INR" -> "1234567.5"
                    else -> "1216.52"
                }
                val label = MoneyDisplay.withSymbol(amount.toBigDecimal(), code, Locale.forLanguageTag(tag))
                assertEquals(expected, label.replace('\u202f', ' ').replace('\u00a0', ' '), tag)
            }
        }
        fun signed(value: String, code: String = "USD") =
            MoneyDisplay.withSymbol(value.toBigDecimal(), code, Locale.US, signed = true)
        assertEquals("+$1,216", signed("1216"))
        assertEquals("-$18", signed("-18"))
        assertEquals("$0", signed("0.00"))
        assertEquals("$0.00001", MoneyDisplay.withSymbol("0.00001".toBigDecimal(), "USD", Locale.US, exact = true))
        assertTrue(signed("10.5", "CLF").endsWith("10.5000"))
        assertTrue(signed("10.5", "KWD").endsWith("10.500"))
        assertTrue(signed("10", "CAD") != signed("10"))
        assertTrue("OLD" in signed("10", "OLD"))
        assertTrue("USD" in MoneyDisplay.withCode("1.5".toBigDecimal(), "USD", Locale.US))
    }

    @Test fun arabicBidiKeepsGroupsTogether() {
        for (tag in listOf("ar-EG-u-nu-latn", "ar-MA-u-nu-latn", "ar-EG-u-nu-arab")) {
            val locale = Locale.forLanguageTag(tag)
            val amount = "-1242456.325".toBigDecimal()
            val whole = MoneyDisplay.withSymbol(6240.toBigDecimal(), "AED", locale, signed = true)
            val signed = MoneyDisplay.withSymbol(amount, "AED", locale, exact = true)
            val statement = MoneyDisplay.withCode(amount, "USD", locale)
            assertTrue('-' in signed)
            for (line in listOf(whole, "المتبقي $signed", "المتبقي $statement")) {
                val bidi = java.text.Bidi(line, java.text.Bidi.DIRECTION_RIGHT_TO_LEFT)
                val levels = (line.indexOfFirst(Char::isDigit)..line.indexOfLast(Char::isDigit)).map(bidi::getLevelAt)
                assertTrue(levels.distinct().size == 1 && levels.first() % 2 == 0, "$tag $line $levels")
            }
        }
    }
}
