package com.breckneck.debtbook.finance.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceAnalytics
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class FinanceAnalyticsViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val getEntries: GetAllCategoriesWithFinances,
) : ViewModel() {
    private val route = saved.toRoute<FinanceAnalytics>()
    private val current = MutableStateFlow(FinanceSummary(
        currency = route.currency,
        direction = FinanceCategoryState.valueOf(route.direction),
        period = FinancePeriod(FinanceInterval.valueOf(route.interval), route.day, route.endDay),
    ))
    internal val summary = current.asStateFlow()
    private var entries: List<FinanceCategoryWithFinances>? = null
    private var calculation: Job? = null

    internal fun step(count: Int) = select(current.value.period.shifted(count))

    internal fun select(period: FinancePeriod) {
        saved["interval"] = period.interval.name
        saved["day"] = period.day
        saved["endDay"] = period.endDay
        current.value = current.value.copy(period = period, selection = FinanceSelection())
        calculate()
    }

    internal fun refresh() {
        entries = null
        calculate()
    }

    private fun calculate() {
        calculation?.cancel()
        val period = current.value.period
        calculation = viewModelScope.launch {
            try {
                val data = entries ?: withContext(Dispatchers.IO) { getEntries.execute() }.also { entries = it }
                val selection = withContext(Dispatchers.Default) { summarizeFinances(data, route.currency, period) }
                current.value = current.value.copy(selection = selection, failed = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(failed = true)
            }
        }
    }
}
