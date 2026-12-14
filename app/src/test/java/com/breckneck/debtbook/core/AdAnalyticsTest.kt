package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdAnalyticsTest {
    @Test fun reportsNetworkImpressionsSeparatelyFromPromotionsAndLoads() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = AdAnalytics { name, params -> events.add(name to params) }
        val screen = AdScreen.Goals
        with(analytics) {
            requested(AdFormat.Banner, 0)
            loaded(AdFormat.Banner, 0)
            impression(AdFormat.Banner, screen)
            failed(AdFormat.Banner, null, 3, false)
            loaded(AdFormat.Banner, null)
            impression(AdFormat.Banner, screen)
            threshold()
            skipped(SkipReason.Loading, screen)
            showFailed(screen, true)
            impression(AdFormat.Interstitial, screen, 1)
            dismissed(screen, 1)
            ownBanner(screen)
            automatic(screen, 2)
        }
        assertTrue(events.all { it.second["distribution"] in setOf("play", "rustore") })
        assertTrue(events.all { it.second["ad_format"] in setOf("banner", "interstitial") })
        val impressions = events.filter { it.first == "ad_impression" }
        assertTrue(impressions.all { it.second["source"] == "yandex" })
        assertEquals(mapOf("banner" to 2, "interstitial" to 1), impressions.groupingBy { it.second["ad_format"] }.eachCount())
        assertEquals(listOf("ad_replaced_by_banner", "ad_replaced_by_paywall"),
            events.filter { it.second["source"] == "own" }.map { it.first })
        assertEquals("2", events.last().second["show_index"])
        assertEquals("refresh", events[4].second["load_type"])
        assertTrue(events.none { it.first in setOf("paywall_shown", "am_ad_revenue", "ad_impression_ads_sdk") })
    }

    @Test fun unavailableReporterDoesNotBreakAds() {
        AdAnalytics { _, _ -> error("offline") }.threshold()
    }
}
