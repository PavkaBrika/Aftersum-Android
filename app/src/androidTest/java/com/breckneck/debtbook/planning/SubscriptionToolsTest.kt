package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.clickSettingsRow
import org.junit.Test

class SubscriptionToolsTest : PlanningJourney() {
    private fun openTools(active: Boolean) {
        settings(legacyPlus = active)
        compose.clickSettingsRow(str(R.string.subscription_tools))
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
        org.junit.Assume.assumeTrue(BuildConfig.PLUS_ENABLED)
        openTools(false)
        visit(R.string.limits_title, "FinanceLimits")
        visit(R.string.orders_title, "FinanceOrders")
        visit(R.string.finance_comparison_title, "FinanceComparison")
        scrollTo(hasText(str(R.string.purchase_check)))
        act(R.string.purchase_check)
        compose.awaitRoute("Plus")
        text(R.string.plus_purchase)
        back()
        compose.awaitRoute("SubscriptionTools")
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
