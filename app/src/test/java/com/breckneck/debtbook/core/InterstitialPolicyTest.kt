package com.breckneck.debtbook.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterstitialPolicyTest {
    @Test fun `starts at ten saves and waits for another ten after the count resets`() {
        val policy = InterstitialPolicy()
        assertEquals(InterstitialGate.SavesRemaining(1), policy.gate(9))
        assertFalse(policy.tryStart(9))
        assertTrue(policy.tryStart(10))
        policy.finish()
        assertFalse(policy.tryStart(0))
        assertTrue(policy.tryStart(10))
    }

    @Test fun `in-flight shows block another attempt and the process allows four attempts`() {
        val policy = InterstitialPolicy()
        repeat(4) {
            assertTrue(policy.tryStart(10))
            assertEquals(InterstitialGate.Showing, policy.gate(10))
            assertFalse(policy.tryStart(10))
            policy.finish()
        }
        assertEquals(InterstitialGate.SessionLimit, policy.gate(10))
        assertFalse(policy.tryStart(10))
        assertTrue(InterstitialPolicy().tryStart(10))
    }
}
