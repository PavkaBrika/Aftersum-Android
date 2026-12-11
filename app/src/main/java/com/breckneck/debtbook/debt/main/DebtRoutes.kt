package com.breckneck.debtbook.debt.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.ReminderEditor
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.reminders.ReminderEditorKind
import com.breckneck.debtbook.reminders.ReminderOfferRow
import com.breckneck.debtbook.reminders.ScheduleRow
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
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.EditDebtPerson
import com.breckneck.debtbook.core.navigation.MainTab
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
        Result<String>(CURRENCY_RESULT, vm::selectCurrencyFromPicker)
        WhileResumed {
            entry.savedStateHandle.remove<String>(DEBT_LIST_CURRENCY)?.let(vm::selectCurrency)
            vm.setListStateLoading()
        }
        val reminders by activity.habitReminders.ui.collectAsStateWithLifecycle()
        DebtListScreen(
            vm = vm,
            hostInsets = insets(),
            visible = isResumed() && activity.canAccessApp(),
            onViewed = { activity.habitReminders.viewDebts() },
            reminder = if (reminders.undatedDebt || reminders.state.debtRule != null) ({
                BubbleGroup {
                    ScheduleRow(stringResource(R.string.reminder_debt), reminders.state.debtRule) {
                        open(ReminderEditor(ReminderEditorKind.DEBT.name))
                    }
                }
            }) else null,
            reminderOffer = { ReminderOfferRow(activity, isResumed()) },
            claimAddTip = { activity.canAccessApp() && activity.onboarding.claimAddTip(FirstEntrySection.DEBTS) },
            onCurrencyClick = { code ->
                val available = (vm.overviewCurrencies.value.orEmpty() + code).filter(String::isNotBlank).distinct()
                openFromUser(Currencies(code, available), activity)
            },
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
            nav.getBackStackEntry<Debts>().savedStateHandle[DEBT_LIST_CURRENCY] = owner.currency
            if (nav.previousBackStackEntry?.destination?.hasRoute<DebtPerson>() == true) {
                val direction = if (route.idDebt <= 0 && !owner.journalEntry) if (positive) 1 else -1 else 0
                returnResult(DEBT_PERSON_RESULT, direction)
            } else {
                open(person) { popUpTo<Debts>() }
                nav.currentBackStackEntry?.savedStateHandle?.set(CREATED_DEBT_ID, owner.createdDebtId)
            }
        }
    }

    destination<DebtPerson>(nav, waitForContent = true) { DebtPersonRoute(insets(), activity) }

    destination<EditDebtPerson>(nav) {
        EditDebtPersonScreen(hiltViewModel(entry), insets(), ::back) {
            returnResult(DEBT_PERSON_RESULT, 0)
        }
    }
}
