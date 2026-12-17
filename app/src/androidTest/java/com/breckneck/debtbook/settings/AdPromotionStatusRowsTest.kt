package com.breckneck.debtbook.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdPromotionAvailability
import com.breckneck.debtbook.core.AdPromotionStatus
import com.breckneck.debtbook.core.AdRemovalPromotionSchedule
import com.breckneck.debtbook.core.InterstitialGate
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.dev.AdPromotionStatusRows
import org.junit.Rule
import org.junit.Test

class AdPromotionStatusRowsTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val status = mutableStateOf(
        AdPromotionStatus(
            schedule = AdRemovalPromotionSchedule(),
            availability = AdPromotionAvailability.Ready,
            checkoutPending = false,
            interstitialLoaded = true,
            interstitialGate = InterstitialGate.Ready,
            now = 1_700_000_000_000L,
        )
    )

    @Test fun firstSaveMovesBothRowsToWaitingForTheNextVisit() {
        showRows()
        val firstSave = context.getString(R.string.dev_ads_first_useful_visit)
        compose.onAllNodesWithText(firstSave).assertCountEquals(2)

        compose.runOnIdle {
            status.value = status.value.copy(schedule = status.value.schedule.copy(actionCompletedInVisit = true))
        }
        compose.onAllNodesWithText(firstSave).assertCountEquals(0)
        compose.onAllNodesWithText(context.getString(
            R.string.dev_ads_waiting_for_new_visit,
            AdRemovalPromotionSchedule.VISIT_GAP_MS / 60_000,
        )).assertCountEquals(2)
    }

    @Test fun bannerStatusChangesWhenShownAndPaywallExplainsTheBlock() {
        status.value = status.value.copy(
            schedule = AdRemovalPromotionSchedule(returningAfterUsefulVisit = true, promoteBannerInVisit = true)
        )
        showRows()
        assertStatus(R.string.dev_ads_banner_this_visit)
        assertStatus(R.string.dev_ads_autopaywall_banner_scheduled)

        compose.runOnIdle {
            status.value = status.value.copy(schedule = status.value.schedule.copy(sawPromoBannerInVisit = true))
        }
        assertStatus(R.string.dev_ads_banner_shown)
        assertStatus(R.string.dev_ads_autopaywall_banner_seen)
    }

    @Test fun pendingCheckoutBlocksAnOtherwiseReadyPaywall() {
        status.value = status.value.copy(
            schedule = AdRemovalPromotionSchedule(
                returningAfterUsefulVisit = true,
                actionCompletedInVisit = true,
                promoteBannerInVisit = false,
            ),
            checkoutPending = true,
        )
        showRows()
        assertStatus(R.string.dev_ads_autopaywall_checkout_pending)

        compose.runOnIdle { status.value = status.value.copy(checkoutPending = false) }
        assertStatus(R.string.dev_ads_autopaywall_ready)
    }

    @Test fun interstitialProgressUpdatesEvenWhenCheckoutIsUnavailable() {
        status.value = status.value.copy(
            availability = AdPromotionAvailability.CheckoutUnavailable,
            interstitialLoaded = false,
            interstitialGate = InterstitialGate.ActionsRemaining(1),
        )
        showRows()
        assertStatus(R.string.dev_ads_interstitial_status)
        val remaining = context.resources.getQuantityString(R.plurals.dev_ads_interstitial_actions_remaining, 1, 1)
        compose.onNodeWithText(remaining).assertExists()

        compose.runOnIdle { status.value = status.value.copy(interstitialGate = InterstitialGate.Ready) }
        compose.onNodeWithText(remaining).assertDoesNotExist()
        assertStatus(R.string.dev_ads_interstitial_pending)

        compose.runOnIdle { status.value = status.value.copy(retryPending = true) }
        assertStatus(R.string.dev_ads_interstitial_retry)
        compose.runOnIdle { status.value = status.value.copy(interstitialGate = InterstitialGate.Cooldown) }
        assertStatus(R.string.dev_ads_interstitial_cooldown)
        compose.runOnIdle {
            status.value = status.value.copy(
                interstitialLoaded = true, retryPending = false, interstitialGate = InterstitialGate.Ready,
            )
        }
        assertStatus(R.string.dev_ads_interstitial_ready)
    }

    private fun showRows() = compose.setContent {
        DebtBookTheme {
            Column { AdPromotionStatusRows(status.value, bannerPreview = false, paywallPreview = false) }
        }
    }

    private fun assertStatus(label: Int) {
        compose.onNodeWithText(context.getString(label)).assertExists()
    }
}
