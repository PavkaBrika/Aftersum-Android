package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntryChoice
import com.breckneck.debtbook.core.onboarding.OnboardingScreen
import com.breckneck.debtbook.debt.details.DebtExampleScreen
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate

internal fun NavGraphBuilder.onboardingDestinations(
    nav: NavController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
) {
    destination<OnboardingChoice>(nav) {
        OnboardingScreen(
            insets = insets(),
            onChoose = { choice ->
                val route = when (choice) {
                    FirstEntryChoice.EXPENSE, FirstEntryChoice.INCOME -> FinanceForm(
                        categoryState = if (choice == FirstEntryChoice.EXPENSE) {
                            FinanceCategoryState.EXPENSE.name
                        } else {
                            FinanceCategoryState.INCOME.name
                        },
                        currency = activity.getDefaultCurrency.execute(),
                        day = LedgerDate.today(),
                    )
                    FirstEntryChoice.DEBT -> DebtForm()
                    FirstEntryChoice.GOAL -> GoalForm()
                }
                open(route)
            },
            onExample = { open(OnboardingExample) },
            onSkip = {
                if (isCurrent) {
                    activity.onboarding.skip()
                    nav.finishOnboarding(MainTab.FINANCES)
                }
            },
        )
    }
    destination<OnboardingExample>(nav) {
        DebtExampleScreen(
            hostInsets = insets(),
            onBack = ::back,
            onCreateDebt = {
                open(DebtForm()) {
                    popUpTo<OnboardingExample> { inclusive = true }
                }
            },
        )
    }
}

internal fun NavController.finishOnboarding(tab: MainTab) {
    navigate(tab.route) {
        popUpTo<OnboardingChoice> { inclusive = true }
        launchSingleTop = true
    }
}
