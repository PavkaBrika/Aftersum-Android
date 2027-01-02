package com.breckneck.deptbook.domain.bank

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BankNumbersTest {
    @Test fun numbers() {
        for ((raw, code, exact) in listOf(
            Triple("1 234,56 ₽", "RUB", "1234.56"), Triple("1.234,56 EUR", "EUR", "1234.56"),
            Triple("1,234.56", "USD", "1234.56"), Triple("1,23,456.78", "INR", "123456.78"),
            Triple("١٢٣٫٤٥", "USD", "123.45"), Triple("(150)", "JPY", "-150"),
            Triple("12.345", "KWD", "12.345"), Triple("R$ 23,12-", "BRL", "-23.12"),
            Triple("−$1.00", "USD", "-1"), Triple("1'200.5", "CHF", "1200.5")
        )) assertEquals(0, BigDecimal(exact).compareTo(parseBankAmount(raw, code)), raw)
        for (raw in listOf("150,34", "1,,23", "1 2", "abc123", "1.2.3", "1.234", "1.0-", "", "(+10)", "-10-"))
            assertNull(parseBankAmount(raw, "JPY"), raw)
        assertNull(parseBankAmount("1", "ZZZ"))
        assertNull(parseBankAmount("$10", "RUB"))
    }

    @Test fun calendar() {
        assertNull(parseBankDay("03/04/2026"))
        assertEquals("2026-04-03", parseBankDay("03/04/2026", DateOrder.DAY_FIRST))
        assertEquals("2026-03-04", parseBankDay("03/04/2026", DateOrder.MONTH_FIRST))
        assertEquals("2026-12-31", parseBankDay("2026-12-31T23:59:59-05:00"))
        assertEquals("2026-02-28", parseBankDay("28.02.2026 23:00"))
        assertNull(parseBankDay("2026-02-29"))
    }
}
