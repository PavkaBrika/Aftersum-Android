package com.breckneck.debtbook.overview

import com.breckneck.deptbook.domain.util.Filter

internal sealed interface OverviewTarget {
    data object Expense : OverviewTarget
    data object Debt : OverviewTarget
    data object Goal : OverviewTarget
    data object Goals : OverviewTarget
    data object Finances : OverviewTarget
    data object Compare : OverviewTarget
    data class Limits(val currency: String? = null, val categoryId: Int = -1) : OverviewTarget
    data class Debts(val currency: String? = null, val filter: Filter = Filter.ALL) : OverviewTarget
    data class Loan(val loan: DatedLoan) : OverviewTarget
    data class Details(val id: Int) : OverviewTarget
}
