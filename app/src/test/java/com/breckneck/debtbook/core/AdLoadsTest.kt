package com.breckneck.debtbook.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AdLoadsTest {
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private val analytics = AdAnalytics { name, params -> events.add(name to params) }

    @Test fun delaysAreRelativeAndActionsCannotBypassTimers() = runTest {
        val times = mutableListOf<Long>()
        val loads = AdLoads(this, analytics, AdFormat.Interstitial, { true }) {
            times.add(currentTime)
            it.failed(7)
            it.failed(7)
        }
        loads.foreground(true)
        loads.request()
        repeat(50) {
            loads.request()
            advanceTimeBy(1_000)
        }
        advanceUntilIdle()
        assertEquals(listOf(0L, 5_000L, 20_000L, 50_000L), times)
        val errors = events.filter { it.first == "ad_load_failed" }.map { it.second }
        assertEquals(listOf("0", "1", "2", "3"), errors.map { it["attempt"] })
        assertEquals(listOf("true", "true", "true", "false"), errors.map { it["will_retry"] })
        assertFalse(loads.busy)
        loads.request()
        assertEquals(5, times.size)
        loads.cancel()
        advanceUntilIdle()
        assertEquals(5, times.size)
    }

    @Test fun successEndsSeriesAtAnyStep() = runTest {
        for (success in 0..3) {
            var calls = 0
            val loads = AdLoads(this, analytics, AdFormat.Banner, { true }) {
                if (calls++ == success) assertTrue(it.loaded()) else it.failed(1)
            }
            loads.foreground(true)
            loads.request()
            advanceUntilIdle()
            assertEquals(success + 1, calls)
            assertFalse(loads.busy)
        }
    }

    @Test fun disablingAdsDuringNetworkLoadsRejectsLateAndRepeatedCallbacks() = runTest {
        var placement = BannerPlacement.BottomAndInline
        val pending = mutableListOf<AdLoads.Request>()
        val bottom = AdLoads(this, analytics, AdFormat.Banner, { placement.hasBottomAd }) { pending += it }
        val inline = AdLoads(this, analytics, AdFormat.InlineBanner, { placement.hasInlineAd }) { pending += it }
        val native = AdLoads(this, analytics, AdFormat.InlineNative, { placement.hasInlineAd }) { pending += it }
        val slots = listOf(bottom, inline, native)
        slots.forEach { it.foreground(true); it.request() }
        assertEquals(3, pending.size)

        placement = BannerPlacement.Hidden
        pending.forEach { request ->
            assertFalse(request.loaded())
            assertFalse(request.loaded())
            request.failed(1)
        }
        slots.forEach {
            it.foreground(false)
            it.foreground(true)
            it.request()
            assertFalse(it.busy)
        }
        advanceUntilIdle()
        assertEquals(listOf("bottom", "inline", "inline"), events.map { it.second["placement"] })
        assertTrue(events.all { it.first == "ad_load_requested" })
    }

    @Test fun backgroundPreservesBudgetAndCancellationInvalidatesCallbacks() = runTest {
        val requests = mutableListOf<AdLoads.Request>()
        var enabled = true
        val loads = AdLoads(this, analytics, AdFormat.Interstitial, { enabled }) { requests.add(it) }
        loads.foreground(true)
        loads.request()
        loads.request()
        requests.single().failed(3)
        loads.foreground(false)
        advanceTimeBy(10_000)
        assertEquals(1, requests.size)
        loads.foreground(true)
        requests.last().failed(3)
        advanceTimeBy(14_999)
        assertEquals(2, requests.size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(3, requests.size)
        loads.cancel()
        loads.request()
        assertFalse(requests[2].loaded())
        assertTrue(loads.busy)
        requests.last().failed(1)
        enabled = false
        advanceUntilIdle()
        assertEquals(4, requests.size)
        assertFalse(loads.busy)
    }
}
