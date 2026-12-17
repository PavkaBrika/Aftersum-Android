package com.breckneck.debtbook.settings

import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.getFirstLinkBounds
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.ads.AdRemovalPrice
import com.breckneck.debtbook.settings.ads.CheckoutScreen
import com.breckneck.debtbook.settings.ads.PURCHASE_OFFER_URL
import com.breckneck.debtbook.settings.ads.PurchaseAnalytics
import com.breckneck.debtbook.settings.ads.PurchaseOfferLink
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class PurchaseOfferTest {
    @get:Rule val compose = createComposeRule()

    @Test fun paywallShowsQuotedPriceAndOpensOnlyTheOffer() = checkOffer(CheckoutScreen.Paywall)
    @Test fun purchaseScreenShowsQuotedPriceAndOpensOnlyTheOffer() = checkOffer(CheckoutScreen.PurchaseScreen)

    private fun checkOffer(screen: CheckoutScreen) {
        val app = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intents = mutableListOf<Intent>()
        val events = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val analytics = PurchaseAnalytics({ event, params -> events += event to params })
        val enabled = mutableStateOf(false)
        compose.setContent {
            val base = LocalContext.current
            val context = remember(base) {
                object : ContextWrapper(base) {
                    override fun startActivity(intent: Intent) { intents.add(intent) }
                }
            }
            CompositionLocalProvider(LocalContext provides context) {
                DebtBookTheme {
                    Column {
                        AdRemovalPrice(39_900)
                        PurchaseOfferLink(screen, analytics, enabled.value)
                    }
                }
            }
        }

        val price = app.getString(R.string.remove_ads_promo_price, "399")
        compose.onNodeWithText(app.getString(R.string.remove_ads_lifetime_price, price)).assertExists()
        compose.onNodeWithText(app.getString(R.string.remove_ads_device_limit)).assertExists()
        val html = app.getString(R.string.remove_ads_offer_consent, PURCHASE_OFFER_URL)
        val link = compose.onNodeWithText(AnnotatedString.fromHtml(html).text)
        assertNull(link.getFirstLinkBounds())
        compose.runOnIdle {
            assertEquals(0, events.size)
            enabled.value = true
        }
        compose.waitUntil(5_000) { events.isNotEmpty() }
        compose.runOnIdle { enabled.value = false }
        compose.runOnIdle { enabled.value = true }
        link.performFirstLinkClick()
        compose.runOnIdle {
            assertEquals(Intent.ACTION_VIEW, intents.single().action)
            assertEquals(PURCHASE_OFFER_URL, intents.single().dataString)
            val params = mapOf("screen" to screen.value, "action" to "open_offer")
            assertEquals(listOf("action_shown" to params, "action_pressed" to params), events.toList())
        }
    }
}
