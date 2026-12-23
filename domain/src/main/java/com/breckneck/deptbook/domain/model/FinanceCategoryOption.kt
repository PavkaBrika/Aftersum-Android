package com.breckneck.deptbook.domain.model

data class FinanceCategoryOption(
    val category: FinanceCategory,
    val hasTransactions: Boolean,
    val duplicateHistory: FinanceCategoryHistory? = null,
    val hasExpenseLimit: Boolean = false,
)
