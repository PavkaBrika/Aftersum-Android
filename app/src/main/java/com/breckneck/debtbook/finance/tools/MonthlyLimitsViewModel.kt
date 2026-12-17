package com.breckneck.debtbook.finance.tools

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceLimits
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.planning.SavedPlan
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.model.BookEntry
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.FinanceBook
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

internal data class MonthlyLimits(
    val today: String,
    val active: List<LimitProgress>,
    val paused: List<Pair<ExpenseLimit, FinanceCategory>>,
    val categories: List<FinanceCategory>,
) {
    val empty get() = active.isEmpty() && paused.isEmpty()
}

@HiltViewModel
internal class MonthlyLimitsViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val categories: GetAllCategoriesWithFinances,
    private val repository: ExpenseLimitRepository,
    private val deleteFinance: DeleteFinance,
) : LedgerViewModel<MonthlyLimits>(access) {
    val route = saved.toRoute<FinanceLimits>()
    val currency = saved.getStateFlow("currencyCode", route.currency)
    fun selectCurrency(code: String) { saved["currencyCode"] = code }

    override fun read(subscribed: Boolean): MonthlyLimits {
        val (groups, limits) = transaction.run { categories.execute() to repository.limits() }
        val today = LedgerDate.today()
        val book = FinanceBook(groups)
        val active = book.progress(limits, subscribed, today)
        val expenses = book.categories.filter { it.state == FinanceCategoryState.EXPENSE }
        val byId = expenses.associateBy { it.id }
        val monitored = active.mapTo(mutableSetOf()) { it.limit }
        val paused = limits.filterNot { it in monitored }.mapNotNull { limit ->
            byId[limit.categoryId]?.let { limit to it }
        }
        return MonthlyLimits(today, active, paused, expenses.filterNot { it.archived })
    }

    fun save(limit: ExpenseLimit) = change(SavedPlan.LIMIT) { repository.saveLimit(limit) }
    fun select(limit: ExpenseLimit) = change(SavedPlan.LIMIT_CHOICE) { repository.selectLimit(limit) }
    fun remove(limit: ExpenseLimit) = change { repository.removeLimit(limit) }
    fun delete(entry: BookEntry) = change { deleteFinance.execute(entry.finance) }
}
