package com.breckneck.debtbook.core.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.finance.create.CreateFinanceViewModel
import com.breckneck.debtbook.finance.main.FinanceViewModel
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.flow.first

private const val EXPENSE_SHORTCUT = "newExpenseFromHome"
private const val DRAFT_OPEN = "expenseShortcutDraftOpen"

// A modal editor does not have a separate destination. Keep its draft with its back stack entry.
@Composable
internal fun KeepDraftOnShortcut(open: Boolean) {
    val entry = LocalLifecycleOwner.current as? NavBackStackEntry ?: return
    LaunchedEffect(entry, open) { entry.savedStateHandle[DRAFT_OPEN] = open }
}

private fun MainActivity.resumeDraft() {
    Toast.makeText(this, R.string.expense_shortcut_continue, Toast.LENGTH_LONG).show()
    entryAnalytics.expenseShortcutOpened(continued = true)
}

internal fun NavHostController.openExpenseShortcut(activity: MainActivity) {
    val navigator = navigatorProvider.getNavigator(ScreenNavigator::class.java)
    // A currency or category picker can be sitting above the unfinished entry.
    fun editing() = navigator.backStack.value.any { entry ->
        with(entry.destination) {
            isScreen<FinanceForm>() || isScreen<FinanceCategoryForm>() || isScreen<FinanceCsvPreview>() || isScreen<Banks>() ||
                isScreen<DebtForm>() || isScreen<GoalForm>() || isScreen<EditDebtPerson>() ||
                isScreen<ReminderEditor>() || entry.savedStateHandle.get<Boolean>(DRAFT_OPEN) == true
        }
    }
    if (editing() || onboardingRoot() != null) return activity.resumeDraft()
    if (!navigator.backStack.value.first().destination.isScreen<Finances>()) {
        selectTab(MainTab.FINANCES)
        if (editing()) return activity.resumeDraft()
    }
    if (currentDestination?.isScreen<Finances>() != true) popBackStack<Finances>(inclusive = false)
    currentBackStackEntry?.takeIf { it.destination.isScreen<Finances>() }
        ?.savedStateHandle?.set(EXPENSE_SHORTCUT, true)
}

@Composable
internal fun Destination.HandleExpenseShortcut(
    activity: MainActivity,
    vm: FinanceViewModel,
    quick: CreateFinanceViewModel,
) {
    WhileResumed {
        val handle = entry.savedStateHandle
        handle.getStateFlow(EXPENSE_SHORTCUT, false).collect { requested ->
            if (!requested || !isCurrent || !activity.canAccessApp()) return@collect
            val summary = vm.summary.first { !it.loading }
            if (!isCurrent || !activity.canAccessApp()) return@collect
            handle[EXPENSE_SHORTCUT] = false
            if (quick.quickOpen.value == true) {
                activity.resumeDraft()
            } else {
                val currency = if (summary.hasEntries) summary.currency else vm.defaultCurrency()
                open(FinanceForm(FinanceCategoryState.EXPENSE.name, currency, LedgerDate.today(), fromShortcut = true))
                activity.entryAnalytics.expenseShortcutOpened(continued = false)
            }
        }
    }
}
