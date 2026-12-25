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

    @Test fun separatesInlineFromBottomWithoutDoubleCountingBannerImpressions() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = AdAnalytics { name, params -> events.add(name to params) }
        analytics.requested(AdFormat.InlineBanner, 0)
        analytics.loaded(AdFormat.InlineBanner, 0)
        analytics.impression(AdFormat.InlineBanner, AdScreen.Debts)
        analytics.impression(AdFormat.Banner, AdScreen.Debts)
        analytics.impression(AdFormat.Interstitial, AdScreen.Goals)
        assertEquals(listOf("ad_load_requested", "ad_load_success", "ad_impression", "ad_impression", "ad_impression"),
            events.map { it.first })
        assertEquals(listOf("inline", "inline", "inline", "bottom", null), events.map { it.second["placement"] })
        assertEquals(mapOf("distribution" to com.breckneck.debtbook.BuildConfig.DISTRIBUTION, "source" to "yandex",
            "experiment" to "inline_format_v1", "variant" to "banner",
            "ad_format" to "banner", "placement" to "inline", "screen" to "debts"), events[2].second)
    }

    @Test fun impressionsAndReplacementsUseTheCurrentStageWithoutExposingVisitDates() {
        val events = mutableListOf<Map<String, String>>()
        var audience = AdAudience(existing = false, stage = AdStage.Banner)
        val analytics = AdAnalytics(audience = { audience }) { _, params -> events.add(params) }
        analytics.impression(AdFormat.Banner, AdScreen.Finances)
        audience = AdAudience(existing = true, stage = AdStage.Inline)
        analytics.ownBanner(AdScreen.Debts)
        analytics.automatic(AdScreen.Goals, 1)
        analytics.impression(AdFormat.InlineBanner, AdScreen.Analytics)
        assertEquals("finance_analytics", events.last()["screen"])
        assertEquals(listOf("new", "existing", "existing", "existing"), events.map { it["ad_cohort"] })
        assertEquals(listOf("banner", "inline", "inline", "inline"), events.map { it["ad_stage"] })
        assertEquals(setOf("distribution", "ad_format", "placement", "source", "screen", "ad_cohort", "ad_stage",
            "experiment", "variant"),
            events.last().keys)
    }

    @Test fun unavailableReporterDoesNotBreakAds() {
        AdAnalytics { _, _ -> error("offline") }.threshold()
    }
}
