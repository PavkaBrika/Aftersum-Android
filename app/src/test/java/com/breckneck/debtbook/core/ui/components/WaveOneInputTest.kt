package com.breckneck.debtbook.core.ui.components

import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WaveOneInputTest {
    private fun parsed(input: String, locale: Locale): String? =
        DecimalInput.parse(input, "USD", locale = locale)?.toPlainString()

    @Test fun pastedAmountsRequireCompleteGroups() {
        val india = Locale.forLanguageTag("hi-IN")
        for (space in listOf(" ", "\u00A0", "\u202F")) {
            assertEquals("1234567.5", parsed("1 234 567,50".replace(" ", space), Locale.FRANCE))
            assertEquals("1234567.5", parsed("12 34 567.50".replace(" ", space), india))
        }
        assertEquals("1234567.5", parsed("12,34,567.50", india))
        assertEquals("1234", parsed("1,234", india))
        assertEquals("1250", parsed("1,250", Locale.US))
        assertEquals("1216.52", parsed("1,216.52", Locale.US))
        assertEquals("1216.52", parsed("1.216,52", Locale.GERMANY))
        for (bad in listOf("12 34", "12,34,56", "12 345 67", "12,34,567x")) {
            assertNull(parsed(bad, india))
        }
        assertNull(parsed("12 34 567", Locale.FRANCE))
    }

    @Test fun devanagariDigitsWorkWithBothIndianGroupingStyles() {
        val india = Locale.forLanguageTag("hi-IN-u-nu-deva")
        assertEquals("123", parsed("१२३", india))
        assertEquals("1234567.5", parsed("१२,३४,५६७.५०", india))
        assertEquals("1234567.5", parsed("१२ ३४ ५६७,५०", india))
        assertNull(parsed("१२ ३४", india))
    }

    @Test fun arabicDisplayWithWesternDigitsCanBePastedBackIntoTheAmountField() {
        val locale = Locale.forLanguageTag("ar-EG-u-nu-latn")
        val amount = "6240.75".toBigDecimal()
        val display = MoneyDisplay.format(amount, "AED", locale)
        assertEquals("6,240.75", display)
        assertEquals(amount, DecimalInput.parse(display, "AED", locale = locale))
        assertEquals(amount, DecimalInput.parse("6\u202F240.75", "AED", locale = locale))
        assertNull(DecimalInput.parse("6\u202F24", "AED", locale = locale))
    }

    @Test fun indianGroupingAlsoSupportsArabicDigitsWithoutMixingSeparators() {
        val india = Locale.forLanguageTag("hi-IN-u-nu-arab")
        assertEquals("1234567.5", parsed("١٢٬٣٤٬٥٦٧٫٥٠", india))
        assertNull(parsed("١٢٬٣٤,٥٦٧٫٥٠", india))
    }

    @Test fun currencySearchHandlesDottedAndDotlessI() {
        for (letter in "Iİıi") assertEquals("i", letter.toString().normalizeCurrencySearch())
    }
}
