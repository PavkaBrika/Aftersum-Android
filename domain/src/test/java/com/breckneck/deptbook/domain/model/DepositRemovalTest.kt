package com.breckneck.deptbook.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Date

class DepositRemovalTest {
    private val initial = GoalDeposit(1, 300.toBigDecimal(), Date(1), 7, isInitial = true)
    private val deposit = GoalDeposit(2, "425.50".toBigDecimal(), Date(2), 7)
    private val withdrawal = GoalDeposit(3, (-300).toBigDecimal(), Date(2), 7)

    @Test fun onlyAnExistingTopUpCanBeRemoved() {
        val history = listOf(initial, deposit, withdrawal)
        for (invalid in listOf(initial, withdrawal, deposit.copy(id = 4), deposit.copy(goalId = 8))) {
            assertNull(DepositRemoval.preview(invalid, "RUB", BigDecimal.ZERO, history))
        }
        val preview = DepositRemoval.preview(deposit, "RUB", BigDecimal.ZERO, history)
        assertEquals(BigDecimal.ZERO, preview?.balanceAfter)
    }

    @Test fun aLaterDepositCannotCoverAnEarlierShortfallEvenAtTheSameTimestamp() {
        val history = listOf(deposit.copy(id = 4), withdrawal, deposit, initial)
        assertNull(DepositRemoval.preview(deposit, "RUB", "-0.01".toBigDecimal(), history))
        val preview = DepositRemoval.preview(history.first(), "RUB", "-0.01".toBigDecimal(), history)
        assertEquals("425.49".toBigDecimal(), preview?.balanceAfter)
    }
}
