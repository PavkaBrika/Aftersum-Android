package com.breckneck.debtbook.core.planning

import androidx.annotation.Keep
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.subscription.PlusOffer
import io.appmetrica.analytics.AppMetrica

@Keep
internal enum class PlusPlace { SETTINGS, LIMITS, PURCHASE, COMPARISON, WEEKLY, ORDERS, CHECKS, SPLIT, OVERVIEW }

@Keep
internal enum class PlanScreen(val place: PlusPlace? = null) {
    SETTINGS, BACKUP, DEBTS, DEBT_PERSON, REPAYMENT_ALLOCATION, FINANCES, GOALS, GOAL_DETAILS, SUBSCRIPTION_TOOLS(PlusPlace.SETTINGS),
    EXPENSE_COMPARISON(PlusPlace.COMPARISON), WEEKLY_COMPARISON(PlusPlace.WEEKLY), COMPARISON_DETAILS,
    MONTHLY_LIMITS(PlusPlace.LIMITS), LIMIT_DETAILS(PlusPlace.LIMITS), LIMIT_EDITOR,
    PURCHASE_CHECK(PlusPlace.PURCHASE), PURCHASE_LIMITS, LOAN_CHECKS(PlusPlace.CHECKS), CHECK_PAYMENT,
    CHECK_MESSAGE, CALENDAR, BOOK_ENTRY, DELETE_LIMIT, DELETE_ORDER, GOAL_CHOICES,
    GOAL_SPLIT(PlusPlace.SPLIT), WORK_ORDERS(PlusPlace.ORDERS), ORDER_DETAILS(PlusPlace.ORDERS),
    ORDER_EDITOR, ORDER_LINKS, PLUS, PLUS_RESTORE, PLUS_CANCEL, DEV_MENU, PLUS_PREVIEW,
    PLUS_EXAMPLE, PLUS_PREVIEW_EXAMPLE, AFTERSUM_FEATURES, FEATURE_EXAMPLE, FEATURE_APP_PICKER,
}

@Keep
internal enum class PlanAction {
    SHOW_EXAMPLES, SHOW_COMPARISON, PICK_APP, SHOW_SOURCES, HIDE_SOURCES,
    COMPARE_ALL, COMPARE_COINKEEPER, COMPARE_MONEY_PLANNER, COMPARE_SPENDEE, COMPARE_BAKI_FAST, COMPARE_AFFORDLY, COMPARE_WALLY,
    SOURCE_COINKEEPER, SOURCE_MONEY_PLANNER, SOURCE_SPENDEE, SOURCE_BAKI_FAST, SOURCE_AFFORDLY, SOURCE_WALLY,
    TOGGLE_CHECKS, TOGGLE_COMPARISON, TOGGLE_PURCHASE, TOGGLE_LIMITS, TOGGLE_ORDERS, TOGGLE_SPLIT, TOGGLE_WEEKLY,
    PIN_EXPENSE, COMPARE_BACKUP, OPEN_PLUS, OPEN_TOOLS, OPEN_LIMITS, OPEN_COMPARISON, OPEN_WEEK, OPEN_PURCHASE, OPEN_ORDERS, OPEN_CHECKS, OPEN_SPLIT,
    BACK, CLOSE, RETRY, CURRENCY, OPEN_ACTIONS, SELECT_CATEGORY, VIEW_CATEGORY, OPEN_ENTRY, EDIT_ENTRY, REPEAT_ENTRY, DELETE_ENTRY,
    NEW_LIMIT, EDIT_LIMIT, REMOVE_LIMIT, SELECT_LIMIT, SAVE_LIMIT, VIEW_LIMIT, CHOOSE_DATE, REMOVE_SELECTION, CHOOSE_LIMIT,
    ARCHIVE, RESTORE_GOAL, SHOW_ARCHIVE, HIDE_ARCHIVE, CHOOSE_FIRST, CHOOSE_SECOND, SELECT_GOAL, DISTRIBUTE, OPEN_GOAL,
    NEW_ORDER, OPEN_ORDER, RENAME_ORDER, REMOVE_ORDER, SAVE_ORDER, ATTACH, LINK, UNLINK,
    OPEN_ALLOCATION, SELECT_LOAN, DESELECT_LOAN, SAVE_ALLOCATION,
    OPEN_LOAN, POSTPONE, RETURN_TODAY, RECORD_PAYMENT, FULL_PAYMENT, SAVE_PAYMENT, DRAFT, COPY_DRAFT,
    MONTH, YEAR, AUTO_RENEW_ON, AUTO_RENEW_OFF, BUY, CONTINUE, REFRESH, RENEW, ABANDON,
    STOP_RENEWAL, CONFIRM_STOP, RESTORE, CONFIRM_RESTORE, COPY_CODE, HELP, TERMS,
    PREVIEW_CHECKS, PREVIEW_COMPARISON, PREVIEW_WEEKLY, PREVIEW_LIMITS, PREVIEW_PURCHASE,
    PREVIEW_ORDERS, PREVIEW_SPLIT, PREVIEW_ADS, PREVIEW_DEVICES, PREVIEW_OFFLINE, PREVIOUS_EXAMPLE, NEXT_EXAMPLE,
    CONFIRM_DELETE, DISMISS, CONFIRM_DATE, TEST_SUBSCRIPTION, PREVIEW_PLUS, NEXT_OFFER, DEMO_REMINDER, DEMO_EXPIRE,
}

/** A committed write has its own result, even if the user already left the sheet. */
internal enum class SavedPlan(
    val event: String,
    val screen: PlanScreen,
    val action: PlanAction,
    val source: PlusPlace? = null,
) {
    LIMIT("expense_limit_saved", PlanScreen.LIMIT_EDITOR, PlanAction.SAVE_LIMIT),
    LIMIT_CHOICE("limit_choice_saved", PlanScreen.MONTHLY_LIMITS, PlanAction.SELECT_LIMIT),
    ORDER("work_order_saved", PlanScreen.ORDER_EDITOR, PlanAction.SAVE_ORDER),
    LINK("order_link_saved", PlanScreen.ORDER_LINKS, PlanAction.LINK),
    SPLIT("goal_split_saved", PlanScreen.GOAL_SPLIT, PlanAction.DISTRIBUTE),
    ARCHIVE("goal_archive_saved", PlanScreen.GOAL_DETAILS, PlanAction.ARCHIVE),
    RESTORE("goal_archive_saved", PlanScreen.GOAL_DETAILS, PlanAction.RESTORE_GOAL),
    CHECK("loan_check_saved", PlanScreen.CALENDAR, PlanAction.CONFIRM_DATE, PlusPlace.CHECKS),
    TODAY("loan_check_saved", PlanScreen.LOAN_CHECKS, PlanAction.RETURN_TODAY),
}

private fun reportPlanEvent(name: String, params: Map<String, String>) {
    if (BuildConfig.APPMETRICA_API_KEY.isEmpty()) return
    AppMetrica.reportEvent(name, params)
    if (name == "plus_checkout_requested" || name == "plus_management_completed") AppMetrica.sendEventsBuffer()
}

internal class PlanEvents(
    val screen: PlanScreen,
    private val seen: ArrayList<String>,
    private val source: PlusPlace? = null,
    private val feature: PlanAction? = null,
    private val send: (String, Map<String, String>) -> Unit = ::reportPlanEvent,
) {
    private fun report(event: String, action: PlanAction? = null, extra: Map<String, String> = emptyMap()) {
        val fields = buildMap {
            put("screen", screen.name.lowercase())
            source?.let { put("placement", it.name.lowercase()) }
            feature?.let { put("feature", it.name.removePrefix("PREVIEW_").lowercase()) }
            action?.let { put("action", it.name.lowercase()) }
            putAll(extra)
        }
        try {
            send(event, fields)
        } catch (_: Exception) {
            // Analytics must not affect a purchase or a financial record.
        }
    }

    fun show() {
        // The finance pager owns its screen event.
        if (screen == PlanScreen.FINANCES || "shown" in seen) return
        seen += "shown"
        report("screen_shown")
    }

    fun visible(action: PlanAction) {
        if (action.name in seen) return
        show()
        seen += action.name
        report("action_shown", action)
        if (screen == PlanScreen.PLUS && action in setOf(PlanAction.BUY, PlanAction.CONTINUE) && "offer" !in seen) {
            seen += "offer"
            report("plus_offer_shown", action)
        }
    }

    fun press(action: PlanAction) = report("action_pressed", action)
    fun click(action: PlanAction, block: () -> Unit): () -> Unit = { press(action); block() }

    fun checkout(offer: PlusOffer, order: String?, failure: String? = null) {
        val event = when {
            failure != null -> "plus_checkout_error"
            order != null -> "plus_checkout_opened"
            else -> "plus_checkout_requested"
        }
        report(event, extra = buildMap {
            put("plan", offer.plan.id)
            put("renewal", if (offer.recurring) "automatic" else "manual")
            if (order != null) put("order_id", order)
            if (failure != null) put("category", failure)
        })
    }

    fun backupCompared() = report("backup_compared", PlanAction.COMPARE_BACKUP)

    fun result(action: PlanAction) = report("plus_management_completed", action)

    companion object {
        fun allocationSaved(multiple: Boolean, reporter: (String, Map<String, String>) -> Unit = ::reportPlanEvent) =
            PlanEvents(PlanScreen.REPAYMENT_ALLOCATION, arrayListOf(), send = reporter)
                .report("repayment_allocation_saved", PlanAction.SAVE_ALLOCATION,
                    mapOf("kind" to if (multiple) "multiple" else "single"))

        fun expenseShortcutPinned() = PlanEvents(PlanScreen.FINANCES, arrayListOf())
            .report("expense_shortcut_pinned", PlanAction.PIN_EXPENSE)

        fun expenseShortcutOpened(continued: Boolean) = PlanEvents(PlanScreen.FINANCES, arrayListOf())
            .report("expense_shortcut_opened", extra = mapOf("mode" to if (continued) "continue" else "new"))

        fun saved(write: SavedPlan, reporter: (String, Map<String, String>) -> Unit = ::reportPlanEvent) {
            PlanEvents(write.screen, arrayListOf(), write.source, send = reporter).report(write.event, write.action)
        }
    }
}

internal val LocalPlanEvents = staticCompositionLocalOf<PlanEvents?> { null }
internal val LocalOpenPlus = staticCompositionLocalOf<(PlusPlace) -> Unit> { {} }

@Composable
internal fun PlanTracking(
    screen: PlanScreen,
    source: PlusPlace? = null,
    visit: Int = 0,
    feature: PlanAction? = null,
    content: @Composable () -> Unit,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED
    val seen = key(visit) { rememberSaveable(screen, source, feature) { arrayListOf<String>() } }
    val events = remember(screen, source, feature, seen) { PlanEvents(screen, seen, source, feature) }
    LaunchedEffect(events, active) { if (active) events.show() }
    CompositionLocalProvider(LocalPlanEvents provides events.takeIf { active }, content = content)
}

/** Exclude fixed controls from the visible region of scrollable actions. */
internal val LocalPlanViewport = staticCompositionLocalOf<IntRange?> { null }

@Composable
internal fun Modifier.planExposure(action: PlanAction, enabled: Boolean = true): Modifier {
    val events = LocalPlanEvents.current
    val viewport = LocalPlanViewport.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(events, visible, enabled, action) {
        if (enabled && visible) events?.visible(action)
    }
    return onGloballyPositioned {
        val bounds = it.boundsInWindow()
        visible = !bounds.isEmpty && (viewport == null || !viewport.isEmpty() &&
            minOf(bounds.bottom, viewport.last.toFloat()) - maxOf(bounds.top, viewport.first.toFloat()) >=
                minOf(it.size.height / 2f, (viewport.last - viewport.first) / 2f))
    }
}

@Composable
internal fun planClick(action: PlanAction, block: () -> Unit): () -> Unit =
    LocalPlanEvents.current?.click(action, block) ?: block
