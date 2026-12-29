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
        assertEquals("-1,23,45,678.25", MoneyDisplay.format(BigDecimal("-12345678.25"), "INR", india))
        assertEquals("12,345", MoneyDisplay.formatExact(BigDecimal("12345"), "INR", india))
        val vietnam = Locale.forLanguageTag("vi-VN")
        assertEquals("1.200.000", MoneyDisplay.format(BigDecimal("1200000"), "VND", vietnam))
        assertEquals("1.200.000,25", MoneyDisplay.format(BigDecimal("1200000.25"), "VND", vietnam))
    }

    @Test fun devanagariInputPreservesPrecisionAndDoesNotChangeCsvSyntax() {
        assertEquals("123.45", DecimalInput.normalize("१२३.४५"))
        assertEquals(BigDecimal("123.45"), DecimalInput.parse("१२३.४५", "INR"))
        assertNull(DecimalInput.parse("१२३.४५६", "INR", locale = Locale.US))
        assertNull(DecimalInput.parse("१२३x", "INR"))
        assertNull(MoneyPolicy.parse("१२३.४५", "INR"))
    }

    @Test fun `currency changes allow deleting excess decimals without allowing new ones`() {
        assertTrue(DecimalInput.exceedsPrecision("9,25", "JPY"))
        assertTrue(DecimalInput.exceedsPrecision("9,2", "JPY"))
        assertNull(DecimalInput.parse("9,25", "JPY"))
        assertNull(DecimalInput.parse("9,3", "JPY"))
        assertTrue(DecimalInput.exceedsPrecision("9.00", "JPY"))
        assertFalse(DecimalInput.exceedsPrecision("9.125", "KWD"))
        assertTrue(DecimalInput.exceedsPrecision("9.125", "USD", Locale.US))
        assertFalse(DecimalInput.exceedsPrecision("9,", "USD"))
    }

    @Test fun `decimal dot and comma consume the entire amount`() {
        for (input in listOf("12.34", "12,34", " 12,34 ")) {
            assertEquals(0, ("12.34".toBigDecimal().stripTrailingZeros()).compareTo(DecimalInput.parse(input)!!))
        }
        assertEquals(0, (-"12.34".toBigDecimal().stripTrailingZeros()).compareTo(DecimalInput.parse("-12,34")!!))
        for (invalid in listOf("12,34x", "12.34x", "1e3", "NaN", "Infinity", "12,", ".", "", "--12", "9".repeat(400))) {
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
        assertEquals("12,", DecimalInput.normalize("12,"))
        assertNull(DecimalInput.parse("12,"))
        assertEquals("12345", DecimalInput.parse("12,345", locale = Locale.US)?.toPlainString())
        assertNull(DecimalInput.parse("1,2.3"))
    }

    @Test fun groupsAndFractionsAreResolvedBeforeTrimmingZeros() {
        fun read(text: String, code: String = "USD", locale: Locale = Locale.US) =
            DecimalInput.parse(text, code, locale = locale)?.toPlainString()
        assertEquals("1250", read("1,250"))
        assertEquals("1216.52", read("1,216.52"))
        assertEquals("1216.52", read("1.216,52", "EUR", Locale.GERMANY))
        assertEquals("1234567.5", read("१२,३४,५६७.५०", "INR", Locale.forLanguageTag("hi-IN")))
        assertNull(read("1,250", "KWD"))
        assertEquals("1.25", read("1.250", "KWD"))
        assertEquals("1.25", read("1,25"))
        assertEquals("999999999999999999", read("999,999,999,999,999,999"))
        for (bad in listOf("1.250", "12 34", "1,23,4", "1,216.52x", "1.216,52", "9".repeat(19))) {
            assertNull(read(bad), bad)
        }
        assertNull(read("10.0", "JPY"))
        assertNull(read("1,000.000", "USD"))
        assertEquals("0.00001".toBigDecimal(), DecimalInput.parse("0.00001", "USD", "0.00001".toBigDecimal(), Locale.US))
    }

    @Test fun changingRegionsCannotMultiplyAnExactLegacyDraftByAThousand() {
        val old = BigDecimal("1.234")
        for ((from, to) in listOf(Locale.GERMANY to Locale.US, Locale.US to Locale.GERMANY)) {
            val draft = DecimalInput.format(old, from, "USD")
            assertEquals(old, DecimalInput.parse(draft, "USD", old, from))
            val changed = DecimalInput.resolve(draft, "USD", old, to)
            assertTrue(changed.ambiguous)
            assertNull(changed.amount)
            assertTrue(DecimalInput.resolve(draft, "USD", BigDecimal.TEN, to, alternate = old).ambiguous)
            assertEquals(old, DecimalInput.parse(DecimalInput.format(old, to), "USD", old, to))
            assertEquals("1234", DecimalInput.parse("1234", "USD", old, to)?.toPlainString())
            assertEquals("1234", DecimalInput.parse(draft, "USD", BigDecimal.ONE, to)?.toPlainString())
        }
        assertEquals("1250", DecimalInput.parse("1,250", "USD", BigDecimal("1.25"), Locale.US)?.toPlainString())
    }
}
