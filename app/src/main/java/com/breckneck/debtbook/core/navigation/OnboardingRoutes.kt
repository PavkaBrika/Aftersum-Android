package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.OnboardingPage
import com.breckneck.debtbook.core.onboarding.OnboardingScreen
import com.breckneck.debtbook.settings.synchronization.OnboardingBackup
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate

internal fun NavGraphBuilder.onboardingDestinations(
    nav: NavController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
    animate: Boolean,
    navigationMotion: FirstRunNavigationMotion,
) {
    destination<OnboardingWelcome>(nav) {
        FirstRunScene(activity, insets(), animate, navigationMotion, OnboardingPage.WELCOME)
    }
    // Keep the old route IDs so a saved form can still return to its choice panel.
    destination<OnboardingChoice>(nav) {
        FirstRunScene(activity, insets(), animate, navigationMotion, OnboardingPage.CHOICE)
    }
    destination<OnboardingExample>(nav) {
        LaunchedEffect(entry) { back() }
    }
}

@Composable
private fun Destination.FirstRunScene(
    activity: MainActivity,
    insets: PaddingValues,
    animate: Boolean,
    navigationMotion: FirstRunNavigationMotion,
    startPage: OnboardingPage,
) {
    var page by rememberSaveable { mutableStateOf(startPage) }
    val resumed = isResumed()
    val panelProgress = LocalFirstRunPanelProgress.current
    fun complete(skipped: Boolean = false) {
        if (isCurrent) {
            if (skipped) {
                activity.entryAnalytics.onboardingSkipped()
                navigationMotion.skipFrom(entry.id)
            }
            activity.onboarding.skip()
            nav.finishOnboarding(MainTab.FINANCES)
        }
    }
    OnboardingBackup(
        vm = hiltViewModel(),
        activity = activity,
        insets = insets,
        enabled = page == OnboardingPage.RESTORE,
        onRestored = { complete() },
    ) { backup ->
        OnboardingScreen(
            window = activity.window,
            insets = insets,
            page = page,
            animate = animate,
            awaitSplash = activity::awaitWelcomeSplash,
            resumed = resumed,
            panelProgress = panelProgress,
            navigationMotion = navigationMotion,
            backup = backup,
            onWelcomeShown = activity.entryAnalytics::onboardingShown,
            onPage = { next ->
                if (isCurrent && next != page) {
                    if (page == OnboardingPage.WELCOME && next == OnboardingPage.CHOICE) {
                        activity.startTickVibration()
                    }
                    page = next
                }
            },
            onChoose = { choice ->
                if (isCurrent) {
                    activity.entryAnalytics.onboardingActionSelected(choice)
                    activity.startTickVibration()
                    open(choice.form(activity))
                }
            },
            onSkip = { complete(skipped = true) },
        )
    }
}

private fun EntryType.form(activity: MainActivity): Any = when (this) {
    EntryType.EXPENSE, EntryType.INCOME -> FinanceForm(
        categoryState = if (this == EntryType.EXPENSE) {
            FinanceCategoryState.EXPENSE.name
        } else {
            FinanceCategoryState.INCOME.name
        },
        currency = activity.getDefaultCurrency.execute(),
        day = LedgerDate.today(),
    )
    EntryType.DEBT -> DebtForm()
    EntryType.GOAL -> GoalForm()
}

internal fun NavDestination?.isOnboardingRoot() =
    this?.run { hasRoute<OnboardingWelcome>() || hasRoute<OnboardingChoice>() } == true

internal fun NavController.onboardingRoot() =
    navigatorProvider.getNavigator(ScreenNavigator::class.java)
        .backStack.value.firstOrNull()?.takeIf { it.destination.isOnboardingRoot() }

internal fun NavController.finishOnboarding(tab: MainTab) {
    val root = onboardingRoot() ?: return
    navigate(tab.route) {
        popUpTo(root.destination.id) { inclusive = true }
        launchSingleTop = true
    }
}
