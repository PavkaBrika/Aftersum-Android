package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentConfirmationWaitTest {
    @Test fun legacyPendingOrderWithoutCheckoutTimeDoesNotBlockPaywall() {
        assertEquals(0L, remainingPaymentConfirmationMillis(null, nowMillis = 1_000_000))
    }

    @Test fun checkoutStopsBlockingPaywallAtFifteenMinutes() {
        val started = 1_000_000L

        assertEquals(900_000L, remainingPaymentConfirmationMillis(started, nowMillis = started))
        assertEquals(1L, remainingPaymentConfirmationMillis(started, nowMillis = started + 899_999))
        assertEquals(0L, remainingPaymentConfirmationMillis(started, nowMillis = started + 900_000))
        assertEquals(0L, remainingPaymentConfirmationMillis(started, nowMillis = started + 43_200_000))
    }

    @Test fun futureCheckoutTimeDoesNotBlockPaywall() {
        assertEquals(0L, remainingPaymentConfirmationMillis(1_000_001, nowMillis = 1_000_000))
    }
}
