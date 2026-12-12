package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal

private val currencyCode = Regex("[A-Z]{3}")

data class ExpenseLimit(
    val categoryId: Int,
    val currency: String,
    val amount: BigDecimal,
    val selected: Boolean = false,
) {
    init {
        require(categoryId > 0 && currencyCode.matches(currency))
        require(amount.signum() > 0 && MoneyPolicy.parse(amount.toPlainString(), currency) != null)
    }

    fun sameLimit(other: ExpenseLimit) = categoryId == other.categoryId && currency == other.currency
}

/** Apply the allowance before filtering by currency, including on the overview. */
fun List<ExpenseLimit>.activeLimits(subscribed: Boolean): List<ExpenseLimit> =
    if (subscribed || size <= 1) this else listOfNotNull(singleOrNull { it.selected })

data class LoanCheck(val debtId: Int, val day: String)

data class WorkOrder(val id: Int, val name: String, val currency: String) {
    init {
        require(id >= 0 && name.isNotBlank() && name.length <= MAX_NAME && currencyCode.matches(currency))
    }

    companion object { const val MAX_NAME = 100 }
}

data class OrderLink(val financeId: Int, val orderId: Int)
