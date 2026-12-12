package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.overview.OverviewScreen
import com.breckneck.debtbook.overview.OverviewViewModel
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.io.Serializable

internal const val OVERVIEW_PERIOD = "overviewPeriod"
internal const val OVERVIEW_FILTER = "overviewFilter"
internal data class OverviewPeriod(val currency: String, val start: String, val end: String) : Serializable

internal fun NavGraphBuilder.overviewDestination(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<Overview>(nav) {
        val vm = hiltViewModel<OverviewViewModel>(entry)
        val state by vm.state.collectAsState()
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        WhileResumed { vm.observe() }
        OnCalendarChange(vm::refresh)
        OverviewScreen(
            state, insets(), vm::refresh,
            chooseCurrency = { openFromUser(Currencies(it.currency, it.currencies), activity) },
            openLoan = { loan ->
                val person = loan.person
                openFromUser(DebtPerson(person.id, person.currency, person.name, openDebtId = loan.id), activity)
            },
            openLimit = { code, id -> openFromUser(FinanceLimits(code, id), activity) },
            openGoal = { openFromUser(GoalDetails(it), activity) },
            openDebts = { code, filter ->
                if (isCurrent) {
                    openFromUser(Debts, activity)
                    nav.currentBackStackEntry?.savedStateHandle?.apply {
                        set(DEBT_LIST_CURRENCY, code)
                        set(OVERVIEW_FILTER, filter)
                    }
                }
            },
            openExpenses = { book ->
                if (isCurrent) {
                    openFromUser(Finances, activity)
                    nav.currentBackStackEntry?.savedStateHandle?.set(
                        OVERVIEW_PERIOD, OverviewPeriod(book.currency, book.days.start, book.days.endInclusive),
                    )
                }
            },
            create = { tab, book ->
                val route = when (tab) {
                    MainTab.DEBTS -> DebtForm(currency = book.currency)
                    MainTab.FINANCES -> FinanceForm(FinanceCategoryState.EXPENSE.name, book.currency, book.today)
                    MainTab.GOALS -> GoalForm()
                    else -> error("Unknown first-entry section")
                }
                openFromUser(route, activity)
            },
        )
    }
}
