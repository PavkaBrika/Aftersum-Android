package com.breckneck.debtbook.debt.reminders

import org.junit.Assert.assertEquals
import org.junit.Test

class DebtDateInputFormatTest {
    private val us = DebtDateInputFormat("MM/dd/yyyy")
    private val years = 1900..2100

    @Test
    fun `validate the calendar day before applying bounds`() {
        assertEquals(DebtDateInputResult.Nonexistent, us.validate("02/29/2025", years, null, null))
        assertEquals(DebtDateInputResult.Nonexistent, us.validate("04/31/2025", years, null, null))
        assertEquals(DebtDateInputResult.Nonexistent, us.validate("13/01/2025", years, null, null))
        assertEquals(DebtDateInputResult.Day("2024-02-29"), us.validate("02/29/2024", years, null, null))
        assertEquals(DebtDateInputResult.OutOfRange, us.validate("03/01/2024", years, null, "2024-02-29"))
        assertEquals(DebtDateInputResult.OutOfRange, us.validate("02/28/2024", years, "2024-02-29", null))
        assertEquals(DebtDateInputResult.OutOfRange, us.validate("02/28/1899", years, null, null))
        assertEquals(DebtDateInputResult.Day("2024-02-29"), us.validate("02292024", years, "2024-02-29", "2024-02-29"))
    }

    @Test
    fun `keep locale order and distinguish incorrect format`() {
        val german = DebtDateInputFormat("d.M.yyyy")
        val yearFirst = DebtDateInputFormat("y/M/d")
        assertEquals("dd.MM.yyyy", german.pattern)
        assertEquals("29022024", german.digits("2024-02-29"))
        assertEquals(DebtDateInputResult.Day("2024-02-29"), german.validate("29.02.2024", years, null, null))
        assertEquals(DebtDateInputResult.Day("2024-02-29"), yearFirst.validate("2024/02/29", years, null, null))
        assertEquals(DebtDateInputResult.Day("2024-02-29"), us.validate("٠٢٢٩٢٠٢٤", years, null, null))
        assertEquals(DebtDateInputResult.Format, us.validate("02.29.2024", years, null, null))
        assertEquals(DebtDateInputResult.Format, us.validate("02/29/24", years, null, null))
        assertEquals(DebtDateInputResult.Format, us.validate("02/29/2024x", years, null, null))
        assertEquals(DebtDateInputResult.Incomplete, us.validate("02292", years, null, null))
    }
}
