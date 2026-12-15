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
    private val history = listOf(initial, deposit, withdrawal)

    private fun preview(id: Int?, rows: List<GoalDeposit> = history, opening: BigDecimal = BigDecimal.ZERO) =
        DepositRemoval.preview(7, id, "RUB", opening, rows)

    @Test fun removingAnyMovementReversesOnlyItsSignedAmount() {
        assertEquals("125.50".toBigDecimal(), preview(initial.id)?.balanceAfter)
        assertEquals(0, checkNotNull(preview(deposit.id)).balanceAfter.signum())
        assertEquals("725.50".toBigDecimal(), preview(withdrawal.id)?.balanceAfter)
        assertEquals((-300).toBigDecimal(), preview(initial.id, listOf(initial, withdrawal))?.balanceAfter)
    }

    @Test fun deletingLegacyAdjustmentKeepsAllMovements() {
        val removal = checkNotNull(preview(null, opening = "-0.01".toBigDecimal()))
        assertNull(removal.deposit)
        assertEquals(BigDecimal.ZERO, removal.openingAfter)
        assertEquals("425.50".toBigDecimal(), removal.balanceAfter)
    }

    @Test fun missingAmbiguousAndForeignRowsCannotBeSelected() {
        assertNull(preview(null))
        assertNull(preview(4))
        assertNull(preview(deposit.id, history + deposit))
        assertNull(preview(initial.id, history + withdrawal.copy(goalId = 8)))
    }
}
