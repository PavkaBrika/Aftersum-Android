package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterstitialPolicyTest {
    @Test fun dismissalStartsPauseOnceOnlyForShownNetworkAds() {
        var now = 0L
        val policy = InterstitialPolicy { now }
        assertTrue(policy.finish(policy.tryStart(10)!!, dismissed = true))
        val ad = policy.tryStart(10)!!
        assertTrue(policy.recordShow(ad))
        assertTrue(policy.recordImpression(ad))
        assertFalse(policy.recordImpression(ad))
        now = 100_000
        assertTrue(policy.finish(ad, dismissed = true))
        now += 29_999
        assertFalse(policy.finish(ad, dismissed = true))
        assertEquals(InterstitialGate.Cooldown, policy.gate(10))
        assertNull(policy.tryStart(10))
        now++
        assertEquals(2, policy.tryStart(10)!!.index)
        assertFalse(policy.recordImpression(ad))
    }

    @Test fun `starts at ten actions and waits for another ten after the count resets`() {
        val policy = InterstitialPolicy()
        assertEquals(InterstitialGate.ActionsRemaining(1), policy.gate(9))
        assertNull(policy.tryStart(9))
        val attempt = checkNotNull(policy.tryStart(10))
        assertTrue(policy.recordShow(attempt))
        assertTrue(policy.finish(attempt))
        assertNull(policy.tryStart(0))
        checkNotNull(policy.tryStart(10))
    }

    @Test fun `failed attempts leave the four successful shows available`() {
        val policy = InterstitialPolicy()
        repeat(5) {
            val failed = checkNotNull(policy.tryStart(10))
            assertEquals(InterstitialGate.Showing, policy.gate(10))
            assertNull(policy.tryStart(10))
            assertTrue(policy.finish(failed))
            assertEquals(InterstitialGate.Ready, policy.gate(10))
        }
        repeat(4) {
            val shown = checkNotNull(policy.tryStart(10))
            assertTrue(policy.recordShow(shown))
            assertFalse(policy.recordShow(shown))
            assertTrue(policy.finish(shown))
        }
        assertEquals(InterstitialGate.SessionLimit, policy.gate(10))
        assertNull(policy.tryStart(10))
        checkNotNull(InterstitialPolicy().tryStart(10))
    }

    @Test fun `late callbacks from an old attempt cannot count or dismiss the active attempt`() {
        val policy = InterstitialPolicy()
        val failed = checkNotNull(policy.tryStart(10))
        assertTrue(policy.finish(failed))
        val active = checkNotNull(policy.tryStart(10))
        assertFalse(policy.recordShow(failed))
        assertFalse(policy.finish(failed))
        assertEquals(InterstitialGate.Showing, policy.gate(10))
        assertTrue(policy.recordShow(active))
    }
}
