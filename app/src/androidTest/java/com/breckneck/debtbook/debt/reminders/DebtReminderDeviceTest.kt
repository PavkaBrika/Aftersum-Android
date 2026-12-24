package com.breckneck.debtbook.debt.reminders

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.app.LocaleManagerCompat
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.reminders.DeadlineChoice
import com.breckneck.debtbook.reminders.HabitReminders
import com.breckneck.debtbook.reminders.ReminderSection
import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.reminders.ReminderCalendar
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import database.AppDataBase
import database.ReminderRestoreHook
import entity.Debt
import entity.Human
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import repository.AppDataRepositoryImpl
import java.math.BigDecimal
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
            // This test starts with the application context, without launching an Activity.
            val language = LocaleManagerCompat.getApplicationLocales(context)[0]
            val resources = if (language == null) context.resources else {
                val config = Configuration(context.resources.configuration).apply { setLocale(language) }
                context.createConfigurationContext(config).resources
            }
            val notice = context.getSystemService(NotificationManager::class.java).activeNotifications
                .single { it.tag == DebtReminders.TAG && it.id == id }.notification
            assertEquals(resources.getString(R.string.due_today_notification_title),
                notice.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(resources.getString(R.string.due_notification_text),
                notice.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertEquals(today, original().dueDay)
            assertEquals(0, original().reminderMinute)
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

    private val habits get() = HabitReminders.get(context)
    private val cal = ReminderCalendar(TimeZone.getDefault())

    private fun drain() {
        val latch = CountDownLatch(1)
        habits.refresh(true, latch::countDown)
        assertTrue(latch.await(10, TimeUnit.SECONDS))
    }

    private fun withMidnightRule(test: (Long) -> Unit) {
        val today = cal.day(System.currentTimeMillis())
        seed()
        try {
            habits.clock = { cal.at(today - 1, 600) }
            habits.deadline(ReminderSection.DEBTS, true, 0)
            drain()
            habits.clock = System::currentTimeMillis
            test(today)
        } finally {
            habits.clock = System::currentTimeMillis
            habits.deadline(ReminderSection.DEBTS, false, DebtReminderPolicy.DEFAULT_MINUTE)
            drain()
        }
    }

    @Test fun assigningOrMovingToTodayAfterTheDefaultTimeDoesNotBackfill() = withMidnightRule { today ->
        fun checkSkipped() {
            dao.updateDebt(original().copy(dueDay = cal.iso(today)))
            reminders.reconcile()
            drain()
            assertNull(reminders.scheduledToken(id))
            assertNull(habits.effective(original().toDomain()).reminderToken)
            assertNull(habits.ui.value.inheritedMinute(cal.iso(today), DeadlineChoice.UNSEEN, id))
            assertFalse(original().reminderDelivered)
            assertActive(false)
        }
        checkSkipped()
        dao.updateDebt(original().copy(dueDay = cal.iso(today + 1)))
        reminders.reconcile()
        val future = checkNotNull(reminders.scheduledToken(id))
        checkSkipped()
        assertFalse(reminders.deliverNow(id, future))
    }

    @Test fun restoringAndUndoingADeliveredDefaultOnlySchedulesFutureDebts() = withMidnightRule { today ->
        val repo = AppDataRepositoryImpl(context)
        val token = synchronized(ReminderRestoreHook.datasetLock) {
            dao.updateDebt(original().copy(dueDay = cal.iso(today)))
            // Schedule before midnight and simulate Android waking up late.
            reminders.reconcile(now = cal.at(today - 1, 1430))
            checkNotNull(reminders.scheduledToken(id)).also {
                assertTrue(reminders.deliverNow(id, it))
            }
        }
        assertActive(true)
        assertTrue(original().reminderDelivered)
        val delivered = repo.getAllAppData()
        val copy = BackupCodec().decode(BackupCodec().encode(delivered)).data
        dao.updateDebt(original().copy(dueDay = cal.iso(today + 1), reminderMinute = null,
            reminderToken = null, reminderDelivered = false))
        reminders.reconcile()
        val future = repo.getAllAppData()
        val oldAlarm = checkNotNull(reminders.scheduledToken(id))
        repeat(2) {
            repo.replaceAllAppData(copy)
            drain()
            reminders.reconcile()
            assertFalse(original().reminderDelivered)
            assertNull(habits.effective(original().toDomain()).reminderToken)
            assertNull(reminders.scheduledToken(id))
            assertFalse(reminders.deliverNow(id, token))
            assertActive(false)
            repo.replaceAllAppData(future)
            drain()
            val restored = checkNotNull(reminders.scheduledToken(id))
            assertNotEquals(oldAlarm, restored)
            assertEquals(habits.effective(original().toDomain()).reminderToken, restored)
            assertActive(false)
        }
    }

    @Test fun inheritedTimeCanBeDisabledAndDeliveredDebtCanBeDeferred() {
        val day = cal.day(System.currentTimeMillis()) + 1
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
            reminders.reconcile()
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
