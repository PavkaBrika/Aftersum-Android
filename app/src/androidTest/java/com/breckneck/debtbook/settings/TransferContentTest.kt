package com.breckneck.debtbook.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.ads.ActivatedDevice
import com.breckneck.debtbook.settings.ads.PurchaseAnalytics
import com.breckneck.debtbook.settings.ads.TransferContent
import com.breckneck.debtbook.settings.ads.TransferOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class TransferContentTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val first = ActivatedDevice("a", "Phone A", 1_700_000_000_000)
    private val second = ActivatedDevice("b", "Phone B", 1_700_001_000_000)
    private val events = mutableListOf<Pair<String, String?>>()
    private val analytics = PurchaseAnalytics({ event, params -> events += event to params["action"] })
    private var transferred: String? = null
    private val busy = mutableStateOf(false)

    private fun show(devices: List<ActivatedDevice>, retryAt: Long = 0) {
        compose.setContent {
            DebtBookTheme {
                Column {
                    TransferContent(
                        TransferOptions(devices, retryAt), enabled = !busy.value, busy = busy.value, error = null,
                        analytics = analytics, close = {}, onConfirm = { transferred = it },
                    )
                }
            }
        }
    }

    private fun confirm() = compose.onNodeWithText(context.getString(R.string.remove_ads_transfer_action))

    @Test fun purchaseRequiresChoiceAndExplicitConfirmation() {
        show(listOf(first, second))
        confirm().assertIsNotEnabled()
        compose.onNodeWithText(first.model).performClick()
        compose.onNodeWithText(second.model).performClick()
        assertNull(transferred)
        confirm().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(second.slot, transferred)
            assertEquals(1, events.count { it.first == "screen_shown" })
            assertEquals(1, events.count { it == ("action_shown" to "select_device") })
            assertEquals(2, events.count { it == ("action_pressed" to "select_device") })
            assertEquals(1, events.count { it == ("action_shown" to "transfer_access") })
        }
    }

    @Test fun singleGiftPhoneIsSelectedButStillRequiresConfirmation() {
        show(listOf(first))
        confirm().assertIsEnabled()
        assertNull(transferred)
        confirm().performClick()
        compose.runOnIdle { assertEquals(first.slot, transferred) }
    }

    @Test fun retryDoesNotRepeatImpressionsOrAcceptClicksWhileBusy() {
        show(listOf(first))
        confirm().performClick()
        compose.runOnIdle {
            transferred = null
            busy.value = true
        }
        confirm().assertIsNotEnabled().performClick()
        compose.runOnIdle {
            assertNull(transferred)
            busy.value = false
        }
        confirm().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(first.slot, transferred)
            assertEquals(1, events.count { it.first == "screen_shown" })
            assertEquals(1, events.count { it == ("action_shown" to "transfer_access") })
        }
    }

    @Test fun cooldownDoesNotOfferAnotherTransfer() {
        show(listOf(first), 1_900_000_000_000)
        confirm().assertDoesNotExist()
        compose.onNodeWithText(first.model).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.remove_ads_transfer_title)).assertExists()
    }
}
