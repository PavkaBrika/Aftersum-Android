package com.breckneck.debtbook.core

import com.breckneck.debtbook.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InlineAdExperimentTest {
    @Test fun bothDrawsSurviveReopeningWithoutDrawingAgain() {
        for (format in listOf(AdFormat.InlineBanner, AdFormat.InlineNative)) {
            var stored: String? = null
            val first = InlineAdExperiment.choose(null, { format == AdFormat.InlineNative }) {
                stored = it
                true
            }
            assertEquals(format, first)
            assertEquals(format.value, stored)
            assertEquals(first, InlineAdExperiment.choose(stored, { error("redraw") }) { error("rewrite") })
        }
    }

    @Test fun failedWritesAndInvalidAssignmentsDoNotStartAnExperiment() {
        assertNull(InlineAdExperiment.choose(null) { false })
        assertNull(InlineAdExperiment.choose("unknown") { error("rewrite") })
    }

    @Test fun unitsMatchTheBuildType() {
        if (BuildConfig.DEBUG) {
            assertEquals("demo-banner-yandex", BuildConfig.INLINE_BANNER_ID)
            assertEquals("demo-native-content-yandex", BuildConfig.INLINE_NATIVE_ID)
        } else {
            assertEquals("R-M-1753297-4", BuildConfig.INLINE_NATIVE_ID)
            assertEquals(true, BuildConfig.INLINE_BANNER_ID.startsWith("R-M-1753297-"))
        }
    }

    @Test fun exposureIsIndependentOfLoadingAndNativeFailuresHaveNoImpression() {
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics = AdAnalytics { name, params -> events.add(name to params) }
        val format = AdFormat.InlineNative
        analytics.eligible(format, AdScreen.Debts)
        analytics.requested(format, 0)
        analytics.loaded(format, 0)
        analytics.bindFailed(AdScreen.Debts)
        assertEquals(listOf("ad_inline_eligible", "ad_load_requested", "ad_load_success", "ad_inline_bind_failed"),
            events.map { it.first })
        analytics.impression(format, AdScreen.Debts)
        analytics.clicked(format, AdScreen.Debts)
        assertEquals("ad_inline_clicked", events.last().first)
        assertEquals(1, events.count { it.first == "ad_impression" })
        for ((_, params) in events) {
            assertEquals("inline_format_v1", params["experiment"])
            assertEquals("native", params["variant"])
            assertEquals("native", params["ad_format"])
            assertEquals("inline", params["placement"])
        }
        analytics.impression(AdFormat.Banner, AdScreen.Debts)
        assertNull(events.last().second["experiment"])
        assertNull(events.last().second["variant"])
    }
}
