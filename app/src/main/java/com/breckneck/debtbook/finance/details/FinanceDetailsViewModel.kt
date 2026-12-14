package com.breckneck.debtbook.finance.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceHistory as FinanceHistoryRoute
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinanceRow
import com.breckneck.debtbook.finance.main.groupByDay
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.Finance.GetFinanceByCategoryId
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetFinanceCategoriesByState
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

internal class CategoryOperations(val days: Map<String, List<FinanceRow>> = emptyMap()) {
    val count = days.values.sumOf { it.size }
    val total = days.values.sumOf { rows -> rows.sumOf { it.entry.sum } }

    fun during(period: FinancePeriod?): CategoryOperations {
        val range = period?.days() ?: return this
        return CategoryOperations(days.filterKeys { it in range })
    }

    fun without(entry: Finance): CategoryOperations {
        val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
        val remaining = days[day].orEmpty().filterNot { it.entry.id == entry.id }
        return CategoryOperations(if (remaining.isEmpty()) days - day else days + (day to remaining))
    }
}

internal fun categoryOperations(
    entries: List<Finance>,
    category: FinanceCategory,
    currency: String,
): CategoryOperations {
    val rows = entries.mapNotNullTo(mutableListOf()) {
        if (it.currency != currency) null else FinanceRow(it, category, it.calendarDay ?: LedgerDate.fromDate(it.date))
    }
    return CategoryOperations(rows.groupByDay())
}

internal data class FinanceHistory(
    val period: FinancePeriod,
    val allTime: Boolean,
    val operations: CategoryOperations = CategoryOperations(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val deleteFailed: Boolean = false,
    val deleting: Boolean = false,
    val categoryDeleted: Boolean = false,
    val canAddEntry: Boolean = false,
) {
    val selectedPeriod get() = period.takeUnless { allTime }
}

@HiltViewModel
class FinanceDetailsViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val getFinances: GetFinanceByCategoryId,
    private val getCategories: GetFinanceCategoriesByState,
    private val deleteFinance: DeleteFinance,
) : ViewModel() {
    private val route = saved.toRoute<FinanceHistoryRoute>()
    val categoryId = route.categoryId
    val name = route.categoryName
    val currency = route.currency
    val direction = FinanceCategoryState.valueOf(route.categoryState)
    private val current = MutableStateFlow(FinanceHistory(
        period = FinancePeriod(route.interval?.let(FinanceInterval::valueOf) ?: FinanceInterval.MONTH, route.day, route.endDay),
        allTime = saved["allTime"] ?: (route.interval == null),
    ))
    internal val history = current.asStateFlow()
    private var allOperations = CategoryOperations()
    private var load: Job? = null

    internal fun select(period: FinancePeriod?) {
        if (period != null) {
            saved["interval"] = period.interval.name
            saved["day"] = period.day
            saved["endDay"] = period.endDay
        }
        saved["allTime"] = period == null
        current.value = current.value.copy(
            period = period ?: current.value.period,
            allTime = period == null,
            operations = allOperations.during(period),
        )
    }

    fun refresh() {
        if (current.value.deleting) return
        load?.cancel()
        load = viewModelScope.launch {
            try {
                val (category, operations) = withContext(Dispatchers.IO) {
                    val category = getCategories.execute(direction).find { it.id == categoryId }
                    val operations = if (category == null) CategoryOperations()
                        else categoryOperations(getFinances.execute(categoryId), category, currency)
                    category to operations
                }
                allOperations = operations
                val state = current.value
                current.value = state.copy(
                    operations = operations.during(state.selectedPeriod),
                    loading = false,
                    loadFailed = false,
                    categoryDeleted = category == null,
                    canAddEntry = category?.archived == false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(loading = false, loadFailed = true, deleting = false, canAddEntry = false)
            }
        }
    }

    fun delete(entry: Finance) {
        if (current.value.deleting) return
        load?.cancel()
        current.value = current.value.copy(deleting = true, deleteFailed = false)
        viewModelScope.launch {
            try {
                allOperations = withContext(Dispatchers.IO) {
                    deleteFinance.execute(entry)
                    allOperations.without(entry)
                }
                current.value = current.value.copy(
                    operations = allOperations.during(current.value.selectedPeriod),
                    deleting = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(deleting = false, deleteFailed = true)
            }
        }
    }
}
