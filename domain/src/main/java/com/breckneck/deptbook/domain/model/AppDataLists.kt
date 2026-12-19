package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.normalizeCurrencyCode

data class AppDataLists(
    val humanList: List<HumanDomain>,
    val debtList: List<DebtDomain>,
    val financeList: List<Finance>,
    val financeCategoryList: List<FinanceCategory>,
    val goalList: List<Goal>,
    val goalDepositList: List<GoalDeposit>,
    val journalEntryList: List<JournalEntry> = emptyList(),
    val expenseLimits: List<ExpenseLimit> = emptyList(),
    val loanChecks: List<LoanCheck> = emptyList(),
    val goalSplitRule: GoalSplitRule? = null,
    val workOrders: List<WorkOrder> = emptyList(),
    val orderLinks: List<OrderLink> = emptyList(),
) {
    fun validateJournal() {
        val owners = humanList.associateBy { it.id }
        require(journalEntryList.all { it.id > 0 } && journalEntryList.distinctBy { it.id }.size == journalEntryList.size) {
            "Duplicate or invalid journal IDs"
        }
        require(journalEntryList.distinctBy { it.requestId }.size == journalEntryList.size) {
            "Duplicate journal request IDs"
        }
        for (entry in journalEntryList) {
            val owner = requireNotNull(owners[entry.humanId]) { "Missing journal owner" }
            entry.validate(normalizeCurrencyCode(owner.currency))
        }
    }
}
