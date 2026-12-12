package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.math.RoundingMode

data class GoalSplitRule(val firstId: Int, val secondId: Int, val firstPercent: Int) {
    init {
        require(firstId > 0 && secondId > 0 && firstId != secondId)
        require(firstPercent in 1..99)
    }

    fun preview(first: Goal, second: Goal, amount: BigDecimal): GoalSplit {
        require(first.id == firstId && second.id == secondId && first.currency == second.currency)
        require(first.acceptsSplit && second.acceptsSplit)
        require(amount.signum() > 0 && MoneyPolicy.parse(amount.toPlainString(), first.currency) != null)
        val scale = MoneyPolicy.scale(first.currency)
        val share = (amount * firstPercent.toBigDecimal()).movePointLeft(2).setScale(scale, RoundingMode.HALF_UP)
        // A capped share is not reassigned to the other goal.
        return GoalSplit(
            this, first.currency, amount,
            share.min(first.sum - first.savedSum).stripTrailingZeros(),
            (amount - share).min(second.sum - second.savedSum).stripTrailingZeros(),
        )
    }
}

val Goal.acceptsSplit: Boolean get() = archivedDay == null && savedSum < sum

data class GoalSplit(
    val rule: GoalSplitRule,
    val currency: String,
    val amount: BigDecimal,
    val firstAmount: BigDecimal,
    val secondAmount: BigDecimal,
) {
    val unallocated: BigDecimal get() = amount - firstAmount - secondAmount
}
