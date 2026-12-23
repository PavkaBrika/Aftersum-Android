package com.breckneck.debtbook.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.ads.CheckoutScreen
import com.breckneck.debtbook.settings.ads.PurchaseAnalytics
import com.breckneck.debtbook.settings.ads.PurchaseMessage
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PaymentNoticeTest {
    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
    private val analytics = PurchaseAnalytics({ name, params -> events += name to params })
    private val enabled = mutableStateOf(false)
    private val message = mutableStateOf<Int?>(R.string.remove_ads_connection_error)
    private var opened = 0

    private fun show(screen: CheckoutScreen, scroll: Boolean = false) {
        compose.setContent {
            DebtBookTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (scroll) Spacer(Modifier.height(1600.dp))
                    PurchaseMessage(message.value, screen, analytics, enabled.value) { opened++ }
                }
            }
        }
    }

    private fun help() = compose.onNodeWithText(context.getString(R.string.remove_ads_payment_problem))

    @Test fun connectionErrorOnlyReportsVisibleHelpAndOneTap() {
        show(CheckoutScreen.Paywall, scroll = true)
        help().assertIsNotEnabled()
        compose.runOnIdle { enabled.value = true }
        compose.runOnIdle { assertEquals(0, events.size) }
        help().performScrollTo()
        compose.waitUntil(5_000) { events.isNotEmpty() }
        help().performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            val params = mapOf("screen" to "paywall", "action" to "open_payment_help")
            assertEquals(listOf("action_shown" to params, "action_pressed" to params), events.toList())
        }
    }

    @Test fun statusChangesAndRetriesDoNotRepeatHelpImpression() {
        show(CheckoutScreen.PurchaseScreen)
        help().assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(0, events.size)
            enabled.value = true
        }
        compose.waitUntil(5_000) { events.isNotEmpty() }
        for (next in listOf(null, R.string.remove_ads_pending, R.string.remove_ads_payment_unconfirmed)) {
            compose.runOnIdle { message.value = next }
            compose.waitForIdle()
            if (next == null) help().assertDoesNotExist()
            else compose.onNodeWithText(context.getString(next)).assertExists()
        }
        help().performClick()
        compose.runOnIdle {
            assertEquals(1, opened)
            val params = mapOf("screen" to "purchase_screen", "action" to "open_payment_help")
            assertEquals(listOf("action_shown" to params, "action_pressed" to params), events.toList())
        }
    }
}
