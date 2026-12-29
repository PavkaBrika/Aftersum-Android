package com.breckneck.deptbook.domain.util

import java.util.Locale
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class LocalizedAmountTest {
    @Test fun arabicInputRoundTripsWithoutChangingStoredPrecision() {
        val locale = Locale.forLanguageTag("ar-EG")
        for (input in listOf("١٢٣٤٫٥٠", "١٬٢٣٤٫٥٠", "1234.50", "۱٬۲۳۴٫۵۰")) {
            assertNotNull(DecimalInput.parse(input))
            val value = requireNotNull(DecimalInput.parse(input))
            assertEquals("1234.5", MoneyPolicy.stored(value))
            val reopened = DecimalInput.format(value, locale, "USD")
            assertEquals(value, DecimalInput.parse(reopened))
            assertEquals("1234.51".toBigDecimal(), DecimalInput.parse(reopened.dropLast(1) + "١"))
        }
        for (bad in listOf("١٬٢٣", "١٬٢٣٤٬٥", "١٫٢٣.٤", "١٬٢٣٤,٥٠", "١,٢٣٤", "١٢٫٣٤٥")) {
            assertNull(DecimalInput.parse(bad, locale = locale), bad)
        }
        assertNull(DecimalInput.parse("١٫٥", "JPY"))
        assertEquals("1.5".toBigDecimal(), DecimalInput.parse("١٫٥", "KRW"))
        assertEquals("1.234".toBigDecimal(), DecimalInput.parse("١٫٢٣٤", "KWD"))
        assertNull(MoneyPolicy.parse("١٢٣٤٫٥٠"))
    }

    @Test fun deletingFractionAfterCurrencyChangeComparesNormalizedAmounts() {
        assertEquals("12.", DecimalInput.normalize("١٢٫"))
        assertNull(DecimalInput.parse("12.3", "JPY"))
        assertNull(DecimalInput.parse("١٢٫", "JPY"))
        assertNull(DecimalInput.parse("12.4", "JPY"))
        assertNull(DecimalInput.parse("12.34", "JPY"))
        assertEquals("12", DecimalInput.parse("١٢", "JPY")?.toPlainString())
    }

    @Test fun languageChangesPreserveBalancesAndCurrency() {
        for (tag in "ar-EG zh-TW ja-JP ko-KR nl-NL sv-SE nb-NO no-NO da-DK fi-FI cs-CZ".split(" ")) {
            val locale = Locale.forLanguageTag(tag)
            fun read(amount: Int) = requireNotNull(DecimalInput.parse(DecimalInput.format(amount.toBigDecimal(), locale, "USD")))
            val savings = read(200) + read(100) - read(40)
            assertEquals("260", MoneyPolicy.stored(savings))
            assertEquals("740", MoneyPolicy.stored(read(1000) - savings))
            assertEquals("375", MoneyPolicy.stored(read(500) - read(125)))
            assertEquals("70", MoneyPolicy.stored(read(100) - read(30)))
            assertEquals("-70", MoneyPolicy.stored(-read(100) + read(30)))
        }
    }
}
