package com.breckneck.debtbook.finance.limits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.navigation.FinanceLimits
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinanceRow
import com.breckneck.debtbook.finance.main.groupByDay
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.ManageFinanceCategories
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MonthlyLimits(
    val today: String,
    val month: FinancePeriod,
    val currency: String,
    val rows: List<LimitProgress>,
    val available: List<FinanceCategory> = emptyList(),
    val days: Map<String, List<FinanceRow>> = emptyMap(),
)

internal data class LimitState(
    val data: MonthlyLimits? = null,
    val failed: Boolean = false,
    val saving: Boolean = false,
    val changeFailed: Boolean = false,
    val revision: Int = 0,
)

@HiltViewModel
internal class MonthlyLimitsViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val categories: ManageFinanceCategories,
    private val repository: ExpenseLimitRepository,
    private val deleteFinance: DeleteFinance,
    val analytics: EntryAnalytics,
) : ViewModel() {
    private val route = saved.toRoute<FinanceLimits>()
    val details = route.categoryId > 0
    val selectedMonth = route.monthDay?.let { FinancePeriod(FinanceInterval.MONTH, it) }
    private val current = MutableStateFlow(LimitState(revision = saved["limitRevision"] ?: 0))
    val state = current.asStateFlow()
    private var load: Job? = null

    fun selectCurrency(code: String) {
        saved["limitCurrency"] = code
        refresh()
    }

    private fun read(currency: String): MonthlyLimits {
        val today = LedgerDate.today()
        val month = selectedMonth ?: FinancePeriod(FinanceInterval.MONTH, today)
        if (details) {
            val progress = repository.progress(route.categoryId, route.currency, month.day)
            val days = progress?.purchases.orEmpty().mapTo(mutableListOf()) {
                FinanceRow(it.finance, it.category, it.day)
            }.groupByDay()
            return MonthlyLimits(today, month, currency, listOfNotNull(progress), days = days)
        }
        return transaction.run {
            val rows = repository.progress(month.day)
            val used = rows.filter { it.limit.currency == currency }.mapTo(hashSetOf()) { it.category.id }
            val available = categories.list(FinanceCategoryState.EXPENSE).map { it.category }
                .filterNot { it.archived || it.id in used }
            MonthlyLimits(today, month, currency, rows, available)
        }
    }

    fun refresh() {
        if (current.value.saving) return
        val code = saved.get<String>("limitCurrency") ?: route.currency
        load?.cancel()
        load = viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { read(code) }
                current.value = current.value.copy(data = data, failed = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = current.value.copy(data = null, failed = true)
            }
        }
    }

    fun clearError() { current.value = current.value.copy(changeFailed = false) }

    fun save(limit: ExpenseLimit) = change {
        repository.saveLimit(limit)
        analytics.limitSaved()
    }

    fun remove(limit: ExpenseLimit) = change { repository.removeLimit(limit) }
    fun delete(entry: Finance) = change { deleteFinance.execute(entry) }

    private fun change(write: suspend () -> Unit) {
        if (current.value.saving) return
        load?.cancel()
        current.value = current.value.copy(saving = true, changeFailed = false)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { write() }
                val revision = current.value.revision + 1
                saved["limitRevision"] = revision
                current.value = current.value.copy(saving = false, revision = revision)
                // A failed reload must never offer to repeat a committed write.
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = current.value.copy(saving = false, changeFailed = true)
            }
        }
    }
}
