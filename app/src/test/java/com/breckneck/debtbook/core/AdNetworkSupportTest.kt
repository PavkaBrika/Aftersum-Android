package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AdNetworkSupportTest {
    private val mib = 1024L * 1024

    @Test fun legacyRendererAndSmallHeapAreIndependentLimits() {
        fun support(heap: Int, version: String) = AdNetworkSupport.evaluate(23, heap * mib) {
            "Version/4.0 Chrome/$version Mobile Safari/537.36"
        }
        assertEquals(AdNetworkSupport(false, false), support(48, "44.0.2403.117"))
        assertEquals(AdNetworkSupport(false, true), support(128, "44.0.2403.117"))
        assertEquals(AdNetworkSupport(true, false), support(48, "106.0.0.0"))
        assertEquals(AdNetworkSupport(true, true), support(128, "106.0.0.0"))
        assertEquals(AdNetworkSupport(false, true), AdNetworkSupport.evaluate(23, 128 * mib) { error("missing") })
    }

    @Test fun modernDevicesDoNotInitializeWebViewToCheckSupport() {
        val result = AdNetworkSupport.evaluate(37, 256 * mib) { throw AssertionError("unexpected check") }
        assertEquals(AdNetworkSupport(true, true), result)
    }
}
