package com.breckneck.debtbook.core.navigation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.launch

@Composable
internal fun RefreshOnCalendarChange(active: Boolean, refresh: () -> Unit) {
    val context = LocalContext.current
    val latest by rememberUpdatedState(refresh)
    if (active) DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            private var day = LedgerDate.today()

            override fun onReceive(context: Context, intent: Intent) {
                // On API 23 a clock change can delay DATE_CHANGED past local midnight.
                val today = LedgerDate.today()
                val tick = intent.action == Intent.ACTION_TIME_TICK || intent.action == Intent.ACTION_DATE_CHANGED
                if (tick && today == day) return
                day = today
                latest()
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
}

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
            scope.content()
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
internal const val DEBTS_TAB_VISIT = "debtsTabVisit"
internal const val DEBT_LIST_CURRENCY = "debtListCurrency"
internal const val DEBT_PERSON_RESULT = "debtPersonChanged"
internal const val GOAL_EDIT_RESULT = "goalEdited"
