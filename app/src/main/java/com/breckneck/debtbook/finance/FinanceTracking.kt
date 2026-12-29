package com.breckneck.debtbook.finance

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen

// Keep impressions outside the scrolling or collapsible content that can leave composition.
@Composable
internal fun rememberFinanceTracking(
    analytics: EntryAnalytics,
    screen: EntryScreen,
    active: Boolean,
): FinanceTracking {
    val shown = rememberSaveable { arrayListOf<String>() }
    return remember(analytics, screen, active) { FinanceTracking(analytics, screen, active, shown) }
}

internal class FinanceTracking(
    private val analytics: EntryAnalytics,
    private val screen: EntryScreen,
    private val active: Boolean,
    private val shown: MutableList<String>,
) {
    fun pressed(action: EntryAction) = analytics.actionPressed(action)

    // Ignore impressions on prefetched pages and outgoing charts. Keep the same visit on return.
    @Composable
    fun forPage(visible: Boolean): FinanceTracking =
        if (visible || !active) this else remember(this) { FinanceTracking(analytics, screen, false, shown) }

    @Composable
    fun visible(action: EntryAction? = null, enabled: Boolean = true): Modifier = observe(action, enabled, shown)

    // Each menu opening gets a new set of actions, but belongs to the current finance screen.
    @Composable
    fun menuAction(action: EntryAction): Modifier = observe(action, true, remember { arrayListOf() })

    @Composable
    private fun observe(action: EntryAction?, enabled: Boolean, actions: MutableList<String>): Modifier {
        var visible by remember { mutableStateOf(false) }
        val available = active && enabled && visible && LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(available, action, this) {
            if (!available) return@LaunchedEffect
            if (screen.eventValue !in shown) {
                shown.add(screen.eventValue)
                analytics.screenShown(screen)
            }
            if (action != null && action.impressionKey !in actions) {
                actions.add(action.impressionKey)
                analytics.actionShown(action)
            }
        }
        return Modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
    }
}
