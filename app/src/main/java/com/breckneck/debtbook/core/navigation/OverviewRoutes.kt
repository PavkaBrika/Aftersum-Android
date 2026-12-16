package com.breckneck.debtbook.core.navigation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.overview.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.io.Serializable

internal const val OVERVIEW_VISIT = "overviewVisit"
internal const val OVERVIEW_RANGE = "overviewRange"
internal const val OVERVIEW_FILTER = "overviewFilter"
internal data class FeedRequest(val currency: String, val range: OverviewRange) : Serializable

internal fun NavGraphBuilder.overviewDestination(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
    takeRange: () -> OverviewRange?,
) {
    destination<Overview>(nav) {
        val vm = hiltViewModel<OverviewViewModel>(entry)
        val state by vm.state.collectAsStateWithLifecycle()
        val visit by entry.savedStateHandle.getStateFlow(OVERVIEW_VISIT, 0).collectAsState()
        val active = LocalRouteActive.current && isResumed() && activity.canAccessApp()
        val book = activity.habitReminders.bookId
        RefreshOnStart { vm.refresh(book, takeRange()) }
        var returning by remember { mutableStateOf(false) }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP, activity) {
            if (isCurrent && !activity.isChangingConfigurations) returning = true
        }
        LaunchedEffect(active, visit) {
            if (active) {
                vm.greet(visit, returning)
                returning = false
            }
        }
        if (active) DisposableEffect(book, visit) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    vm.greet(visit)
                    if (intent.action != Intent.ACTION_TIME_TICK) vm.refresh(book)
                }
            }
            ContextCompat.registerReceiver(activity, receiver, IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_TIME_TICK)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            onDispose { activity.unregisterReceiver(receiver) }
        }

        fun switch(tab: MainTab, setup: (androidx.lifecycle.SavedStateHandle) -> Unit = {}) {
            if (!isCurrent || !nav.selectTab(tab)) return
            nav.currentBackStackEntry?.let {
                setup(it.savedStateHandle)
                activity.onUserNavigation(it)
            }
        }

        OverviewScreen(state, insets(), active, visit, retry = { vm.refresh(book) },
            selectCurrency = vm::selectCurrency, selectRange = vm::selectRange,
            navigate = { target ->
                val data = state.data ?: return@OverviewScreen
                when (target) {
                    OverviewTarget.Expense -> openFromUser(FinanceForm(
                        FinanceCategoryState.EXPENSE.name, data.defaultCurrency, data.today), activity)
                    OverviewTarget.Debt -> openFromUser(DebtForm(), activity)
                    OverviewTarget.Goal -> openFromUser(GoalForm(), activity)
                    OverviewTarget.Goals -> switch(MainTab.GOALS)
                    OverviewTarget.Finances -> switch(MainTab.FINANCES) {
                        if (data.financeTotals.isNotEmpty()) it[OVERVIEW_RANGE] = FeedRequest(data.currency, data.range)
                    }
                    is OverviewTarget.Debts -> switch(MainTab.DEBTS) {
                        it[OVERVIEW_FILTER] = target.filter
                        target.currency?.let { code -> it[DEBT_LIST_CURRENCY] = code }
                    }
                    is OverviewTarget.Loan -> with(target.loan) {
                        vm.openIfPresent(this, null) {
                            if (isCurrent && book == activity.habitReminders.bookId)
                                openFromUser(DebtPerson(personId, currency, name, openDebtId = id), activity)
                        }
                    }
                    is OverviewTarget.Details -> vm.openIfPresent(null, target.id) {
                        if (isCurrent && book == activity.habitReminders.bookId)
                            openFromUser(GoalDetails(target.id), activity)
                    }
                }
            },
        )
    }
}
