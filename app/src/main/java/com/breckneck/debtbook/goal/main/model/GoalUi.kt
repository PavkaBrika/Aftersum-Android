package com.breckneck.debtbook.goal.main.model

import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import java.math.BigDecimal

data class GoalUi(
    val goalId: Int,
    val name: String,
    val photoPath: String?,
    val totalValue: BigDecimal,
    val currency: String,
    val isReached: Boolean,
    val deadline: String?,
    val creationDate: String,
    val isOverdue: Boolean,
    val percent: Int,
    val savedValue: BigDecimal,
    val progress: Float,
) {
    val savedAmount get() = savedValue.formatGoalMoney(currency)
    val totalAmount get() = totalValue.formatGoalMoney(currency)
    val remainingAmount get() = (totalValue - savedValue).max(BigDecimal.ZERO).formatGoalMoney(currency)
    val hasSavings: Boolean get() = savedValue.signum() > 0
}
