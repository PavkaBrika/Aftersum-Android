package com.breckneck.debtbook.debt.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.MainViewModel
import com.breckneck.debtbook.core.navigation.CURRENCY_RESULT
import com.breckneck.debtbook.core.navigation.Currencies
import com.breckneck.debtbook.core.navigation.DEBT_LIST_CURRENCY
import com.breckneck.debtbook.core.navigation.DEBT_PERSON_RESULT
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.EditDebtPerson
import com.breckneck.debtbook.core.navigation.destination
import com.breckneck.debtbook.debt.create.CreateDebtScreen
import com.breckneck.debtbook.debt.create.CreateDebtViewModel
import com.breckneck.debtbook.debt.details.DebtPersonRoute
import com.breckneck.debtbook.debt.details.EditDebtPersonScreen

internal fun NavGraphBuilder.debtDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
    main: MainViewModel,
) {
    destination<Debts>(nav) {
        val vm = hiltViewModel<DebtViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrencyFromPicker)
        WhileResumed {
            entry.savedStateHandle.remove<String>(DEBT_LIST_CURRENCY)?.let(vm::selectCurrency)
            vm.setListStateLoading()
        }
        DebtListScreen(
            vm = vm,
            hostInsets = insets(),
            visible = isResumed() && activity.canAccessApp(),
            onCurrencyClick = { code ->
                val available = (vm.overviewCurrencies.value.orEmpty() + code).filter(String::isNotBlank).distinct()
                open(Currencies(code, available))
            },
            onPerson = { id, currency, name ->
                if (isCurrent) main.onActionClick()
                open(DebtPerson(id, currency, name))
            },
            onAdd = {
                if (isCurrent) main.onActionClick()
                open(DebtForm())
            },
            onFilterLongClick = activity::onFilterButtonLongClick,
            onTick = activity::startTickVibration,
        )
    }

    destination<DebtForm>(nav) {
        val route = entry.toRoute<DebtForm>()
        val vm = hiltViewModel<CreateDebtViewModel, CreateDebtViewModel.Factory>(entry) { it.create(route) }
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        CreateDebtScreen(
            vm, insets(), route, ::back, activity::startTickVibration,
            onCurrencyClick = { open(Currencies(it)) },
        ) { owner, positive ->
            if (!isCurrent) return@CreateDebtScreen
            activity.recordAdPromotionAction()
            nav.getBackStackEntry<Debts>().savedStateHandle[DEBT_LIST_CURRENCY] = owner.currency
            if (!owner.journalEntry) main.onAddDebt()
            if (nav.previousBackStackEntry?.destination?.hasRoute<DebtPerson>() == true) {
                val direction = if (route.idDebt <= 0 && !owner.journalEntry) if (positive) 1 else -1 else 0
                returnResult(DEBT_PERSON_RESULT, direction)
            } else {
                open(DebtPerson(owner.id, owner.currency, owner.name)) { popUpTo<Debts>() }
                main.onActionClick()
            }
        }
    }

    destination<DebtPerson>(nav, waitForContent = true) { DebtPersonRoute(insets(), activity, main) }

    destination<EditDebtPerson>(nav) {
        EditDebtPersonScreen(hiltViewModel(entry), insets(), ::back) {
            returnResult(DEBT_PERSON_RESULT, 0)
        }
    }
}
