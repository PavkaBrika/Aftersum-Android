package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RobokassaRegionTest {
    @Test fun playOnlyOffersRobokassaForRussia() {
        assertTrue(supportsRobokassa(playBuild = true, playCountry = "RU"))
        for (country in listOf("US", "DE", "BY", "KZ", "VN", "ru", "", "ZZ", null)) {
            assertFalse(supportsRobokassa(playBuild = true, playCountry = country))
        }
    }

    @Test fun rustoreDoesNotRequireAPlayCountry() {
        assertTrue(supportsRobokassa(playBuild = false, playCountry = null))
    }
}
