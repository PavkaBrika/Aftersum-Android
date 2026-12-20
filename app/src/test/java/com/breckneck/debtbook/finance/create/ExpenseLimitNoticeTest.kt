package com.breckneck.debtbook.finance.create

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class ExpenseLimitNoticeTest {
    @Test fun warningStartsAtTheFirstExcessMinorUnit() {
        val left = "1150.00".toBigDecimal()
        assertNull(limitWarning(left, null))
        assertNull(limitWarning(left, left))
        assertEquals(LimitWarning(BigDecimal.ZERO, "0.01".toBigDecimal()),
            limitWarning(left, "1150.01".toBigDecimal()))
        assertEquals("350.00".toBigDecimal(), limitWarning(left, 1500.toBigDecimal())?.projected)
    }

    @Test fun anExistingOverrunIsVisibleEvenBeforeTyping() {
        val left = (-160).toBigDecimal()
        assertEquals(LimitWarning(160.toBigDecimal(), 160.toBigDecimal()), limitWarning(left, null))
        assertEquals(LimitWarning(160.toBigDecimal(), 510.toBigDecimal()), limitWarning(left, 350.toBigDecimal()))
    }

    @Test fun aFullySpentLimitOnlyWarnsForAPositiveExpense() {
        assertNull(limitWarning(BigDecimal.ZERO, null))
        assertEquals(LimitWarning(BigDecimal.ZERO, BigDecimal.ONE), limitWarning(BigDecimal.ZERO, BigDecimal.ONE))
    }
}
