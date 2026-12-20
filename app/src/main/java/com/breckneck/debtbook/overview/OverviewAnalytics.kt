package com.breckneck.debtbook.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import com.breckneck.debtbook.BuildConfig
import io.appmetrica.analytics.AppMetrica

internal enum class SurfaceName {
    OVERVIEW, OVERVIEW_FINANCES, OVERVIEW_DEBTS, OVERVIEW_PERIOD, OVERVIEW_START, OVERVIEW_END
}

internal enum class Placement { BOTTOM_BAR, HEADER, URGENT_HEADER, EMPTY_HEADER, EMPTY_STATE,
    URGENT_DEBTS, URGENT_GOALS, GOAL_CARD, LIMIT_CARD, FINANCE_CARD, CROSS, DISMISS }

internal enum class Action {
    OPEN_OVERVIEW, OPEN_FINANCES, OPEN_DEBTS, OPEN_GOALS, ADD_EXPENSE, ADD_DEBT, ADD_GOAL,
    OPEN_LIMITS, VIEW_LIMIT, COMPARE_EXPENSES,
    OPEN_LOAN, OPEN_GOAL, EXPAND, COLLAPSE, RETRY, FINANCE_CURRENCIES, DEBT_CURRENCIES,
    CHOOSE_PERIOD, READ_CHART, SELECT_CURRENCY, PAYABLE, RECEIVABLE,
    MONTH, WEEK, THIRTY_DAYS, CUSTOM, START_DATE, END_DATE, APPLY, CANCEL, CLOSE,
}

internal class OverviewAnalytics(
    private val screen: SurfaceName,
    private val seen: ArrayList<String> = arrayListOf(),
    private val enabled: Boolean = BuildConfig.APPMETRICA_API_KEY.isNotEmpty(),
    private val send: (String, Map<String, String>) -> Unit = AppMetrica::reportEvent,
) {
    private fun report(event: String, action: Action? = null, placement: Placement? = null) {
        if (!enabled) return
        val params = buildMap {
            put("screen", screen.name.lowercase())
            if (action != null) put("action", action.name.lowercase())
            if (placement != null) put("placement", placement.name.lowercase())
        }
        try {
            send(event, params)
        } catch (_: Exception) {
            // A missing SDK or offline installation must not block navigation.
        }
    }

    fun show() {
        if ("screen" !in seen) {
            seen += "screen"
            report("screen_shown")
        }
    }

    fun visible(action: Action, placement: Placement?) {
        val key = "$action/$placement"
        if (key in seen) return
        show()
        seen += key
        report("action_shown", action, placement)
    }

    fun press(action: Action, placement: Placement? = null) = report("action_pressed", action, placement)
}

internal val LocalEvents = staticCompositionLocalOf<OverviewAnalytics?> { null }
internal val LocalClearance = compositionLocalOf { PaddingValues() }

@Composable
internal fun TrackOverview(
    screen: SurfaceName,
    active: Boolean,
    visit: Int = 0,
    content: @Composable () -> Unit,
) {
    val seen = key(screen, visit) { rememberSaveable { arrayListOf<String>() } }
    val events = remember(screen, visit) { OverviewAnalytics(screen, seen) }
    LaunchedEffect(events, active) { if (active) events.show() }
    CompositionLocalProvider(LocalEvents provides events.takeIf { active }, content = content)
}

@Composable
internal fun Modifier.exposure(action: Action, placement: Placement? = null, enabled: Boolean = true): Modifier {
    val events = LocalEvents.current
    val clearance = LocalClearance.current
    val coordinatesDensity = androidx.compose.ui.platform.LocalDensity.current.density
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(events, visible, action, placement, enabled) {
        if (visible && enabled) events?.visible(action, placement)
    }
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        val root = coordinates.findRootCoordinates()
        visible = !bounds.isEmpty && bounds.bottom > clearance.calculateTopPadding().value * coordinatesDensity &&
            bounds.top < root.size.height - clearance.calculateBottomPadding().value * coordinatesDensity
    }
}

@Composable
internal fun Modifier.action(
    action: Action,
    placement: Placement? = null,
    enabled: Boolean = true,
    interactions: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier {
    val events = LocalEvents.current
    return exposure(action, placement, enabled).clickable(enabled = enabled, role = Role.Button, interactionSource = interactions) {
        events?.press(action, placement)
        onClick()
    }
}
