package com.breckneck.debtbook.core.ui.components

import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WaveOneInputTest {
    @Test fun pastedAmountsRequireCompleteGroups() {
        val india = Locale.forLanguageTag("hi-IN")
        for (space in listOf(" ", "\u00A0", "\u202F")) {
            assertEquals("1234567,50", ungroupAmount("1 234 567,50".replace(" ", space), Locale.FRANCE).toString())
            assertEquals("1234567.50", ungroupAmount("12 34 567.50".replace(" ", space), india).toString())
        }
        assertEquals("1234567.50", ungroupAmount("12,34,567.50", india).toString())
        for (bad in listOf("12 34", "12,34,56", "1,234", "12 345 67", "12,34,567x")) {
            assertEquals(bad, ungroupAmount(bad, india).toString())
        }
        assertEquals("12 34 567", ungroupAmount("12 34 567", Locale.FRANCE).toString())
    }

    @Test fun devanagariDigitsWorkWithBothIndianGroupingStyles() {
        val india = Locale.forLanguageTag("hi-IN-u-nu-deva")
        assertEquals("123", ungroupAmount("१२३", india))
        assertEquals("1234567.50", ungroupAmount("१२,३४,५६७.५०", india))
        assertEquals("1234567,50", ungroupAmount("१२ ३४ ५६७,५०", india))
        assertEquals("12 34", ungroupAmount("१२ ३४", india))
    }

    @Test fun arabicDisplayWithWesternDigitsCanBePastedBackIntoTheAmountField() {
        val locale = Locale.forLanguageTag("ar-EG-u-nu-latn")
        val amount = "6240.75".toBigDecimal()
        val display = MoneyDisplay.format(amount, "AED", locale)
        assertEquals("6\u202F240.75", display)
        assertEquals(amount, DecimalInput.parse(ungroupAmount(display, locale), "AED"))
        assertEquals("6\u202F24", ungroupAmount("6\u202F24", locale))
    }

    @Test fun indianGroupingAlsoSupportsArabicDigitsWithoutMixingSeparators() {
        val india = Locale.forLanguageTag("hi-IN-u-nu-arab")
        assertEquals("1234567.50", ungroupAmount("١٢٬٣٤٬٥٦٧٫٥٠", india))
        assertEquals("12٬34,567.50", ungroupAmount("١٢٬٣٤,٥٦٧٫٥٠", india))
    }

    @Test fun currencySearchHandlesDottedAndDotlessI() {
        for (letter in "Iİıi") assertEquals("i", letter.toString().normalizeCurrencySearch())
    }
}
