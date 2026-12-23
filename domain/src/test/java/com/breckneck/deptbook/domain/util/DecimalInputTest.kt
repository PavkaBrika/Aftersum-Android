package com.breckneck.deptbook.domain.util

import java.math.BigDecimal

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Locale

class DecimalInputTest {
    @Test fun localizedFormattingPreservesExactAmountsAndStorage() {
        val exact = BigDecimal("123456789012345678.25")
        for (tag in "es-MX es-ES pt-BR pt-PT tr-TR kk-KZ uk-UA pl-PL it-IT id-ID hi-IN vi-VN ja-JP ko-KR nl-NL sv-SE nb-NO no-NO da-DK fi-FI cs-CZ ar-EG zh-TW".split(" ")) {
            val locale = Locale.forLanguageTag(tag)
            val text = DecimalInput.format(exact, locale, "USD")
            assertEquals(exact, DecimalInput.parse(text), tag)
            assertEquals("123456789012345678.25", MoneyPolicy.stored(exact))
        }
        val india = Locale.forLanguageTag("hi-IN")
        assertEquals("-1 23 45 678.25", MoneyDisplay.format(BigDecimal("-12345678.25"), "INR", india))
        assertEquals("12 345", MoneyDisplay.formatExact(BigDecimal("12345"), "INR", india))
        val vietnam = Locale.forLanguageTag("vi-VN")
        assertEquals("1 200 000", MoneyDisplay.format(BigDecimal("1200000"), "VND", vietnam))
        assertEquals("1 200 000,25", MoneyDisplay.format(BigDecimal("1200000.25"), "VND", vietnam))
    }

    @Test fun devanagariInputPreservesPrecisionAndDoesNotChangeCsvSyntax() {
        assertTrue(DecimalInput.isEditable("१२३.४५", "INR"))
        assertEquals(BigDecimal("123.45"), DecimalInput.parse("१२३.४५", "INR"))
        assertNull(DecimalInput.parse("१२३.४५६", "INR"))
        assertNull(DecimalInput.parse("१२३x", "INR"))
        assertNull(MoneyPolicy.parse("१२३.४५", "INR"))
    }

    @Test fun `currency changes allow deleting excess decimals without allowing new ones`() {
        assertTrue(DecimalInput.exceedsPrecision("9,25", "JPY"))
        assertTrue(DecimalInput.isEditable("9,2", "JPY", previous = "9,25"))
        assertTrue(DecimalInput.exceedsPrecision("9,2", "JPY"))
        assertFalse(DecimalInput.isEditable("9,25", "JPY", previous = "9,2"))
        assertFalse(DecimalInput.isEditable("9,3", "JPY", previous = "9,25"))
        assertNull(DecimalInput.parse("9,2", "JPY"))
        assertFalse(DecimalInput.exceedsPrecision("9.00", "JPY"))
        assertFalse(DecimalInput.exceedsPrecision("9.125", "KWD"))
        assertTrue(DecimalInput.exceedsPrecision("9.125", "USD"))
        assertFalse(DecimalInput.exceedsPrecision("9,", "USD"))
    }

    @Test fun `decimal dot and comma consume the entire amount`() {
        for (input in listOf("12.34", "12,34", " 12,34 ")) {
            assertEquals(0, ("12.34".toBigDecimal().stripTrailingZeros()).compareTo(DecimalInput.parse(input)!!))
        }
        assertEquals(0, (-"12.34".toBigDecimal().stripTrailingZeros()).compareTo(DecimalInput.parse("-12,34")!!))
        for (invalid in listOf("12,34x", "12.34x", "1,234", "1.234,56", "1,234.56", "1 234", "1\u00a0234", "1e3", "NaN", "Infinity", "12,", ".", "", "--12", "9".repeat(400))) {
            assertNull(DecimalInput.parse(invalid), invalid)
        }
    }

    @Test fun `editing existing amounts round trips in all release locales without grouping`() {
        for (locale in listOf(Locale.US, Locale.UK, Locale.GERMANY, Locale.FRANCE, Locale.forLanguageTag("ru-RU"))) {
            for (value in listOf("0.0".toBigDecimal().stripTrailingZeros(), "12.34".toBigDecimal().stripTrailingZeros(), -"12.34".toBigDecimal().stripTrailingZeros(), "1234567.89".toBigDecimal().stripTrailingZeros())) {
                assertEquals(value, DecimalInput.parse(DecimalInput.format(value, locale)), locale.toString())
            }
        }
    }

    @Test fun `partial input allowed while typing but not on save`() {
        assertTrue(DecimalInput.isEditable("12,"))
        assertNull(DecimalInput.parse("12,"))
        assertFalse(DecimalInput.isEditable("12,345"))
        assertFalse(DecimalInput.isEditable("1,2.3"))
    }
}
