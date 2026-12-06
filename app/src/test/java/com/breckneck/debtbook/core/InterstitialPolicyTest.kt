package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterstitialPolicyTest {
    @Test fun `starts at twenty actions and waits for another twenty after the count resets`() {
        val policy = InterstitialPolicy()
        assertEquals(InterstitialGate.ActionsRemaining(1), policy.gate(19))
        assertFalse(policy.tryStart(19))
        assertTrue(policy.tryStart(20))
        policy.finish()
        assertFalse(policy.tryStart(0))
        assertTrue(policy.tryStart(20))
    }

    @Test fun `in-flight shows block another attempt and the process allows four attempts`() {
        val policy = InterstitialPolicy()
        repeat(4) {
            assertTrue(policy.tryStart(20))
            assertEquals(InterstitialGate.Showing, policy.gate(20))
            assertFalse(policy.tryStart(20))
            policy.finish()
        }
        assertEquals(InterstitialGate.SessionLimit, policy.gate(20))
        assertFalse(policy.tryStart(20))
        assertTrue(InterstitialPolicy().tryStart(20))
    }
}
