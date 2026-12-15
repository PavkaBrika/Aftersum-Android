package com.breckneck.deptbook.domain.model

import java.math.BigDecimal

data class DepositRemoval(
    val goalId: Int,
    // Legacy opening adjustments live on the goal and have no deposit row.
    val deposit: GoalDeposit?,
    val openingAdjustment: BigDecimal,
    val currency: String,
    val balanceAfter: BigDecimal,
) {
    val openingAfter: BigDecimal get() = if (deposit == null) BigDecimal.ZERO else openingAdjustment

    companion object {
        fun preview(
            goalId: Int,
            depositId: Int?,
            currency: String,
            openingAdjustment: BigDecimal,
            history: List<GoalDeposit>,
        ): DepositRemoval? {
            if (history.any { it.goalId != goalId }) return null
            val deposit = if (depositId == null) {
                if (openingAdjustment.signum() == 0) return null
                null
            } else {
                history.singleOrNull { it.id == depositId } ?: return null
            }
            val balance = history.fold(openingAdjustment) { total, row -> total + row.sum }
            return DepositRemoval(goalId, deposit, openingAdjustment, currency, balance - (deposit?.sum ?: openingAdjustment))
        }
    }
}
