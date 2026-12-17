package com.breckneck.debtbook.core.navigation

import android.content.Context
import androidx.navigation.NavHostController
import com.breckneck.debtbook.finance.main.ExpenseShortcut

internal const val EXPENSE_SHORTCUT = "newExpenseFromHome"

internal fun NavHostController.openExpenseShortcut(context: Context) {
    val navigator = navigatorProvider.getNavigator(ScreenNavigator::class.java)
    // A currency or category picker can be sitting above the unfinished entry.
    fun editing() = navigator.backStack.value.any { entry ->
        with(entry.destination) {
            isScreen<FinanceForm>() || isScreen<FinanceCategoryForm>() || isScreen<FinanceCsvPreview>() ||
                isScreen<DebtForm>() || isScreen<AllocateRepayment>() || isScreen<GoalForm>() || isScreen<EditDebtPerson>() ||
                isScreen<SplitContribution>() || isScreen<ReminderEditor>()
        }
    }
    if (editing() || onboardingRoot() != null) return ExpenseShortcut.resumeDraft(context)
    if (navigator.backStack.value.firstOrNull()?.destination?.isScreen<Finances>() != true) {
        selectTab(MainTab.FINANCES)
    }
    if (editing()) return ExpenseShortcut.resumeDraft(context)
    if (currentDestination?.isScreen<Finances>() != true) popBackStack<Finances>(inclusive = false)
    currentBackStackEntry?.takeIf { it.destination.isScreen<Finances>() }
        ?.savedStateHandle?.set(EXPENSE_SHORTCUT, true)
}
