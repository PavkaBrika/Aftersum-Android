package com.breckneck.debtbook.planning

import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.settings.ads.CheckoutScreen
import com.breckneck.debtbook.settings.ads.PaywallPlacement
import com.breckneck.debtbook.settings.ads.PurchaseSource
import com.breckneck.debtbook.settings.ads.PurchaseState
import com.breckneck.debtbook.settings.ads.RemoveAdsPurchase
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.subscription.PlusAccount
import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.subscription.PlusPlan
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.debtbook.core.ui.clickSettingsRow
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.settings.plus.price
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only for a disposable emulator with scripts/plus_test_server.py. No external checkout. */
class PlusJourneyTest : PlanningJourney() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun openTools() {
        assumeTrue(BuildConfig.PLUS_ENABLED && BuildConfig.DEBUG && BuildConfig.PAYMENTS_URL == "http://10.0.2.2:18765")
        settings()
        compose.clickSettingsRow(str(R.string.subscription_tools))
        compose.awaitRoute("SubscriptionTools")
    }

    private fun ready(tag: String) = node(hasTestTag(tag) and isEnabled())

    private fun fixture(path: String, invoice: String): String {
        val connection = URL(BuildConfig.PAYMENTS_URL + "/fixture/" + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 3000
            connection.readTimeout = 5000
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.outputStream.use { it.write("invoice=$invoice".toByteArray()) }
            assertEquals(200, connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText().trim() }
        } finally {
            connection.disconnect()
        }
    }

    @Test fun developerPreviewWorksOfflineAndCannotOpenCheckout() {
        assumeTrue(BuildConfig.PLUS_ENABLED)
        tab("settings")
        act(R.string.dev_menu)
        compose.awaitRoute("DevMenu")
        node(hasText(str(R.string.dev_plus_preview)) and hasClickAction()).performScrollTo().performClick()
        compose.awaitRoute("Plus")
        for (index in 1..8) {
            ready("plus-month").assertIsSelected()
            ready("plus-year").performScrollTo().performClick()
            ready("plusRenewal").performScrollTo().assertIsOff().performClick().assertIsOn()
            node(hasTestTag("plusBuy")).assertIsNotEnabled().assertTextContains(str(R.string.plus_buy, str(R.string.plus_auto_year, price(79000))))
            val next = str(R.string.dev_plus_next, index, 8)
            node(hasText(next) and hasClickAction()).performScrollTo().performClick()
        }
        text(R.string.plus_title)
        back()
        compose.awaitRoute("DevMenu")
    }

    @Test fun examplesPageWithoutChangingTheChosenOfferOrOpeningCheckout() {
        openTools()
        act(R.string.plus_plans)
        compose.awaitRoute("Plus")
        ready("plus-year").performScrollTo().performClick()
        ready("plusRenewal").performScrollTo().assertIsOff()
        val buyY = ready("plusBuy").assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val barY = ready("plusBack").fetchSemanticsNode().boundsInRoot.top
        ready("plusScroll").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
            it(0f, 10_000f)
        }
        val terms = text(R.string.plus_agreement).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("The checkout button must not cover the terms", terms.bottom <= buyY)
        ready("plusRestore").assertIsDisplayed()
        ready("plusBack").assertIsDisplayed().assertTop(barY)
        ready("plusBuy").assertIsDisplayed().assertTop(buyY)
        capture("plus-end")
        ready("plus-preview_checks").centerIn(ready("plusScroll")).performClick()
        val labels = listOf(
            R.string.loan_checks, R.string.finance_comparison_title, R.string.purchase_check, R.string.limits_title,
            R.string.plus_feature_orders, R.string.plus_feature_split, R.string.weekly_title,
            R.string.plus_feature_ads, R.string.plus_feature_devices, R.string.plus_feature_offline,
        )
        val pager = ready("plusExamples")
        val captures = mapOf(0 to "checks", 1 to "comparison", 5 to "split")
        for ((i, title) in labels.withIndex()) {
            node(hasText(str(title)) and hasAnyAncestor(isDialog())).assertIsDisplayed()
            ready("exampleBuy").assertIsDisplayed().assertTextContains(str(R.string.plus_connect, price(79000)))
            captures[i]?.let { name ->
                compose.mainClock.advanceTimeBy(6200)
                capture("plus-example-$name")
            }
            if (i < labels.lastIndex) {
                pager.performTouchInput {
                    if (i % 2 == 0) swipeLeft() else click(androidx.compose.ui.geometry.Offset(width * .9f, centerY))
                }
            }
        }
        pager.performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .1f, centerY)) }
        node(hasText(str(R.string.plus_feature_devices)) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        back()
        compose.waitUntil(8000) { compose.onAllNodes(hasTestTag("exampleClose")).fetchSemanticsNodes().isEmpty() }
        ready("plus-year").assertIsSelected()
        ready("plusRenewal").assertIsOff()
        ready("plus-preview_comparison").centerIn(ready("plusScroll")).performClick()
        ready("exampleClose").performClick()
        compose.waitUntil(8000) { compose.onAllNodes(hasTestTag("exampleClose")).fetchSemanticsNodes().isEmpty() }
        ready("plusBuy").assertTextContains(str(R.string.plus_buy, price(79000)))
        ready("plusBack").performClick()
        compose.awaitRoute("SubscriptionTools")
    }

    private fun SemanticsNodeInteraction.assertTop(y: Float) {
        assertEquals(y, fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun offerExplainsTheSelectedToolAndDoesNotAssumeConsent() {
        openTools()
        for ((key, title, caption) in listOf(
            Triple("checks", R.string.loan_checks, R.string.plus_checks),
            Triple("split", R.string.split_title, R.string.plus_split),
            Triple("purchase", R.string.purchase_check, R.string.plus_purchase),
        )) {
            scrollTo(hasText(str(title)))
            act(title)
            compose.awaitRoute("Plus")
            text(caption)
            ready("plusRenewal").assertIsOff()
            capture("plus-$key")
            back()
            compose.awaitRoute("SubscriptionTools")
        }
    }

    @Test fun aPlusRefundNeverRevokesASeparateAdRemovalPurchaseOrGift() {
        openTools()
        lateinit var account: PlusAccount
        lateinit var ads: RemoveAdsPurchase
        val app = context.applicationContext as App
        val initialAds = app.testAdsEnabled.value
        onResumedLauncherActivity {
            account = it.plusAccount
            ads = it.removeAdsPurchase
        }
        check(!account.isActive.value && !account.hasPending && !ads.owned.value)
        val offer = PlusOffer(PlusPlan.MONTH, 9900, false)
        val adSource = PurchaseSource(CheckoutScreen.PurchaseScreen, PaywallPlacement.Settings)
        try {
            onResumedLauncherActivity { app.setTestAdsEnabled(true) }
            for (gift in listOf(false, true)) {
                onResumedLauncherActivity { assertTrue(it.adsEnabled()) }
                val order = runBlocking { requireNotNull(account.checkout(offer, "settings").status.pending) }
                try {
                    fixture("result", order.number)
                    assertTrue(runBlocking { account.refresh() }.active)
                    onResumedLauncherActivity { assertFalse(it.adsEnabled()) }
                    assertFalse(ads.owned.value)
                    if (gift) {
                        val code = fixture("gift", order.number)
                        assertEquals(PurchaseState.Owned, runBlocking { ads.restore(code) }?.state)
                    } else {
                        val purchase = runBlocking { ads.startCheckout(29900, adSource) }
                        assertEquals(PurchaseState.Pending, purchase.state)
                        fixture("result", requireNotNull(purchase.order).number)
                        assertEquals(PurchaseState.Owned, runBlocking { ads.status() }.state)
                    }
                } finally {
                    fixture("refund", order.number)
                    runBlocking { account.refresh() }
                }
                assertFalse(account.isActive.value)
                assertTrue(ads.owned.value)
                onResumedLauncherActivity { assertFalse(it.adsEnabled()) }
                runBlocking { ads.resetTestPurchase() }
                onResumedLauncherActivity { assertTrue(it.adsEnabled()) }
            }
        } finally {
            onResumedLauncherActivity { app.setTestAdsEnabled(initialAds) }
            runBlocking { ads.resetTestPurchase() }
        }
    }

    @Test fun overviewShowsAnUpcomingChargeUntilRenewalIsStopped() {
        openTools()
        lateinit var account: PlusAccount
        onResumedLauncherActivity { account = it.plusAccount }
        check(!account.isActive.value && !account.hasPending)
        val order = runBlocking { requireNotNull(account.checkout(PlusOffer(PlusPlan.MONTH, 9900, true), "settings").status.pending) }
        try {
            fixture("result", order.number)
            assertTrue(runBlocking { account.refresh() }.renewing)
            back()
            compose.awaitRoute("Settings")
            tab("overview")
            node(hasTestTag("overviewList"))
            compose.onNodeWithTag("overviewRenewal").assertDoesNotExist()
            fixture("upcoming", order.number)
            val verified = runBlocking { account.refresh() }
            val date = com.breckneck.debtbook.settings.plus.paymentDate(verified.validUntil)
            val row = ready("overviewRenewal")
            row.assertTextContains(str(R.string.plus_next_payment, price(9900), date))
            capture("renewal")
            row.performClick()
            compose.awaitRoute("Plus")
            text(R.string.plus_active)
            act(R.string.plus_stop)
            node(hasText(str(R.string.plus_stop)) and hasClickAction() and hasAnyAncestor(isDialog())).scrollIntoViewIfNeeded().performClick()
            text(R.string.plus_cancelled)
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            assertTrue(account.isActive.value)
            assertEquals(verified.validUntil, account.validUntil)
            back()
            compose.awaitRoute("Overview")
            node(hasTestTag("overviewList"))
            compose.onNodeWithTag("overviewRenewal").assertDoesNotExist()
        } finally {
            fixture("refund", order.number)
            runBlocking { account.refresh() }
        }
    }

    @Test fun signedResultUnlocksPlusAndStoppingRenewalKeepsThePaidPeriod() {
        openTools()
        lateinit var account: PlusAccount
        onResumedLauncherActivity { account = it.plusAccount }
        check(!account.isActive.value && !account.hasPending) { "Use a fresh disposable emulator" }
        val browser = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("https") }, null, true,
        )
        var invoice: String? = null
        try {
            act(R.string.plus_plans)
            compose.awaitRoute("Plus")
            ready("plus-month").assertIsSelected()
            capture("plus")
            ready("plusRenewal").performScrollTo().assertIsOff().performClick()
            ready("plus-year").performScrollTo().performClick().assertIsSelected()
            ready("plusRenewal").performScrollTo().assertIsOff().performClick().assertIsOn()
            ready("plusBuy").assertTextContains(str(R.string.plus_buy, str(R.string.plus_auto_year, price(79000))))
            compose.mainClock.advanceTimeBy(600)
            instrumentation.uiAutomation.waitForIdle(750, 3500)
            capture("plus-year")
            ready("plusBuy").assertIsDisplayed().performClick()
            text(R.string.plus_pending)
            compose.waitUntil(8000) { browser.hits == 1 }
            assertFalse(account.isActive.value)
            val order = requireNotNull(runBlocking { account.refresh() }.pending)
            assertTrue(order.recurring)
            assertEquals(PlusPlan.YEAR, order.plan)
            assertEquals(79000, order.price)
            invoice = order.number
            fixture("result", order.number)
            fixture("result", order.number)
            act(R.string.remove_ads_check)
            text(R.string.plus_active)
            assertTrue(account.isActive.value)
            val until = account.validUntil
            assertTrue(runBlocking { account.refresh() }.renewing)

            val replacement = fixture("recover", order.number)
            // Support rotated the key while this phone still shows an active mandate.
            act(R.string.plus_stop)
            node(hasText(str(R.string.plus_stop)) and hasClickAction() and hasAnyAncestor(isDialog())).scrollIntoViewIfNeeded().performClick()
            text(R.string.plus_code_replaced)
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText(str(R.string.plus_cancelled)).assertDoesNotExist()
            compose.onNodeWithTag("plusBuy").assertDoesNotExist()
            assertFalse(account.isActive.value)
            ready("plusRestore").centerIn(ready("plusScroll")).performClick()
            node(hasSetTextAction()).performTextReplacement("wrong")
            act(R.string.remove_ads_restore_action)
            text(R.string.plus_wrong_code)
            node(hasSetTextAction()).performTextReplacement(replacement)
            act(R.string.remove_ads_restore_action)
            text(R.string.plus_transfer_select)
            node(hasText(str(R.string.remove_ads_transfer_action)) and hasClickAction()).assertIsNotEnabled()
            node(hasText("Fixture 2") and hasClickAction()).scrollIntoViewIfNeeded().performClick()
            capture("plus-transfer")
            act(R.string.remove_ads_transfer_action)
            text(R.string.plus_restored)
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            assertTrue(account.isActive.value)
            assertEquals(until, account.validUntil)
            act(R.string.plus_stop)
            node(hasText(str(R.string.plus_stop)) and hasClickAction() and hasAnyAncestor(isDialog())).scrollIntoViewIfNeeded().performClick()
            text(R.string.plus_cancelled)
            assertFalse(runBlocking { account.refresh() }.renewing)
            assertEquals(until, account.validUntil)
            assertTrue(account.isActive.value)
            back()
            compose.awaitRoute("SubscriptionTools")
            text(R.string.subscription_available)
            scrollTo(hasText(str(R.string.loan_checks)))
            act(R.string.loan_checks)
            compose.awaitRoute("LoanChecks")
            text(R.string.checks_today)
            back()
            compose.awaitRoute("SubscriptionTools")
            fixture("refund", order.number)
            invoice = null
            assertEquals("refunded", runBlocking { account.refresh() }.state)
            scrollTo(hasText(str(R.string.subscription_unavailable)))
            text(R.string.subscription_unavailable).assertIsDisplayed()
            assertFalse(account.isActive.value)
            assertEquals(1, browser.hits)
        } finally {
            instrumentation.removeMonitor(browser)
            invoice?.let { fixture("refund", it) }
            runBlocking {
                if (account.hasPending) account.cancel()
                account.refresh()
            }
        }
    }
}
