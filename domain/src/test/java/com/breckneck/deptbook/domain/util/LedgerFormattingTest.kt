package com.breckneck.deptbook.domain.util

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LedgerFormattingTest {
    @Test fun `reused date formats recover after invalid input and follow language changes`() {
        val leapDay = "2024-02-29"
        val date = Date(LedgerDate.pickerMillis(leapDay))
        for (locale in listOf(Locale.US, Locale.GERMANY, Locale.US)) {
            val expected = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(date)
            assertNull(LedgerDate.canonical("2023-02-29"))
            assertEquals("2024-13-50", LedgerDate.display("2024-13-50", locale))
            assertEquals(expected, LedgerDate.display(leapDay, locale))
            assertEquals(expected, LedgerDate.display("2024.02.29", locale))
        }
    }

    @Test fun `changing minor units resets both digit limits on the same thread`() {
        val amount = "1234.5".toBigDecimal()
        repeat(2) {
            assertEquals("1,234.500", MoneyDisplay.format(amount, "KWD", Locale.US))
            assertEquals("1,234", MoneyDisplay.format(1234.toBigDecimal(), "JPY", Locale.US))
            assertEquals("1,234.50", MoneyDisplay.format(amount, "USD", Locale.US))
            assertEquals("1.234,50", MoneyDisplay.format(amount, "EUR", Locale.GERMANY))
        }
    }
}
