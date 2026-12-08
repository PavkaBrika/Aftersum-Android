package com.breckneck.debtbook.core

import com.breckneck.debtbook.core.onboarding.FirstRunProgress
import com.breckneck.deptbook.domain.backup.FirstEntryHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunProgressTest {
    @Test fun `an empty existing installation keeps normal startup`() {
        val state = FirstRunProgress().atLaunch(existingInstallation = true, FirstEntryHistory())
        assertTrue(state.installationChecked)
        assertTrue(state.introCompleted)
        assertFalse(state.history.hasAny)
    }

    @Test fun `a fresh user who left onboarding can return after an app update`() {
        val state = FirstRunProgress().atLaunch(existingInstallation = false, FirstEntryHistory())
        assertFalse(state.introCompleted)
        assertEquals(state, state.atLaunch(existingInstallation = true, FirstEntryHistory()))
    }

    @Test fun `existing records fill only their section flags`() {
        val state = FirstRunProgress().atLaunch(existingInstallation = false, FirstEntryHistory(goals = true))
        assertTrue(state.introCompleted)
        assertEquals(FirstEntryHistory(goals = true), state.history)
    }

    @Test fun `older or empty restored data cannot reset a visited section`() {
        val state = FirstRunProgress().afterEntries(FirstEntryHistory(finances = true))
            .afterEntries(FirstEntryHistory(debts = true))
            .afterEntries(FirstEntryHistory())
        assertTrue(state.introCompleted)
        assertEquals(FirstEntryHistory(finances = true, debts = true), state.history)
    }
}
