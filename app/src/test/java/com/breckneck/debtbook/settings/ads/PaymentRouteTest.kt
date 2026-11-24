package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentRouteTest {
    @Test fun playEnablesRobokassaOnlyForRussia() {
        assertEquals(PaymentRoute.Robokassa, paymentRoute(playBuild = true, playCountry = "RU"))
        for (country in listOf("US", "DE", "BY", "KZ", "VN")) {
            assertEquals(PaymentRoute.GooglePlay, paymentRoute(playBuild = true, playCountry = country))
        }
        for (country in listOf(null, "", "ru", "ZZ", "RU-RU")) {
            assertEquals(PaymentRoute.Unavailable, paymentRoute(playBuild = true, playCountry = country))
        }
    }

    @Test fun rustoreUsesRobokassaWithoutPlayCountry() {
        assertEquals(PaymentRoute.Robokassa, paymentRoute(playBuild = false, playCountry = null))
        assertEquals(PaymentRoute.Robokassa, paymentRoute(playBuild = false, playCountry = "DE"))
    }
}
