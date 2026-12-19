package com.breckneck.debtbook.planning

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.subscription.PlusAccount
import com.breckneck.debtbook.core.subscription.PlusPlan
import com.breckneck.debtbook.core.subscription.preparePlusDemo
import com.breckneck.debtbook.core.subscription.upcomingCharge
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.debtbook.core.ui.clickSettingsRow
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import database.AppDataBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Run only in the separate demo package, never against the real checkout. */
class PlusDemoJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun ready(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(15_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return compose.onNode(matcher)
    }

    private fun title(id: Int) = ready(hasText(context.getString(id)))
    private fun button(tag: String) = ready(hasTestTag(tag) and isEnabled()).scrollIntoViewIfNeeded()
    private fun backTo(route: String) {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.awaitRoute(route)
    }

    @Test fun examplePersistsThroughRenewalCancellationAndExpiryWithoutCheckout() {
        assumeTrue(BuildConfig.PLUS_DEMO && BuildConfig.PLUS_ENABLED)
        assertTrue(BuildConfig.PAYMENTS_URL.isEmpty())
        assertTrue(BuildConfig.APPMETRICA_API_KEY.isEmpty())
        assertEquals("com.breckneck.debtbook.plusdemo", context.packageName)
        val monitor = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("https") }, null, true,
        )
        try {
            context.launchFromFirstRunLauncher()
            ready(hasTestTag("bottomTab-settings")).performClick()
            compose.awaitRoute("Settings")
            val dao = AppDataBase(context).appDao()
            val before = dao.getAllFinances()
            assertEquals(7, before.size)
            assertEquals(2, dao.getAllGoals().size)
            assertEquals(3, dao.getAllDebts().size)
            assertFalse(runBlocking { context.preparePlusDemo() })
            lateinit var account: PlusAccount
            onResumedLauncherActivity { account = it.plusAccount }
            assertFalse(account.isActive.value)
            compose.clickSettingsRow(context.getString(R.string.subscription_tools))
            compose.awaitRoute("SubscriptionTools")
            title(R.string.plus_plans).performClick()
            compose.awaitRoute("Plus")
            button("plus-month").assertIsSelected()
            button("plus-year").performClick()
            button("plusRenewal").assertIsOff().performClick().assertIsOn()
            // The first feature can be partly visible behind the pinned button at large text sizes.
            val example = button("plus-preview_checks").centerIn(ready(hasTestTag("plusScroll")))
            val checkout = button("plusBuy")
            assertTrue(example.fetchSemanticsNode().boundsInRoot.bottom <= checkout.fetchSemanticsNode().boundsInRoot.top)
            example.performClick()
            button("exampleBuy").assertIsDisplayed().performClick()
            title(R.string.plus_active)
            assertTrue(account.isActive.value)
            assertEquals(PlusPlan.YEAR, runBlocking { account.refresh() }.plan)
            button("demoReminder").performClick()
            title(R.string.dev_plus_overview)
            val upcoming = requireNotNull(runBlocking { account.refresh() }.upcomingCharge())
            assertEquals(79000, upcoming.price)
            backTo("SubscriptionTools")
            title(R.string.subscription_available)
            backTo("Settings")
            ready(hasTestTag("bottomTab-overview")).performClick()
            compose.awaitRoute("Overview")
            ready(hasTestTag("overviewRenewal")).performClick()
            compose.awaitRoute("Plus")
            title(R.string.plus_stop).scrollIntoViewIfNeeded().performClick()
            ready(hasText(context.getString(R.string.plus_stop)) and hasClickAction() and hasAnyAncestor(isDialog()))
                .scrollIntoViewIfNeeded().performClick()
            title(R.string.plus_cancelled)
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            assertTrue(account.isActive.value)
            assertFalse(runBlocking { account.refresh() }.renewing)
            assertEquals(upcoming.time, account.validUntil)
            button("demoExpire").performClick()
            title(R.string.plus_expired)
            assertFalse(account.isActive.value)
            button("plus-month").assertIsSelected()
            button("plusRenewal").assertIsOff()
            button("plusBuy").performClick()
            title(R.string.plus_active)
            assertEquals(PlusPlan.MONTH, runBlocking { account.refresh() }.plan)
            button("demoExpire").performClick()
            title(R.string.plus_expired)
            backTo("Overview")
            compose.onNodeWithTag("overviewRenewal").assertDoesNotExist()
            assertEquals(before, dao.getAllFinances())
            assertEquals(0, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
            finishLauncherActivities()
        }
    }
}
