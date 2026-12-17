package com.breckneck.debtbook.reminders

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Test

class InheritedDebtReminderTest {
    private val due = "2026-12-13"
    private val at = DebtReminderPolicy.trigger(due, 540)
    private val state = HabitReminderState(debtDue = at - 86_400_000, book = "original")
    private val debt = DebtDomain(7, BigDecimal.TEN, 1, null, "2026-12-01", dueDay = due)

    @Test fun lateDeliveryRequiresTheSamePreviouslyScheduledAlarm() {
        val alarm = state.effective(debt, at - 1) { null }
        val token = checkNotNull(alarm.reminderToken)
        assertEquals(debt, state.effective(debt, at) { null })
        assertEquals(debt, state.effective(debt, at + 1) { null })
        assertEquals(alarm, state.effective(debt, at + 1) { token })
        assertEquals(debt, state.copy(book = "restored").effective(debt, at + 1) { token })
        assertEquals(debt, state.copy(debtMinute = 480).effective(debt, at + 1) { token })
        assertEquals(debt, state.copy(debtDue = at).effective(debt, at + 1) { token })
        val moved = debt.copy(dueDay = "2026-12-14")
        assertEquals(moved, state.effective(moved, DebtReminderPolicy.trigger(moved.dueDay!!, 600)) { token })
    }

    @Test fun explicitTimeAndDeliveredReceiptRemainIndependentOfPendingAlarms() {
        val custom = debt.copy(reminderToken = "custom", reminderMinute = 480)
        val sent = state.effective(debt, at - 1) { null }.copy(reminderDelivered = true)
        for (row in listOf(custom, sent)) {
            assertEquals(row, state.effective(row, at + 1) { error("No pending alarm required") })
        }
    }
}
