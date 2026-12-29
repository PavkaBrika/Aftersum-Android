package com.breckneck.debtbook.finance.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceAnalytics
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

internal data class AnalyticsReport(
    val summary: FinanceSummary,
    val weeks: List<AnalyticsWeek> = emptyList(),
)

@HiltViewModel
class FinanceAnalyticsViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val getEntries: GetAllCategoriesWithFinances,
) : ViewModel() {
    private val route = saved.toRoute<FinanceAnalytics>()
    private val current = MutableStateFlow(AnalyticsReport(FinanceSummary(
        currency = route.currency,
        direction = FinanceCategoryState.valueOf(route.direction),
        period = FinancePeriod(FinanceInterval.valueOf(route.interval), route.day, route.endDay),
    )))
    internal val report = current.asStateFlow()
    private var calculation: Job? = null

    internal fun step(count: Int) = select(current.value.summary.period.shifted(count))

    internal fun select(period: FinancePeriod) {
        saved["interval"] = period.interval.name
        saved["day"] = period.day
        saved["endDay"] = period.endDay
        current.value = AnalyticsReport(current.value.summary.copy(period = period, selection = FinanceSelection(), failed = false))
        refresh()
    }

    internal fun refresh() {
        calculation?.cancel()
        val summary = current.value.summary
        val period = summary.period
        calculation = viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { getEntries.forPeriod(period.days()) }
                current.value = withContext(Dispatchers.Default) {
                    val selection = summarizeFinances(data.categories, route.currency, period)
                    AnalyticsReport(summary.copy(selection = selection, failed = false), analyticsWeeks(period, selection))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(summary = summary.copy(failed = true))
            }
        }
    }
}
