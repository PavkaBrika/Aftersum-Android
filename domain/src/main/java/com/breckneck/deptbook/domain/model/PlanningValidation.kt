package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode

/** Check relationships before taking a safety copy or replacing the book. */
fun AppDataLists.validatePlans() {
    val categories = financeCategoryList.associateBy { it.id }
    require(expenseLimits.count { it.selected } <= 1)
    require(expenseLimits.distinctBy { it.categoryId to it.currency }.size == expenseLimits.size)
    require(expenseLimits.all { categories[it.categoryId]?.state == FinanceCategoryState.EXPENSE })

    val debts = debtList.associateBy { it.id }
    require(loanChecks.distinctBy { it.debtId }.size == loanChecks.size)
    for (check in loanChecks) {
        val loan = requireNotNull(debts[check.debtId])
        require(loan.repaymentOfId == null && loan.sum.signum() > 0 && loan.dueDay != null)
        require(LedgerDate.canonical(check.day) == check.day)
    }

    for (goal in goalList) {
        goal.archivedDay?.let { require(goal.savedSum.signum() == 0 && LedgerDate.canonical(it) == it) }
    }
    goalSplitRule?.let { rule ->
        val first = requireNotNull(goalList.singleOrNull { it.id == rule.firstId })
        val second = requireNotNull(goalList.singleOrNull { it.id == rule.secondId })
        require(normalizeCurrencyCode(first.currency) == normalizeCurrencyCode(second.currency))
    }
    val batches = goalDepositList.filter { it.splitId != null }.groupBy { it.splitId }
    for ((requestId, deposits) in batches) {
        require(requestId != null && splitRequestId.matches(requestId))
        require(deposits.size <= 2 && deposits.distinctBy { it.goalId }.size == deposits.size)
        require(deposits.all { !it.isInitial && it.sum.signum() > 0 })
    }

    val orders = workOrders.associateBy { it.id }
    require(orders.size == workOrders.size && workOrders.all { it.id > 0 })
    val entries = financeList.associateBy { it.id }
    require(orderLinks.distinctBy { it.financeId }.size == orderLinks.size)
    for (link in orderLinks) {
        val entry = requireNotNull(entries[link.financeId])
        require(normalizeCurrencyCode(entry.currency) == requireNotNull(orders[link.orderId]).currency)
    }
}

val splitRequestId = Regex("[A-Za-z0-9-]{16,64}")
