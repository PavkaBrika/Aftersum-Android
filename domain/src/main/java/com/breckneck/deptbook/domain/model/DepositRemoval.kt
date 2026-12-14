package com.breckneck.deptbook.domain.model

import java.math.BigDecimal

data class DepositRemoval(
    val deposit: GoalDeposit,
    val currency: String,
    val balanceAfter: BigDecimal,
) {
    companion object {
        // Use the same order as the history, oldest first. A later top-up must
        // not hide a withdrawal that would have overdrawn the goal in between.
        fun preview(
            deposit: GoalDeposit,
            currency: String,
            openingAdjustment: BigDecimal,
            history: List<GoalDeposit>,
        ): DepositRemoval? {
            if (deposit.isInitial || deposit.sum.signum() <= 0) return null
            var balance = openingAdjustment
            var found = false
            for (row in history.sortedWith(compareBy<GoalDeposit> { it.date }.thenBy { it.id })) {
                if (row.goalId != deposit.goalId) return null
                if (row == deposit) {
                    found = true
                } else {
                    balance += row.sum
                }
                if (found && balance.signum() < 0) return null
            }
            return if (found) DepositRemoval(deposit, currency, balance) else null
        }
    }
}
