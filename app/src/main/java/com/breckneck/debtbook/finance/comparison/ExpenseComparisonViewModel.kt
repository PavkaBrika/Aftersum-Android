package com.breckneck.debtbook.finance.comparison

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceComparison
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal sealed interface ComparisonState {
    data object Loading : ComparisonState
    data object Failed : ComparisonState
    data class Ready(val report: ExpenseComparison) : ComparisonState
}

@HiltViewModel
internal class ExpenseComparisonViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val getEntries: GetAllCategoriesWithFinances,
    private val access: SubscriptionAccess,
) : ViewModel() {
    private val route = saved.toRoute<FinanceComparison>()
    private val current = MutableStateFlow<ComparisonState>(ComparisonState.Loading)
    val state = current.asStateFlow()
    private var load: Job? = null

    fun refresh() {
        load?.cancel()
        load = viewModelScope.launch {
            access.isActive.collectLatest { subscribed ->
                current.value = ComparisonState.Loading
                current.value = try {
                    withContext(Dispatchers.IO) {
                        val ranges = expenseRanges(LedgerDate.today(), route.weekly)
                        val data = getEntries.forPeriod(ranges.previous.start..ranges.current.endInclusive)
                        ComparisonState.Ready(compareExpenses(data.categories, route.currency, ranges, subscribed))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ComparisonState.Failed
                }
            }
        }
    }
}
