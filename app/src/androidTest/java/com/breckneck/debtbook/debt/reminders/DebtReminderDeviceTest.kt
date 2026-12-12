package com.breckneck.debtbook.debt.reminders

import android.app.NotificationManager
import android.content.Context
import com.breckneck.debtbook.reminders.HabitReminders
import com.breckneck.debtbook.reminders.ReminderSection
import com.breckneck.deptbook.domain.reminders.ReminderCalendar
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import database.AppDataBase
import entity.Debt
import entity.Human
import repository.AppDataRepositoryImpl
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** Requires notifications granted on a disposable emulator before instrumentation starts. */
class DebtReminderDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db get() = AppDataBase(context)
    private val dao get() = db.appDao()
    private val reminders get() = DebtReminders.get(context)
    private val id = 900060
    private fun active() = context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.tag == DebtReminders.TAG && it.id == id }
    private fun assertActive(expected: Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (active() != expected && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals(expected, active())
    }
    private fun original() = dao.getAllDebts().single { it.id == id }
    private fun seed(sign: Int = 1) {
        dao.insertHuman(Human(id, "Reminder test", BigDecimal.ZERO, "EUR"))
        dao.saveDebt(Debt(id, BigDecimal(100 * sign), id, null, "2026-11-16"))
    }
    @Before fun setup() { cleanup(); assertTrue("Grant POST_NOTIFICATIONS before test", reminders.allowed()) }
    @After fun cleanup() {
        dao.deleteDebtsByHumanId(id); dao.deleteHumanById(id)
        context.getSharedPreferences("debt_reminder_schedule", Context.MODE_PRIVATE).edit().apply {
            context.getSharedPreferences("debt_reminder_schedule", Context.MODE_PRIVATE).all.keys.filter { it.startsWith("sent-$id-") }.forEach(::remove)
        }.commit()
        reminders.reconcile()
    }
    @Test fun oneDeliveryStaleTokenPartialFullUndoAndDeleteBothDirections() {
        for (sign in listOf(1, -1)) {
            seed(sign)
            val now = System.currentTimeMillis()
            val today = DebtReminderPolicy.today(now)
            dao.updateDebt(original().copy(dueDay = today, reminderMinute = 0, reminderToken = "delivery-1"))
            reminders.reconcile()
            assertFalse(reminders.deliverNow(id, "stale", now))
            assertTrue(reminders.deliverNow(id, "delivery-1", now))
            assertActive(true)
            assertFalse(reminders.deliverNow(id, "delivery-1", now))
            dao.saveDebt(Debt(0, BigDecimal(-20 * sign), id, null, "2026-11-16", repaymentOfId = id, operationId = "payment-000000$sign-1"))
            reminders.reconcile()
            assertTrue(original().reminderDelivered)
            assertActive(true)
            dao.saveDebt(Debt(0, BigDecimal(-80 * sign), id, null, "2026-11-16", repaymentOfId = id, operationId = "payment-000000$sign-2"))
            reminders.reconcile()
            assertActive(false); assertNull(original().reminderToken)
            dao.removeDebt(dao.getAllDebtsById(id).last())
            reminders.reconcile()
            assertActive(false); assertFalse(reminders.deliverNow(id, "delivery-1", now))
            cleanup()
            seed(sign)
            dao.updateDebt(original().copy(dueDay = today, reminderMinute = 0, reminderToken = "delete-1"))
            assertTrue(reminders.deliverNow(id, "delete-1", now))
            dao.removeDebt(original()); reminders.reconcile()
            assertActive(false); assertFalse(reminders.deliverNow(id, "delete-1", now))
            cleanup()
        }
    }
    @Test fun repeatedReplanningAndRestoreOnlyKeepFutureUndeliveredOutstandingReminders() {
        val repo = AppDataRepositoryImpl(context)
        val before = repo.getAllAppData()
        try {
            seed()
            dao.setDebtDueDate(id, "2099-12-31", 540, "future-1", System.currentTimeMillis())
            repeat(3) { reminders.reconcile() }
            val snapshot = repo.getAllAppData()
            repo.replaceAllAppData(BackupCodec().decode(BackupCodec().encode(snapshot)).data)
            repeat(3) { reminders.reconcile() }
            assertEquals("future-1", original().reminderToken)
            assertFalse(original().reminderDelivered)
            dao.setDebtDueDate(id, "2099-12-30", 600, "future-2", System.currentTimeMillis())
            reminders.reconcile()
            assertFalse(reminders.deliverNow(id, "future-1"))
            val unsent = repo.getAllAppData()
            val future = DebtReminderPolicy.trigger("2099-12-30", 600) + 1000
            assertTrue(reminders.deliverNow(id, "future-2", future))
            assertActive(true)
            repo.replaceAllAppData(unsent) // Old unsent snapshot after a clock/timezone change.
            assertTrue(original().reminderDelivered)
            assertFalse(reminders.deliverNow(id, "future-2", future))
            assertActive(false)
            val expired = snapshot.copy(debtList = snapshot.debtList.map { if (it.id == id) it.copy(dueDay = "2020-01-01") else it })
            repo.replaceAllAppData(expired)
            assertNull(original().reminderToken); assertActive(false)
            val delivered = snapshot.copy(debtList = snapshot.debtList.map { if (it.id == id) it.copy(reminderDelivered = true) else it })
            repo.replaceAllAppData(delivered)
            reminders.reconcile()
            assertTrue(original().reminderDelivered); assertActive(false)
            dao.deleteDebtsByHumanId(id); dao.deleteHumanById(id); reminders.reconcile()
            assertActive(false)
        } finally { repo.replaceAllAppData(before) }
    }

    @Test fun inheritedTimeCanBeDisabledAndDeliveredDebtCanBeDeferred() {
        val habits = HabitReminders.get(context)
        val cal = ReminderCalendar(TimeZone.getDefault())
        val day = cal.day(System.currentTimeMillis()) + 1
        fun drain() {
            val latch = CountDownLatch(1)
            habits.refresh(true, latch::countDown)
            assertTrue(latch.await(10, TimeUnit.SECONDS))
        }
        seed()
        dao.updateDebt(original().copy(dueDay = cal.iso(day)))
        dao.saveDebt(Debt(id + 1, BigDecimal(-50), id, null, "2026-11-16",
            dueDay = cal.iso(day), reminderMinute = 810, reminderToken = "custom-810"))
        dao.saveDebt(Debt(id + 2, BigDecimal(25), id, null, "2026-11-16", dueDay = cal.iso(day)))
        dao.saveDebt(Debt(0, BigDecimal(-20), id, null, "2026-11-16", repaymentOfId = id,
            operationId = "payment-0000001-4"))
        try {
            habits.exception(id + 2, true)
            habits.deadline(ReminderSection.DEBTS, true)
            drain()
            val rows = habits.ui.value.dues.associateBy { it.debtId }
            assertEquals(810, rows.getValue(id + 1).minute)
            assertNull(rows.getValue(id + 2).minute)
            assertEquals(540, habits.effective(original().toDomain()).reminderMinute)
            habits.exception(id, true)
            drain()
            assertNull(habits.effective(original().toDomain()).reminderToken)
            habits.exception(id, false)
            drain()
            val token = checkNotNull(habits.effective(original().toDomain()).reminderToken)
            assertTrue(reminders.deliverNow(id, token, cal.at(day, 540)))
            assertActive(true)
            val notification = context.getSystemService(NotificationManager::class.java).activeNotifications
                .single { it.tag == DebtReminders.TAG && it.id == id }.notification
            repeat(2) { notification.actions.single().actionIntent.send() }
            assertActive(false)
            assertTrue(original().reminderDelivered)
            assertTrue(reminders.repeatDays(cal).isNotEmpty())
            dao.saveDebt(Debt(0, BigDecimal(-80), id, null, "2026-11-16",
                repaymentOfId = id, operationId = "payment-0000001-3"))
            reminders.reconcile()
            assertTrue(reminders.repeatDays(cal).isEmpty())
            assertTrue(day in reminders.publishedDays())
        } finally {
            habits.exception(id + 2, false)
            habits.deadline(ReminderSection.DEBTS, false)
            drain()
        }
    }
}
