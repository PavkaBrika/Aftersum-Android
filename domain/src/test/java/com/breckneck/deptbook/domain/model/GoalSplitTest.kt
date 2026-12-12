package com.breckneck.deptbook.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.Date

class GoalSplitTest {
    private val rule = GoalSplitRule(1, 2, 70)
    private fun goal(id: Int, remaining: String = "90000", currency: String = "RUB") =
        Goal(id, "Goal $id", remaining.toBigDecimal(), 0.toBigDecimal(), currency, null, Date(), null)

    @Test fun `fixed shares cap separately without silently moving the free money`() {
        val split = rule.preview(goal(1), goal(2, "9000"), 40000.toBigDecimal())
        assertEquals("28000", split.firstAmount.toPlainString())
        assertEquals("9000", split.secondAmount.toPlainString())
        assertEquals("3000", split.unallocated.toPlainString())
    }

    @Test fun `small contributions always conserve the amount in each currency`() {
        for ((currency, amount) in listOf("JPY" to "1", "EUR" to "1.01", "KWD" to "1.111", "CLF" to "0.0001")) {
            val split = rule.copy(firstPercent = 50).preview(
                goal(1, currency = currency), goal(2, currency = currency), amount.toBigDecimal(),
            )
            assertEquals(0, split.unallocated.signum())
            assertEquals(0, amount.toBigDecimal().compareTo(split.firstAmount + split.secondAmount))
            assert(split.firstAmount >= split.secondAmount)
        }
    }

    @Test fun `invalid pairs percentages or input are rejected`() {
        assertThrows(IllegalArgumentException::class.java) { GoalSplitRule(1, 1, 50) }
        assertThrows(IllegalArgumentException::class.java) { GoalSplitRule(1, 2, 100) }
        for (second in listOf(goal(2, "0"), goal(2, currency = "EUR"), goal(2).copy(archivedDay = "2026-11-01"))) {
            assertThrows(IllegalArgumentException::class.java) { rule.preview(goal(1), second, 100.toBigDecimal()) }
        }
        for (amount in listOf("-10", "0", "12.345")) {
            assertThrows(IllegalArgumentException::class.java) { rule.preview(goal(1), goal(2), amount.toBigDecimal()) }
        }
    }
}
