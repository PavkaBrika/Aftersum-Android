package com.breckneck.debtbook.core.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.toRoute
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.planning.PlanScreen
import com.breckneck.debtbook.core.planning.PlanTracking
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.common.registerCalendarListener
import com.breckneck.debtbook.core.MainActivity
import kotlinx.coroutines.launch

internal const val PLAN_TAB_VISIT = "planTabVisit"

internal inline fun <reified T : Any> NavGraphBuilder.destination(
    nav: NavController,
    crossinline content: @Composable Destination.() -> Unit,
) {
    val navigator = nav.navigatorProvider.getNavigator(ScreenNavigator::class.java)
    destination(ScreenNavigator.Builder(navigator, T::class) { entry, overlay ->
        val active = LocalRouteActive.current
        val lifecycle by entry.lifecycle.currentStateAsState()
        val scope = remember(nav, entry) { Destination(nav, entry) }
        Box(Modifier.fillMaxSize().testTag(T::class.simpleName.orEmpty())
            .semantics {
                testTagsAsResourceId = true
                this[RouteResumed] = active && lifecycle == Lifecycle.State.RESUMED
            }) {
            val metrics = remember(entry) {
                when (T::class) {
                    Settings::class -> PlanScreen.SETTINGS
                    Debts::class -> PlanScreen.DEBTS
                    DebtPerson::class -> PlanScreen.DEBT_PERSON
                    AllocateRepayment::class -> PlanScreen.REPAYMENT_ALLOCATION
                    Goals::class -> PlanScreen.GOALS
                    GoalDetails::class -> PlanScreen.GOAL_DETAILS
                    Finances::class -> PlanScreen.FINANCES
                    FinanceComparison::class -> if (entry.toRoute<FinanceComparison>().weekly) PlanScreen.WEEKLY_COMPARISON
                        else PlanScreen.EXPENSE_COMPARISON
                    FinanceLimits::class -> if (entry.toRoute<FinanceLimits>().categoryId > 0) PlanScreen.LIMIT_DETAILS
                        else PlanScreen.MONTHLY_LIMITS
                    FinanceOrders::class -> if (entry.toRoute<FinanceOrders>().orderId > 0) PlanScreen.ORDER_DETAILS
                        else PlanScreen.WORK_ORDERS
                    LoanChecks::class -> PlanScreen.LOAN_CHECKS
                    PurchaseCheck::class -> PlanScreen.PURCHASE_CHECK
                    SplitContribution::class -> PlanScreen.GOAL_SPLIT
                    AftersumFeatures::class -> PlanScreen.AFTERSUM_FEATURES
                    SubscriptionTools::class -> PlanScreen.SUBSCRIPTION_TOOLS.takeIf { BuildConfig.PLUS_ENABLED }
                    else -> null
                }
            }
            if (metrics == null) {
                scope.content()
            } else {
                val key = if (metrics == PlanScreen.FINANCES) FINANCE_TAB_VISIT else PLAN_TAB_VISIT
                PlanTracking(metrics, visit = entry.savedStateHandle[key] ?: 0) { scope.content() }
            }
            overlay()
        }
    })
}

internal val RouteResumed = SemanticsPropertyKey<Boolean>("RouteResumed")

internal val LocalRouteActive = compositionLocalOf { true }

@Composable
internal fun RouteBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled && LocalRouteActive.current, onBack = onBack)
}

internal class Destination(
    val nav: NavController,
    val entry: NavBackStackEntry,
) {
    val isCurrent get() = nav.currentBackStackEntry == entry
    val isFromOnboarding get() = nav.onboardingRoot() != null
    val entrySource get() = if (isFromOnboarding) EntrySource.ONBOARDING else EntrySource.MAIN

    fun back() {
        entry.lifecycleScope.launch {
            if (isCurrent) nav.popBackStack()
        }
    }

    fun open(route: Any, options: NavOptionsBuilder.() -> Unit = {}) {
        if (isCurrent) nav.navigate(route, options)
    }

    fun openFromUser(route: Any, activity: MainActivity) {
        if (!isCurrent) return
        nav.navigate(route)
        nav.currentBackStackEntry?.let(activity::onUserNavigation)
    }

    fun <T : Any> returnResult(key: String, value: T) {
        entry.lifecycleScope.launch {
            if (!isCurrent) return@launch
            nav.previousBackStackEntry?.savedStateHandle?.set(key, value)
            nav.popBackStack()
        }
    }

    // Start reads during entry. A predictive back preview is STARTED too, but isn't current.
    @Composable
    fun RefreshOnStart(refresh: () -> Unit) {
        if (LocalRouteActive.current) {
            LifecycleEventEffect(Lifecycle.Event.ON_START, entry) {
                if (isCurrent) refresh()
            }
        }
    }

    @Composable
    fun WhileResumed(block: suspend () -> Unit) {
        val currentBlock by rememberUpdatedState(block)
        DisposableEffect(entry) {
            val job = entry.lifecycleScope.launch {
                entry.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { currentBlock() }
            }
            onDispose { job.cancel() }
        }
    }

    @Composable
    fun OnCalendarChange(refresh: () -> Unit) {
        if (!isResumed()) return
        val context = LocalContext.current
        val currentRefresh by rememberUpdatedState(refresh)
        DisposableEffect(context) {
            val receiver = context.registerCalendarListener { currentRefresh() }
            onDispose { context.unregisterReceiver(receiver) }
        }
    }

    @Composable
    fun <T : Any> Result(key: String, consume: (T) -> Unit) {
        WhileResumed { entry.savedStateHandle.remove<T>(key)?.let(consume) }
    }

    @Composable
    fun isResumed(): Boolean {
        val state by entry.lifecycle.currentStateAsState()
        return state == Lifecycle.State.RESUMED
    }
}

internal const val CURRENCY_RESULT = "currencyResult"
internal const val CATEGORY_RESULT = "categoryResult"
internal const val DEBT_LIST_CURRENCY = "debtListCurrency"
internal const val DEBT_PERSON_RESULT = "debtPersonChanged"
internal const val GOAL_EDIT_RESULT = "goalEdited"
