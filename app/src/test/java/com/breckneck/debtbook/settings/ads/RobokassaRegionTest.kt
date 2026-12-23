package com.breckneck.debtbook.settings.ads

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RobokassaRegionTest {
    @Test fun deviceLanguageNeverChangesPlayCountryEligibility() {
        val original = java.util.Locale.getDefault()
        try {
            for (tag in listOf("ar-EG", "es-MX", "ru-RU", "hi-IN", "id-ID", "tr-TR")) {
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(tag))
                assertTrue(supportsRobokassa(true, "RU"))
                assertFalse(supportsRobokassa(true, "MX"))
                assertFalse(supportsRobokassa(true, null))
                assertTrue(supportsRobokassa(false, null))
            }
        } finally {
            java.util.Locale.setDefault(original)
        }
    }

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
