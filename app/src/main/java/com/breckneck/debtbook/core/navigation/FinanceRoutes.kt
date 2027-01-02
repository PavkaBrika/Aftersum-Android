package com.breckneck.debtbook.core.navigation

import android.widget.Toast
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.overview.OverviewRange
import com.breckneck.debtbook.overview.PeriodChoice
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.finance.rememberFinanceTracking
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.finance.comparison.ExpenseComparisonScreen
import com.breckneck.debtbook.finance.comparison.ExpenseComparisonViewModel
import com.breckneck.debtbook.finance.limits.MonthlyLimitsScreen
import com.breckneck.debtbook.finance.limits.MonthlyLimitsViewModel
import com.breckneck.debtbook.finance.create.QuickFinanceSheet
import com.breckneck.debtbook.finance.financeMoney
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
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.main.EntrySearchScreen
import com.breckneck.debtbook.finance.main.FinanceAnalyticsScreen
import com.breckneck.debtbook.finance.main.FinanceAnalyticsViewModel
import com.breckneck.debtbook.finance.main.FinanceScreen
import com.breckneck.debtbook.finance.main.FinanceViewModel
import com.breckneck.debtbook.reminders.reminderAnalytics
import com.breckneck.debtbook.reminders.FinanceReminderOffer
import com.breckneck.debtbook.reminders.FinanceReminderSheet
import com.breckneck.debtbook.reminders.ReminderSection
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.reminders.ReminderKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val CATEGORY_EDIT_RESULT = "categoryEditResult"
private const val FINANCE_ENTRY_RESULT = "financeEntryResult"
internal const val FINANCE_TAB_VISIT = "financeTabVisit"
internal const val FINANCE_REMINDER_DIRECTION = "financeReminderDirection"
private const val CSV_IMPORT_RESULT = "csvImportResult"

private fun Finance.form(direction: FinanceCategoryState, action: FinanceEntryAction) = when (action) {
    FinanceEntryAction.EDIT -> FinanceForm(
        direction.name, currency, calendarDay ?: LedgerDate.fromDate(date), financeCategoryId, financeId = id,
    )
    FinanceEntryAction.REPEAT_TODAY -> FinanceForm(
        direction.name, currency, LedgerDate.today(), financeCategoryId, repeatFromId = id,
    )
}

internal fun NavGraphBuilder.financeDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
    visit: String,
    shareRange: (OverviewRange) -> Unit,
) {
    destination<Finances>(nav) {
        val vm = hiltViewModel<FinanceViewModel>(entry)
        val quick = hiltViewModel<CreateFinanceViewModel, CreateFinanceViewModel.Factory>(entry) {
            it.create(FinanceForm(FinanceCategoryState.EXPENSE.name, vm.defaultCurrency(), LedgerDate.today()), entrySource)
        }
        val quickOpen by quick.quickOpen.observeAsState(false)
        val accessible = LocalRouteActive.current && activity.canAccessApp()
        val active = accessible && isResumed()
        val sheetTracking = if (quickOpen) {
            rememberFinanceTracking(activity.entryAnalytics, EntryScreen.QUICK_ENTRY, active)
        } else null
        if (sheetTracking != null && accessible) {
            val shortcuts by vm.shortcuts.collectAsState()
            val key = quick.currency to requireNotNull(quick.direction.value)
            val amounts = shortcuts[key]?.amounts?.get(quick.categoryId.value).orEmpty()
            QuickFinanceSheet(quick, amounts, sheetTracking, onDismiss = {
                quick.closeQuickEntry()
                if (quick.takeSaveCompletion()) {
                    val result = requireNotNull(quick.entryResult)
                    vm.applyEntryResult(result)
                    vm.refresh()
                    activity.onboarding.recordCreated(FirstEntrySection.FINANCES)
                    activity.onRecordSaved(entry, ReminderKind.valueOf(result.direction.name), newFinanceEntry = true)
                }
            })
        }
        var choosingCsv by rememberSaveable { mutableStateOf(false) }
        var configuringReminder by rememberSaveable { mutableStateOf(false) }
        RefreshOnStart {
            entry.savedStateHandle.remove<String>(CURRENCY_RESULT)?.let(vm::setCurrency)
            entry.savedStateHandle.remove<CsvImportedPeriod>(CSV_IMPORT_RESULT)?.let(vm::applyImportedPeriod)
            entry.savedStateHandle.remove<FinanceEntryResult>(FINANCE_ENTRY_RESULT)?.let(vm::applyEntryResult)
            val request = entry.savedStateHandle.remove<FeedRequest>(OVERVIEW_RANGE)
            if (request != null) vm.showOverview(request.currency, request.range) else vm.refresh()
        }
        WhileResumed {
            database.AppDataBase(activity).bankDao().observeChanges().drop(1).collect {
                if (isCurrent) vm.refresh()
            }
        }
        HandleExpenseShortcut(activity, vm, quick)
        WhileResumed {
            // Notification resolution can finish after this tab has already resumed.
            val handle = entry.savedStateHandle
            handle.getStateFlow<String?>(FINANCE_REMINDER_DIRECTION, null).filterNotNull().collect { request ->
                vm.showReminderDirection(request.takeUnless { it == "TODAY" }?.let(FinanceCategoryState::valueOf))
                handle[FINANCE_REMINDER_DIRECTION] = null
            }
        }
        FinanceScreen(
            vm, insets(),
            onPeriodSelected = { period ->
                val days = period.days()
                val range = OverviewRange(days.start, days.endInclusive, PeriodChoice.CUSTOM)
                if (range.valid(LedgerDate.today())) shareRange(range)
            },
            analytics = activity.entryAnalytics,
            tabVisit = entry.savedStateHandle[FINANCE_TAB_VISIT] ?: 0,
            active = active && !quickOpen,
            onQuickAdd = quick::startQuickEntry,
            onAdd = { direction, day, currency ->
                openFromUser(FinanceForm(direction.name, currency, day), activity)
            },
            onOpenForm = { row, action -> openFromUser(row.entry.form(row.category.state, action), activity) },
            onCompare = {
                val summary = vm.summary.value
                val period = summary.period
                openFromUser(FinanceComparison(summary.currency, period.interval.name, period.day, period.endDay), activity)
            },
            onLimits = {
                val summary = vm.summary.value
                val monthDay = summary.period.takeIf { it.interval == FinanceInterval.MONTH }?.day
                openFromUser(FinanceLimits(summary.currency, monthDay = monthDay), activity)
            },
            onAnalytics = { direction ->
                val summary = vm.summary.value
                val period = summary.period
                openFromUser(FinanceAnalytics(direction.name, summary.currency, period.interval.name,
                    period.day, period.endDay), activity)
            },
            onCurrencyClick = { currency, available -> openFromUser(Currencies(currency, available), activity) },
            onSearch = {
                if (isCurrent) {
                    activity.entryAnalytics.actionPressed(EntryAction.OPEN_SEARCH)
                    openFromUser(EntrySearch, activity)
                }
            },
            onBanks = { openFromUser(Banks, activity) },
            onImportCsv = { choosingCsv = true },
            reminderOffer = { reveal ->
                FinanceReminderOffer(activity, isResumed(), visit, reveal) { configuringReminder = true }
            },
            claimAddTip = { activity.canAccessApp() && activity.onboarding.claimAddTip(FirstEntrySection.FINANCES) },
        )
        if (configuringReminder && LocalRouteActive.current && activity.canAccessApp()) {
            FinanceReminderSheet(activity, onDismiss = { configuringReminder = false })
        }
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

    destination<EntrySearch>(nav) {
        // The feed owns deletion state. Only search reads the entire ledger.
        val feed = remember(entry) { nav.getBackStackEntry(Finances) }
        val vm = hiltViewModel<FinanceViewModel>(feed)
        RefreshOnStart(vm::refreshSearch)
        val active = LocalRouteActive.current && activity.canAccessApp() && isResumed()
        EntrySearchScreen(vm, insets(), activity.entryAnalytics, active, ::back) { row, action ->
            openFromUser(row.entry.form(row.category.state, action), activity)
        }
    }

    destination<Banks>(nav) {
        val vm = androidx.lifecycle.viewmodel.compose.viewModel<com.breckneck.debtbook.finance.bank.BankViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::chooseCurrency)
        com.breckneck.debtbook.finance.bank.BanksScreen(
            vm, insets(), activity.entryAnalytics, isResumed() && activity.canAccessApp(),
            activity.statementRequest, { activity.statementRequest = null }, ::back,
            chooseCurrency = { openFromUser(Currencies(it), activity) },
            period = { returnResult(CSV_IMPORT_RESULT, it) },
        )
    }

    destination<FinanceCsvPreview>(nav) {
        val vm = hiltViewModel<FinanceCsvViewModel>(entry)
        val state by vm.state.collectAsState()
        LaunchedEffect(state is CsvImportState.Saved) {
            val saved = state as? CsvImportState.Saved
            if (saved != null) {
                activity.onboarding.recordCreated(FirstEntrySection.FINANCES)
                saved.periods.firstOrNull()?.let { activity.habitReminders.recordUse(
                    ReminderSection.FINANCE, ReminderKind.valueOf(it.direction.name),
                ) }
            }
        }
        FinanceCsvScreen(vm, insets(), ::back, analytics = activity.entryAnalytics) { returnResult(CSV_IMPORT_RESULT, it) }
    }

    destination<FinanceComparison>(nav) {
        val vm = hiltViewModel<ExpenseComparisonViewModel>(entry)
        val active = LocalRouteActive.current && isResumed() && activity.canAccessApp()
        RefreshOnCalendarChange(active, vm::refresh)
        RefreshOnStart(vm::refresh)
        ExpenseComparisonScreen(vm, insets(), ::back,
            active, activity.entryAnalytics,
        ) { finance, action ->
            openFromUser(finance.form(FinanceCategoryState.EXPENSE, action), activity)
        }
    }

    destination<FinanceLimits>(nav) {
        val vm = hiltViewModel<MonthlyLimitsViewModel>(entry)
        Result<String>(CURRENCY_RESULT, vm::selectCurrency)
        val active = LocalRouteActive.current && isResumed() && activity.canAccessApp()
        RefreshOnCalendarChange(active, vm::refresh)
        RefreshOnStart(vm::refresh)
        MonthlyLimitsScreen(
            vm, insets(), ::back, active,
            chooseCurrency = { openFromUser(Currencies(it), activity) },
            open = { openFromUser(FinanceLimits(it.currency, it.categoryId, vm.selectedMonth?.day), activity) },
            add = {
                val today = LedgerDate.today()
                val day = vm.selectedMonth?.entryDay(today) ?: today
                openFromUser(FinanceForm(FinanceCategoryState.EXPENSE.name, it.currency, day, it.categoryId), activity)
            },
            edit = { row, action -> openFromUser(row.form(FinanceCategoryState.EXPENSE, action), activity) },
        )
    }

    destination<FinanceAnalytics>(nav) {
        val vm = hiltViewModel<FinanceAnalyticsViewModel>(entry)
        val summary by vm.summary.collectAsState()
        RefreshOnStart(vm::refresh)
        FinanceAnalyticsScreen(summary, insets(), ::back, vm::refresh, vm::step, vm::select) {
            openFromUser(FinanceHistory(it.id, it.name, it.state.name, summary.currency,
                summary.period.day, summary.period.interval.name, summary.period.endDay), activity)
        }
    }

    destination<FinanceHistory>(nav) {
        val vm = hiltViewModel<FinanceDetailsViewModel>(entry)
        val snackbar = remember { SnackbarHostState() }
        val resources = LocalResources.current
        WhileResumed {
            val result = entry.savedStateHandle.get<FinanceEntryResult>(FINANCE_ENTRY_RESULT) ?: return@WhileResumed
            val saved = result.otherCategory ?: return@WhileResumed
            val message = if (result.direction == FinanceCategoryState.EXPENSE) R.string.finance_expense_saved_in
                else R.string.finance_income_saved_in
            // A full-screen ad can pause the history before the confirmation is visible.
            snackbar.showSnackbar(resources.getString(message, saved.amount.financeMoney(result.currency), saved.label))
            entry.savedStateHandle.remove<FinanceEntryResult>(FINANCE_ENTRY_RESULT)
        }
        fun openForm(form: FinanceForm) {
            entry.savedStateHandle.remove<FinanceEntryResult>(FINANCE_ENTRY_RESULT)
            openFromUser(form, activity)
        }
        RefreshOnStart(vm::refresh)
        WhileResumed {
            vm.history.first { it.categoryDeleted }
            back()
        }
        FinanceDetailsScreen(
            vm, insets(), ::back,
            snackbar = snackbar,
            addEnabled = isResumed(),
            onOpenForm = { finance, action -> openForm(finance.form(vm.direction, action)) },
            add = {
                val history = vm.history.value
                if (history.canAddEntry) {
                    val today = LedgerDate.today()
                    val day = history.period.entryDay(today)
                    openForm(FinanceForm(vm.direction.name, vm.currency, day, vm.categoryId))
                }
            },
        )
    }

    destination<FinanceForm>(nav) {
        val vm = hiltViewModel<CreateFinanceViewModel, CreateFinanceViewModel.Factory>(entry) {
            it.create(entry.toRoute(), entrySource)
        }
        val haptic = LocalHapticFeedback.current
        val original by vm.originalState.observeAsState()
        val saved by vm.saveState.observeAsState()
        val context = LocalContext.current
        val resources = LocalResources.current
        val active = LocalRouteActive.current
        val resumed = isResumed()
        val fromOnboarding = remember(entry) { isFromOnboarding }
        var confirmation by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(confirmation, saved) {
            if (saved == CreateFinanceViewModel.SaveState.SAVING) confirmation = null
            if (confirmation != null && saved == CreateFinanceViewModel.SaveState.IDLE) {
                delay(1800)
                confirmation = null
            }
        }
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
                val direction = result?.direction ?: requireNotNull(vm.direction.value)
                if (result != null) reminderAnalytics.saved(
                    ReminderSection.FINANCE, reminderExpense = vm.fromReminder && direction == FinanceCategoryState.EXPENSE,
                )
                activity.onRecordSaved(entry, ReminderKind.valueOf(direction.name), newFinanceEntry = result != null)
                val savedAmount = vm.savedForNextDraft
                val previous = nav.previousBackStackEntry
                val fromFeed = previous?.destination?.hasRoute<Finances>() == true
                val fromHistory = previous?.destination?.hasRoute<FinanceHistory>() == true
                if (savedAmount != null && result != null) {
                    if (fromFeed) {
                        previous.savedStateHandle[FINANCE_ENTRY_RESULT] = result
                    }
                    val message = if (direction == FinanceCategoryState.EXPENSE) R.string.finance_expense_saved
                        else R.string.finance_income_saved
                    val amount = savedAmount.financeMoney(result.currency)
                    vm.startNextDraft()
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    confirmation = resources.getString(message, amount)
                } else if (fromOnboarding && result != null) {
                    nav.finishOnboarding(MainTab.FINANCES)
                    nav.currentBackStackEntry?.savedStateHandle?.set(FINANCE_ENTRY_RESULT, result)
                } else if (result != null && (fromFeed || (fromHistory && result.otherCategory != null))) {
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
                    confirmation = confirmation,
                    formActive = active && resumed && !choosingCategory,
                    onSaveAnotherShown = activity.entryAnalytics::saveAnotherShown,
                    onSaveAnotherPressed = activity.entryAnalytics::saveAnotherPressed,
                    onCurrencyClick = { openFromUser(Currencies(it), activity) },
                    onAddCategory = { direction -> openFromUser(FinanceCategoryForm(direction.name), activity) },
                    onEditCategory = { category -> openFromUser(FinanceCategoryForm(category.state.name, category.id), activity) },
                    categoryPickerVisible = categoryPickerVisible,
                    onCategoryPickerChange = { choosingCategory = it },
                )
            else -> RouteLoadingScreen(
                insets(), if (vm.editing) R.string.finance_edit_entry else R.string.finance_repeat_today, ::back,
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
