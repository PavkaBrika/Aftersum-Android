package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterstitialPolicyTest {
    @Test fun `starts at twenty actions and waits for another twenty after the count resets`() {
        val policy = InterstitialPolicy()
        assertEquals(InterstitialGate.ActionsRemaining(1), policy.gate(19))
        assertNull(policy.tryStart(19))
        val attempt = checkNotNull(policy.tryStart(20))
        assertTrue(policy.recordShow(attempt))
        assertTrue(policy.finish(attempt))
        assertNull(policy.tryStart(0))
        checkNotNull(policy.tryStart(20))
    }

    @Test fun `failed attempts leave the four successful shows available`() {
        val policy = InterstitialPolicy()
        repeat(5) {
            val failed = checkNotNull(policy.tryStart(20))
            assertEquals(InterstitialGate.Showing, policy.gate(20))
            assertNull(policy.tryStart(20))
            assertTrue(policy.finish(failed))
            assertEquals(InterstitialGate.Ready, policy.gate(20))
        }
        repeat(4) {
            val shown = checkNotNull(policy.tryStart(20))
            assertTrue(policy.recordShow(shown))
            assertFalse(policy.recordShow(shown))
            assertTrue(policy.finish(shown))
        }
        assertEquals(InterstitialGate.SessionLimit, policy.gate(20))
        assertNull(policy.tryStart(20))
        checkNotNull(InterstitialPolicy().tryStart(20))
    }

    @Test fun `late callbacks from an old attempt cannot count or dismiss the active attempt`() {
        val policy = InterstitialPolicy()
        val failed = checkNotNull(policy.tryStart(20))
        assertTrue(policy.finish(failed))
        val active = checkNotNull(policy.tryStart(20))
        assertFalse(policy.recordShow(failed))
        assertFalse(policy.finish(failed))
        assertEquals(InterstitialGate.Showing, policy.gate(20))
        assertTrue(policy.recordShow(active))
    }
}
