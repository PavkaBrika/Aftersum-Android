package com.breckneck.debtbook.reminders

import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceOfferPolicyTest {
    @Test fun initialOfferNeedsNewEntriesOnDifferentDays() {
        val state = HabitReminderState(financeDays = setOf(20))
        assertFalse(state.canPresentFinanceOffer(20, state.financeDays + 20))
        assertTrue(state.canPresentFinanceOffer(21, state.financeDays + 21))
    }

    @Test fun repeatRequiresSevenCalendarDaysAndAnEntryOnTheNewDay() {
        val state = HabitReminderState(financeDays = setOf(20, 21), lastFinanceOfferDay = 21)
        assertFalse(state.canPresentFinanceOffer(21))
        assertFalse(state.canPresentFinanceOffer(27, setOf(21, 27)))
        assertFalse(state.canPresentFinanceOffer(28))
        assertTrue(state.canPresentFinanceOffer(28, setOf(27, 28)))
        assertFalse(state.canPresentFinanceOffer(27, setOf(27, 28))) // Late check after moving the clock back.
    }

    @Test fun closingTheFallbackCardDoesNotResetTheOfferCooldown() {
        val state = HabitReminderState(financeDays = setOf(20, 21), lastFinanceOfferDay = 21)
            .copy(financeOfferCardDismissed = true)
        assertFalse(state.showFinanceOfferCard)
        assertFalse(state.canPresentFinanceOffer(27, setOf(21, 27)))
        assertTrue(state.canPresentFinanceOffer(28, setOf(21, 28)))
    }

    @Test fun neverOfferAgainAfterAnExplicitScheduleEvenIfItWasLaterDisabled() {
        val state = HabitReminderState(financeDays = setOf(28, 35), lastFinanceOfferDay = 21)
        val rule = HabitRule(ReminderTarget(ReminderKind.EXPENSE), ReminderCadence.DAILY, 1, 1200, 0)
        assertFalse(state.copy(rules = listOf(rule)).canPresentFinanceOffer(35))
        assertFalse(state.copy(financeReminderConfigured = true).canPresentFinanceOffer(35))
    }
}
