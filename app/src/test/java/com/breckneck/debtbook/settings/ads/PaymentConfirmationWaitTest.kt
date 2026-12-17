package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentConfirmationWaitTest {
    @Test fun legacyPendingOrderWithoutCheckoutTimeDoesNotBlockPaywall() {
        assertEquals(0L, remainingPaymentConfirmationMillis(null, nowMillis = 1_000_000))
    }

    @Test fun checkoutStopsBlockingPaywallAtTenMinutes() {
        val started = 1_000_000L

        assertEquals(600_000L, remainingPaymentConfirmationMillis(started, nowMillis = started))
        assertEquals(570_000L, remainingPaymentConfirmationMillis(started, nowMillis = started + 30_000))
        assertEquals(1L, remainingPaymentConfirmationMillis(started, nowMillis = started + 599_999))
        assertEquals(0L, remainingPaymentConfirmationMillis(started, nowMillis = started + 600_000))
        assertEquals(0L, remainingPaymentConfirmationMillis(started, nowMillis = started + 43_200_000))
    }

    @Test fun futureCheckoutTimeDoesNotBlockPaywall() {
        assertEquals(0L, remainingPaymentConfirmationMillis(1_000_001, nowMillis = 1_000_000))
    }
}
