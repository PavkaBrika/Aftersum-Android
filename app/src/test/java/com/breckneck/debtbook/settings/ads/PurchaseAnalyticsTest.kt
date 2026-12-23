package com.breckneck.debtbook.settings.ads

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Test

class PurchaseAnalyticsTest {
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private var flushes = 0
    private val analytics = PurchaseAnalytics({ name, params -> events += name to params }, { flushes++ })

    @Test fun `offer links identify their screen without reporting a purchase or URL`() {
        for (screen in CheckoutScreen.entries) {
            analytics.offerLink(screen, pressed = false)
            analytics.offerLink(screen, pressed = true)
        }
        val paywall = mapOf("screen" to "paywall", "action" to "open_offer")
        val purchase = mapOf("screen" to "purchase_screen", "action" to "open_offer")
        assertEquals(listOf(
            "action_shown" to paywall, "action_pressed" to paywall,
            "action_shown" to purchase, "action_pressed" to purchase,
        ), events)
        assertEquals(2, flushes)
    }

    @Test fun `transfer events never include codes or device details`() {
        analytics.transferShown()
        analytics.transferAction(TransferAction.Confirm, pressed = false)
        analytics.transferAction(TransferAction.Confirm, pressed = true)
        analytics.transferCompleted()
        val screen = mapOf("screen" to "purchase_transfer")
        val action = screen + ("action" to "transfer_access")
        assertEquals(listOf(
            "screen_shown" to screen,
            "action_shown" to action,
            "action_pressed" to action,
            "purchase_transferred" to action,
        ), events)
    }

    @Test fun `paywall show and explicit dismissal are recorded once per navigation entry`() {
        val first = SavedStateHandle()
        analytics.paywallShown(first, PaywallPlacement.Banner)
        analytics.paywallShown(first, PaywallPlacement.Banner)
        analytics.paywallDismissed(first, PaywallPlacement.Banner)
        analytics.paywallDismissed(first, PaywallPlacement.Banner)
        analytics.paywallShown(SavedStateHandle(), PaywallPlacement.Automatic)

        assertEquals(listOf(
            "paywall_shown" to mapOf("placement" to "banner"),
            "paywall_dismissed" to mapOf("placement" to "banner"),
            "paywall_shown" to mapOf("placement" to "automatic"),
        ), events)
    }

    @Test fun `browser return and restore are not a new eligible purchase screen`() {
        val entry = SavedStateHandle()
        analytics.purchaseScreenShown(entry, PurchaseScreenReason.BrowserReturn, null, PurchaseState.Pending, true)
        analytics.purchaseScreenShown(entry, PurchaseScreenReason.BrowserReturn, null, PurchaseState.Owned, true)
        analytics.purchaseScreenShown(SavedStateHandle(), PurchaseScreenReason.Restore, null, PurchaseState.Owned, false)
        analytics.purchaseScreenShown(SavedStateHandle(), PurchaseScreenReason.Settings, null, PurchaseState.Available, false)
        analytics.purchaseScreenShown(SavedStateHandle(), PurchaseScreenReason.Settings, null, PurchaseState.Available, true)

        assertEquals(listOf(
            "browser_return" to "pending", "restore" to "owned", "settings" to "unavailable", "settings" to "available",
        ), events.map { it.second.getValue("reason") to it.second.getValue("state") })
    }

    @Test fun `continuing from purchase screen keeps original placement and distinguishes launch from error`() {
        val attempt = CheckoutAttempt(PurchaseSource(CheckoutScreen.PurchaseScreen, PaywallPlacement.Banner), continuing = true)
        val context = mapOf("screen" to "purchase_screen", "placement" to "banner", "action" to "continue")
        analytics.purchaseClicked(attempt)
        analytics.checkoutError(attempt, CheckoutStage.Browser, CheckoutError.NoBrowser)
        analytics.checkoutOpened(CheckoutLink("not-for-analytics", "1234", attempt))

        assertEquals(listOf(
            "purchase_clicked" to context,
            "checkout_error" to context + mapOf("stage" to "browser", "category" to "no_browser"),
            "checkout_opened" to context + ("order_id" to "1234"),
        ), events)
        assertEquals(2, flushes)
    }
}
