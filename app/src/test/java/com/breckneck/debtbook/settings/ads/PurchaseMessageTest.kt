package com.breckneck.debtbook.settings.ads

import com.breckneck.debtbook.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PurchaseMessageTest {
    private val available = RemoveAdsUiState(RemoveAdsStatus(PurchaseState.Available, 29_900), canPay = true)
    private val pending = available.copy(purchase = RemoveAdsStatus(PurchaseState.Pending, 29_900))

    @Test fun `show purchase terms only when a new purchase is available`() {
        assertEquals(R.string.remove_ads_purchase_type, available.purchaseMessage())
        assertNull(available.copy(purchase = RemoveAdsStatus(PurchaseState.Owned, 29_900)).purchaseMessage())
        assertEquals(R.string.remove_ads_unavailable, available.copy(canPay = false).purchaseMessage())
        assertEquals(R.string.remove_ads_moved, available.copy(purchase = RemoveAdsStatus(PurchaseState.Moved, 29_900)).purchaseMessage())
    }

    @Test fun `a price change keeps the pending order and its help action visible`() {
        val changed = pending.copy(message = R.string.remove_ads_price_changed)
        assertEquals(R.string.remove_ads_payment_unconfirmed, changed.purchaseMessage())
        assertEquals(R.string.remove_ads_price_changed, available.copy(message = changed.message).purchaseMessage())
    }

    @Test fun `a failed check takes priority over payment confirmation`() {
        val waiting = pending.copy(awaitingPaymentConfirmation = true)
        assertEquals(R.string.remove_ads_pending, waiting.purchaseMessage())
        assertEquals(R.string.remove_ads_payment_unconfirmed, pending.purchaseMessage())
        for (state in listOf(waiting, pending, available)) {
            val offline = state.copy(message = R.string.remove_ads_connection_error)
            assertEquals(R.string.remove_ads_connection_error, offline.purchaseMessage())
        }
    }
}
