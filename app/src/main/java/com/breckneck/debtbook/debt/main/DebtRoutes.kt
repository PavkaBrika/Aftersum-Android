package com.breckneck.debtbook.debt.main

import com.breckneck.debtbook.reminders.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.CURRENCY_RESULT
import com.breckneck.debtbook.core.navigation.Currencies
import com.breckneck.debtbook.core.navigation.DEBT_LIST_CURRENCY
import com.breckneck.debtbook.core.navigation.DEBT_PERSON_RESULT
import com.breckneck.debtbook.core.navigation.AllocateRepayment
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.EditDebtPerson
import com.breckneck.debtbook.core.navigation.LoanChecks
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.OVERVIEW_FILTER
import com.breckneck.debtbook.core.navigation.ScreenNavigator
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.debtbook.debt.allocation.AllocationScreen
import com.breckneck.debtbook.debt.allocation.AllocationViewModel
import com.breckneck.debtbook.debt.checks.LoanChecksScreen
import com.breckneck.debtbook.debt.checks.LoanChecksViewModel
import com.breckneck.debtbook.core.navigation.Overview
import com.breckneck.debtbook.core.navigation.destination
import com.breckneck.debtbook.core.navigation.finishOnboarding
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.debt.create.CreateDebtScreen
import com.breckneck.debtbook.debt.create.CreateDebtViewModel
import com.breckneck.debtbook.debt.details.CREATED_DEBT_ID
import com.breckneck.debtbook.debt.details.DebtPersonRoute
import com.breckneck.debtbook.debt.details.EditDebtPersonScreen

internal fun NavGraphBuilder.debtDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<Debts>(nav) {
        val vm = hiltViewModel<DebtViewModel>(entry)
        RefreshOnStart {
            entry.savedStateHandle.remove<String>(CURRENCY_RESULT)?.let(vm::selectCurrencyFromPicker)
            entry.savedStateHandle.remove<String>(DEBT_LIST_CURRENCY)?.let(vm::selectCurrency)
            entry.savedStateHandle.remove<Filter>(OVERVIEW_FILTER)?.let { filter ->
                vm.onStopSearch()
                vm.onSetHumanSort(filter, requireNotNull(vm.humanOrder.value))
            }
            vm.setListStateLoading()
        }
        DebtListScreen(
            vm = vm,
            hostInsets = insets(),
            visible = isResumed() && activity.canAccessApp(),
            claimAddTip = { activity.canAccessApp() && activity.onboarding.claimAddTip(FirstEntrySection.DEBTS) },
            onCurrencyClick = { code ->
                val available = (vm.overviewCurrencies.value.orEmpty() + code).filter(String::isNotBlank).distinct()
                openFromUser(Currencies(code, available), activity)
            },
            onChecks = { openFromUser(LoanChecks(it), activity) },
            onPerson = { id, currency, name ->
                openFromUser(DebtPerson(id, currency, name), activity)
            },
            onAdd = {
                openFromUser(DebtForm(), activity)
            },
            onFilterLongClick = activity::onFilterButtonLongClick,
            onTick = activity::startTickVibration,
        )
    }

    destination<LoanChecks>(nav) {
        val vm = hiltViewModel<LoanChecksViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        WhileResumed { vm.observe() }
        OnCalendarChange(vm::refresh)
        LoanChecksScreen(
            vm, insets(), ::back,
            changeCurrency = { code, available -> openFromUser(Currencies(code, available), activity) },
            openLoan = { loan ->
                val person = loan.person
                openFromUser(DebtPerson(person.id, person.currency, person.name, openDebtId = loan.id), activity)
            },
            onRecordSaved = { activity.onRecordSaved(entry) },
        )
    }

    destination<DebtForm>(nav) {
        val route = entry.toRoute<DebtForm>()
        val fromOnboarding = remember(entry) { isFromOnboarding }
        val vm = hiltViewModel<CreateDebtViewModel, CreateDebtViewModel.Factory>(entry) {
            it.create(route, entrySource)
        }
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        CreateDebtScreen(
            vm, insets(), route, ::back, activity::startTickVibration,
            onCurrencyClick = { openFromUser(Currencies(it), activity) },
        ) { owner, positive ->
            if (!isCurrent) return@CreateDebtScreen
            if (!owner.journalEntry && vm.dueDay.value != null) {
                activity.commitDeadline(ReminderSection.DEBTS, vm.deadlineChoice)
                vm.overrideOff?.let { activity.habitReminders.exception(maxOf(route.idDebt, owner.createdDebtId), it) }
            }
            if (route.idDebt <= 0) activity.onboarding.recordCreated(FirstEntrySection.DEBTS)
            val person = DebtPerson(owner.id, owner.currency, owner.name)
            if (fromOnboarding) {
                nav.finishOnboarding(MainTab.DEBTS)
                nav.getBackStackEntry<Debts>().savedStateHandle[DEBT_LIST_CURRENCY] = owner.currency
                nav.navigate(person)
                nav.currentBackStackEntry?.savedStateHandle?.set(CREATED_DEBT_ID, owner.createdDebtId)
                activity.onRecordSaved(entry)
                return@CreateDebtScreen
            }
            activity.onRecordSaved(entry)
            val root = nav.navigatorProvider.getNavigator(ScreenNavigator::class.java).backStack.value.first()
            if (root.destination.hasRoute<Debts>()) root.savedStateHandle[DEBT_LIST_CURRENCY] = owner.currency
            if (nav.previousBackStackEntry?.destination?.hasRoute<Overview>() == true) {
                back()
                return@CreateDebtScreen
            }
            if (nav.previousBackStackEntry?.destination?.hasRoute<DebtPerson>() == true) {
                val direction = if (route.idDebt <= 0 && !owner.journalEntry) if (positive) 1 else -1 else 0
                returnResult(DEBT_PERSON_RESULT, direction)
            } else {
                open(person) { popUpTo<DebtForm> { inclusive = true } }
                nav.currentBackStackEntry?.savedStateHandle?.set(CREATED_DEBT_ID, owner.createdDebtId)
            }
        }
    }

    destination<DebtPerson>(nav) { DebtPersonRoute(insets(), activity) }

    destination<AllocateRepayment>(nav) {
        val vm = hiltViewModel<AllocationViewModel>(entry)
        RefreshOnStart(vm::refresh)
        AllocationScreen(vm, insets(), ::back) { recorded ->
            if (isCurrent) {
                if (recorded) activity.onRecordSaved(entry)
                returnResult(DEBT_PERSON_RESULT, 0)
            }
        }
    }

    destination<EditDebtPerson>(nav) {
        EditDebtPersonScreen(hiltViewModel(entry), insets(), ::back) {
            returnResult(DEBT_PERSON_RESULT, 0)
        }
    }
}
