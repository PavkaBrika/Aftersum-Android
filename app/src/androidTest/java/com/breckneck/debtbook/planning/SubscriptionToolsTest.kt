package com.breckneck.debtbook.planning

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import org.junit.Test

class SubscriptionToolsTest : PlanningJourney() {
    private fun openTools(active: Boolean) {
        subscription(active)
        val row = node(hasText(str(R.string.subscription_tools)) and hasClickAction()).performScrollTo()
        val bottom = node(hasTestTag("bottomTab-settings")).fetchSemanticsNode().boundsInRoot.top
        val rect = row.fetchSemanticsNode().boundsInRoot
        if (rect.bottom >= bottom) {
            // Settings scrolls behind the floating tabs. Bring the whole row above them before tapping.
            node(hasScrollAction() and hasAnyDescendant(hasText(str(R.string.subscription_tools))))
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, rect.height) }
        }
        row.performClick()
        compose.awaitRoute("SubscriptionTools")
        text(if (active) R.string.subscription_available else R.string.subscription_unavailable)
        capture(if (active) "subscription" else "free")
    }

    private fun visit(title: Int, route: String) {
        scrollTo(hasText(str(title)))
        act(title)
        compose.awaitRoute(route)
        act(R.string.back)
        compose.awaitRoute("SubscriptionTools")
    }

    @Test fun freeToolsAndSubscriberShortcutsRespectTheAccessSwitch() {
        openTools(false)
        visit(R.string.limits_title, "FinanceLimits")
        visit(R.string.orders_title, "FinanceOrders")
        visit(R.string.finance_comparison_title, "FinanceComparison")
        scrollTo(hasText(str(R.string.purchase_check)))
        text(R.string.purchase_check).assertHasNoClickAction()
        back()
        openTools(true)
        visit(R.string.purchase_check, "PurchaseCheck")
        visit(R.string.split_title, "SplitContribution")
        visit(R.string.loan_checks, "LoanChecks")
        scrollTo(hasText(str(R.string.subscription_ads)))
        back()
        compose.awaitRoute("Settings")
    }
}
