package com.breckneck.deptbook.domain.util

import com.breckneck.deptbook.domain.model.Goal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class MonthlyGoalContributionTest {
    @Test fun `insurance goal recalculates after a missed month and a recorded deposit`() {
        val insurance = goal(sum = "18000", saved = "6000", deadline = "2027-03-01")
        assertPlan(insurance, "2026-12-01", "2026-12-15", "4000", 3, "2027-02-15")
        assertPlan(insurance, "2027-01-01", "2027-01-15", "6000", 2, "2027-02-15")
        assertPlan(insurance.copy(savedSum = BigDecimal("12000")), "2027-01-15", "2027-02-15", "6000", 1)
    }

    @Test fun `short months clip the scheduled day without shifting later months`() {
        assertPlan(goal(deadline = "2027-02-28"), "2027-01-31", "2027-01-31", "50", 2, "2027-02-28")
        assertPlan(goal(deadline = "2028-02-28"), "2028-01-31", "2028-01-31", "100", 1)
        assertPlan(goal(deadline = "2028-02-29"), "2028-01-31", "2028-01-31", "50", 2, "2028-02-29")
        assertPlan(goal(deadline = "2028-03-30"), "2028-01-31", "2028-01-31", "50", 2, "2028-02-29")
        assertPlan(goal(deadline = "2028-03-31"), "2028-01-31", "2028-01-31", "33.34", 3, "2028-03-31")
    }

    @Test fun `amount rounds upward to the currency unit without losing decimal precision`() {
        assertPlan(goal(sum = "999999999999999999.99"), "2026-12-01", "2027-01-15", "500000000000000000.00", 2, "2027-02-15")
        assertPlan(goal(sum = "1", currency = "JPY"), "2026-12-01", "2027-01-15", "1", 2, "2027-02-15")
        assertPlan(goal(sum = "1.001", currency = "KWD"), "2026-12-01", "2027-01-15", "0.501", 2, "2027-02-15")
    }

    @Test fun `last available contribution uses the exact balance from a legacy goal`() {
        val original = goal(sum = "100.001", saved = "10", deadline = "2027-03-01")
        val legacy = original.copy(goalDay = null, goalDate = LedgerDate.localDate("2027-03-01"))
        assertPlan(legacy, "2027-02-28", "2027-03-01", "90.001", 1)
    }

    @Test fun `a goal needs an outstanding balance and a future deadline`() {
        assertNull(MonthlyGoalContribution.forGoal(goal(saved = "101"), "2026-12-01"))
        assertNull(MonthlyGoalContribution.forGoal(goal(saved = "100"), "2026-12-01"))
        assertNull(MonthlyGoalContribution.forGoal(goal(deadline = null), "2026-12-01"))
        assertNull(MonthlyGoalContribution.forGoal(goal(deadline = "2026-12-01"), "2026-12-01"))
        assertNull(MonthlyGoalContribution.forGoal(goal(deadline = "2026-11-30"), "2026-12-01"))
    }

    @Test fun `first contribution needs a valid date between today and the deadline`() {
        val contribution = requireNotNull(MonthlyGoalContribution.forGoal(goal(), "2027-01-01"))
        assertNull(contribution.calculate("2026-12-31"))
        assertNull(contribution.calculate("2027-02-29"))
        assertNull(contribution.calculate("2027-03-02"))
        assertNull(contribution.calculate("not a date"))
        assertPlan(goal(), "2027-01-01", "2027-01-01", "33.34", 3, "2027-03-01")
    }

    private fun goal(
        sum: String = "100",
        saved: String = "0",
        currency: String = "RUB",
        deadline: String? = "2027-03-01",
    ) = Goal(
        name = "Goal",
        sum = BigDecimal(sum),
        savedSum = BigDecimal(saved),
        currency = currency,
        photoPath = null,
        creationDate = requireNotNull(LedgerDate.localDate("2026-12-01")),
        goalDate = null,
        goalDay = deadline,
    )

    private fun assertPlan(goal: Goal, today: String, firstDay: String, amount: String, count: Int, lastDay: String = firstDay) {
        val contribution = requireNotNull(MonthlyGoalContribution.forGoal(goal, today))
        val plan = requireNotNull(contribution.calculate(firstDay))
        assertEquals(0, BigDecimal(amount).compareTo(plan.amount))
        assertEquals(count, plan.count)
        assertEquals(firstDay, plan.firstDay)
        assertEquals(lastDay, plan.lastDay)
    }
}
