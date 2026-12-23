package com.breckneck.debtbook.finance.comparison

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceComparison
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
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

internal data class ComparisonState(
    val choice: ComparisonChoice,
    val currency: String,
    val report: ExpenseComparison? = null,
    val loading: Boolean = true,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
)

@HiltViewModel
internal class ExpenseComparisonViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val getEntries: GetAllCategoriesWithFinances,
    private val transaction: DataTransaction,
    private val deleteFinance: DeleteFinance,
) : ViewModel() {
    private val route = saved.toRoute<FinanceComparison>()
    private val current = MutableStateFlow(ComparisonState(
        choice = saved.get<ComparisonChoice>(CHOICE) ?: ComparisonChoice.forPeriod(
            FinancePeriod(FinanceInterval.valueOf(route.interval), route.day, route.endDay),
            LedgerDate.today(),
        ),
        currency = route.currency,
    ))
    val state = current.asStateFlow()
    private var load: Job? = null

    fun select(choice: ComparisonChoice) {
        saved[CHOICE] = choice
        current.value = current.value.copy(choice = choice)
        refresh()
    }

    fun refresh() {
        load?.cancel()
        val choice = current.value.choice
        current.value = current.value.copy(loading = true)
        load = viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val ranges = choice.ranges(LedgerDate.today())
                    // One snapshot, without reading the potentially large gap between two manual ranges.
                    val (first, second) = transaction.run {
                        getEntries.forPeriod(ranges.first).categories to getEntries.forPeriod(ranges.second).categories
                    }
                    compareExpenses(route.currency, ranges, first, second)
                }
                current.value = current.value.copy(report = report, loading = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(report = null, loading = false)
            }
        }
    }

    fun clearDeleteError() {
        current.value = current.value.copy(deleteFailed = false)
    }

    fun delete(entry: Finance) {
        if (current.value.deleting) return
        current.value = current.value.copy(deleting = true, deleteFailed = false)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { deleteFinance.execute(entry) }
                current.value = current.value.copy(deleting = false)
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(deleting = false, deleteFailed = true)
            }
        }
    }

    private companion object {
        const val CHOICE = "comparisonChoice"
    }
}
