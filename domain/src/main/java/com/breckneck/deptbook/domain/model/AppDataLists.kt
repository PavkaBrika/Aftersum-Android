package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import com.breckneck.deptbook.domain.util.FinanceCategoryState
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
    val bankAccounts: List<BankAccount> = emptyList(),
    val bankBatches: List<BankBatch> = emptyList(),
    val bankEntries: List<BankEntry> = emptyList(),
) {
    val hasBankData: Boolean get() = bankAccounts.isNotEmpty() || bankBatches.isNotEmpty() || bankEntries.isNotEmpty()

    fun validateExpenseLimits() {
        if (expenseLimits.isEmpty()) return
        val categories = financeCategoryList.associateBy { it.id }
        require(expenseLimits.all { categories[it.categoryId]?.state == FinanceCategoryState.EXPENSE }) {
            "Missing expense category"
        }
        require(expenseLimits.distinctBy { it.categoryId to it.currency }.size == expenseLimits.size) {
            "Duplicate monthly limits"
        }
    }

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
