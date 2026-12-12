package com.breckneck.debtbook.reminders

import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceOfferPolicyTest {
    @Test fun countOnlyDistinctVisibleVisits() {
        val state = HabitReminderState(financeDays = setOf(20, 21))
        assertFalse(state.copy(financeDays = setOf(20)).showFinanceOfferCard("a"))
        assertTrue(state.showFinanceOfferCard("a"))
        val third = state.copy(visitsShown = 3, lastVisitShown = "c")
        assertTrue(third.showFinanceOfferCard("c"))
        assertFalse(third.showFinanceOfferCard("d"))
        assertFalse(state.copy(financeOfferCardDismissed = true).showFinanceOfferCard("a"))
        assertFalse(state.copy(financeReminderConfigured = true).showFinanceOfferCard("a"))
    }
}
