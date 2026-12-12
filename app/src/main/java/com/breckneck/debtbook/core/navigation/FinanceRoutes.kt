package com.breckneck.debtbook.core.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.finance.comparison.ExpenseComparisonScreen
import com.breckneck.debtbook.finance.comparison.ExpenseComparisonViewModel
import com.breckneck.debtbook.finance.create.CreateFinanceScreen
import com.breckneck.debtbook.finance.create.CreateFinanceViewModel
import com.breckneck.debtbook.finance.create.FinanceEntryResult
import com.breckneck.debtbook.finance.create_category.CreateFinanceCategoryScreen
import com.breckneck.debtbook.finance.create_category.CreateFinanceCategorySideEffect
import com.breckneck.debtbook.finance.create_category.CreateFinanceCategoryViewModel
import com.breckneck.debtbook.finance.csv.CsvImportState
import com.breckneck.debtbook.finance.csv.CsvImportedPeriod
import com.breckneck.debtbook.finance.csv.FinanceCsvImportSheet
import com.breckneck.debtbook.finance.csv.FinanceCsvScreen
import com.breckneck.debtbook.finance.csv.FinanceCsvViewModel
import com.breckneck.debtbook.finance.details.FinanceDetailsViewModel
import com.breckneck.debtbook.finance.details.screen.FinanceDetailsScreen
import com.breckneck.debtbook.finance.main.FinanceScreen
import com.breckneck.debtbook.finance.main.FinanceViewModel
import com.breckneck.debtbook.finance.orders.WorkOrdersScreen
import com.breckneck.debtbook.finance.orders.WorkOrdersViewModel
import com.breckneck.debtbook.finance.tools.MonthlyLimitsScreen
import com.breckneck.debtbook.finance.tools.MonthlyLimitsViewModel
import com.breckneck.debtbook.finance.tools.PurchaseCheckScreen
import com.breckneck.debtbook.finance.tools.PurchaseCheckViewModel
import com.breckneck.debtbook.finance.tools.EntrySearchScreen
import com.breckneck.debtbook.finance.tools.EntrySearchViewModel
import com.breckneck.deptbook.domain.model.BookEntry
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.flow.first

private const val CATEGORY_EDIT_RESULT = "categoryEditResult"
private const val FINANCE_ENTRY_RESULT = "financeEntryResult"
private const val CSV_IMPORT_RESULT = "csvImportResult"

internal fun NavGraphBuilder.financeDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<Finances>(nav) {
        val vm = hiltViewModel<FinanceViewModel>(entry)
        var choosingCsv by rememberSaveable { mutableStateOf(false) }
        val applyEntryResult = {
            entry.savedStateHandle.remove<OverviewPeriod>(OVERVIEW_PERIOD)?.let(vm::showOverviewPeriod)
            entry.savedStateHandle.remove<CsvImportedPeriod>(CSV_IMPORT_RESULT)?.let(vm::applyImportedPeriod)
            entry.savedStateHandle.remove<FinanceEntryResult>(FINANCE_ENTRY_RESULT)?.let(vm::applyEntryResult)
            vm.refresh()
        }
        LaunchedEffect(vm) { applyEntryResult() }
        WhileResumed {
            entry.savedStateHandle.remove<String>(CURRENCY_RESULT)?.let(vm::setCurrency)
            applyEntryResult()
        }
        FinanceScreen(
            vm, insets(),
            onAdd = { direction, day, currency ->
                openFromUser(FinanceForm(direction.name, currency, day), activity)
            },
            onCategory = { name, id, direction, currency, day ->
                openFromUser(FinanceHistory(id, name, direction.name, currency, day), activity)
            },
            onCurrencyClick = { currency, available -> openFromUser(Currencies(currency, available), activity) },
            onCompare = { currency -> openFromUser(FinanceComparison(currency), activity) },
            onLimits = { openFromUser(FinanceLimits(it), activity) },
            onCheckPurchase = { openFromUser(PurchaseCheck(it), activity) },
            onSearch = { openFromUser(EntrySearch, activity) },
            onOrders = { openFromUser(FinanceOrders(it), activity) },
            onImportCsv = { choosingCsv = true },
            claimAddTip = { activity.canAccessApp() && activity.onboarding.claimAddTip(FirstEntrySection.FINANCES) },
        )
        if (choosingCsv && LocalRouteActive.current) {
            FinanceCsvImportSheet(
                defaultCurrency = vm.defaultCurrency(),
                onDismiss = { choosingCsv = false },
                onFileSelected = { uri ->
                    choosingCsv = false
                    openFromUser(FinanceCsvPreview(uri.toString()), activity)
                },
            )
        }
    }

    destination<FinanceOrders>(nav) {
        val vm = hiltViewModel<WorkOrdersViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        WhileResumed { vm.observe() }
        WorkOrdersScreen(
            vm, insets(), ::back,
            chooseCurrency = { openFromUser(Currencies(it), activity) },
            open = { id, currency -> openFromUser(FinanceOrders(currency, id), activity) },
            edit = { editEntry(it, activity) },
        )
    }

    destination<FinanceLimits>(nav) {
        val vm = hiltViewModel<MonthlyLimitsViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        WhileResumed { vm.observe() }
        OnCalendarChange(vm::refresh)
        MonthlyLimitsScreen(
            vm, insets(), ::back,
            chooseCurrency = { openFromUser(Currencies(it), activity) },
            open = { openFromUser(FinanceLimits(it.currency, it.categoryId), activity) },
            checkPurchase = { openFromUser(PurchaseCheck(it.currency, it.categoryId), activity) },
            edit = { editEntry(it, activity) },
        )
    }

    destination<PurchaseCheck>(nav) {
        val vm = hiltViewModel<PurchaseCheckViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        WhileResumed { vm.observe() }
        OnCalendarChange(vm::refresh)
        PurchaseCheckScreen(vm, insets(), ::back) { openFromUser(Currencies(it), activity) }
    }

    destination<EntrySearch>(nav) {
        val vm = hiltViewModel<EntrySearchViewModel>(entry)
        WhileResumed { vm.observe() }
        EntrySearchScreen(vm, insets(), ::back) { editEntry(it, activity) }
    }

    destination<FinanceComparison>(nav) {
        val vm = hiltViewModel<ExpenseComparisonViewModel>(entry)
        WhileResumed { vm.refresh() }
        OnCalendarChange(vm::refresh)
        val state by vm.state.collectAsState()
        ExpenseComparisonScreen(state, insets(), ::back, vm::refresh)
    }

    destination<FinanceCsvPreview>(nav) {
        val vm = hiltViewModel<FinanceCsvViewModel>(entry)
        val state by vm.state.collectAsState()
        LaunchedEffect(state is CsvImportState.Saved) {
            if (state is CsvImportState.Saved) activity.onboarding.recordCreated(FirstEntrySection.FINANCES)
        }
        FinanceCsvScreen(vm, insets(), ::back) { returnResult(CSV_IMPORT_RESULT, it) }
    }

    destination<FinanceHistory>(nav) {
        val vm = hiltViewModel<FinanceDetailsViewModel>(entry)
        LaunchedEffect(vm) { vm.refresh() }
        WhileResumed {
            vm.refresh()
            vm.history.first { it.categoryDeleted }
            back()
        }
        FinanceDetailsScreen(
            vm, insets(), ::back,
            addEnabled = isResumed(),
            edit = { finance ->
                openFromUser(FinanceForm(
                    vm.direction.name, finance.currency, finance.calendarDay ?: LedgerDate.fromDate(finance.date),
                    finance.financeCategoryId, finance.id,
                ), activity)
            },
            add = {
                if (vm.history.value.canAddEntry) {
                    openFromUser(FinanceForm(vm.direction.name, vm.currency, vm.day, vm.categoryId), activity)
                }
            },
        )
    }

    destination<FinanceForm>(nav) {
        val vm = hiltViewModel<CreateFinanceViewModel, CreateFinanceViewModel.Factory>(entry) {
            it.create(entry.toRoute(), entrySource)
        }
        val original by vm.originalState.observeAsState()
        val saved by vm.saveState.observeAsState()
        val context = LocalContext.current
        val active = LocalRouteActive.current
        val resumed = isResumed()
        val fromOnboarding = remember(entry) { isFromOnboarding }
        var choosingCategory by rememberSaveable { mutableStateOf(false) }
        // A saved category can already be waiting when the form resumes.
        val categoryPickerVisible = choosingCategory && active && resumed &&
            !entry.savedStateHandle.contains(CATEGORY_RESULT)
        Result<Int>(CATEGORY_RESULT) {
            choosingCategory = false
            vm.categoryId.value = it
            vm.reload()
        }
        Result<Int>(CATEGORY_EDIT_RESULT) { vm.reload() }
        Result<String>(CURRENCY_RESULT, vm::changeCurrency)
        LaunchedEffect(vm) { vm.reload() }
        LaunchedEffect(saved, original, active, resumed) {
            if (!active || !resumed || !isCurrent) return@LaunchedEffect
            if (original == CreateFinanceViewModel.OriginalState.MISSING) {
                Toast.makeText(context, R.string.error, Toast.LENGTH_SHORT).show()
                back()
            } else if (vm.takeSaveCompletion()) {
                val result = vm.entryResult
                if (result != null) activity.onboarding.recordCreated(FirstEntrySection.FINANCES)
                activity.onRecordSaved(entry)
                if (fromOnboarding && result != null) {
                    nav.finishOnboarding(MainTab.FINANCES)
                    nav.currentBackStackEntry?.savedStateHandle?.set(FINANCE_ENTRY_RESULT, result)
                } else if (result != null && nav.previousBackStackEntry?.destination?.hasRoute<Finances>() == true) {
                    returnResult(FINANCE_ENTRY_RESULT, result)
                } else {
                    back()
                }
            }
        }

        when (original) {
            CreateFinanceViewModel.OriginalState.READY ->
                CreateFinanceScreen(
                    vm, insets(), ::back,
                    fromOnboarding = fromOnboarding,
                    onCurrencyClick = { openFromUser(Currencies(it), activity) },
                    onAddCategory = { direction -> openFromUser(FinanceCategoryForm(direction.name), activity) },
                    onEditCategory = { category -> openFromUser(FinanceCategoryForm(category.state.name, category.id), activity) },
                    categoryPickerVisible = categoryPickerVisible,
                    onCategoryPickerChange = { choosingCategory = it },
                )
            else -> RouteLoadingScreen(
                insets(), R.string.finance_edit_entry, ::back,
                failed = original == CreateFinanceViewModel.OriginalState.FAILED,
                onRetry = vm::loadOriginal,
            )
        }
    }

    destination<FinanceCategoryForm>(nav) {
        val vm = hiltViewModel<CreateFinanceCategoryViewModel>(entry)
        WhileResumed {
            vm.container.sideEffectFlow.collect { effect ->
                when (effect) {
                    is CreateFinanceCategorySideEffect.Completed -> returnResult(
                        if (vm.editing) CATEGORY_EDIT_RESULT else CATEGORY_RESULT, effect.id
                    )
                }
            }
        }
        CreateFinanceCategoryScreen(vm, insets(), ::back)
    }
}

private fun Destination.editEntry(row: BookEntry, activity: MainActivity) {
    openFromUser(
        FinanceForm(row.category.state.name, row.finance.currency, row.day, row.category.id, row.finance.id),
        activity,
    )
}
