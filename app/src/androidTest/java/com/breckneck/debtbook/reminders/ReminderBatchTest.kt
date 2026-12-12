package com.breckneck.debtbook.reminders

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.reminders.*
import database.AppDataBase
import entity.GoalData
import java.math.BigDecimal
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReminderBatchTest {
    @Test fun delayedAlarmAndSnoozedGroupAcrossMidnight() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "batch")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reminders = HabitReminders.get(context)
        check(!reminders.needsPermission()) { "Grant POST_NOTIFICATIONS on the disposable device" }
        val dao = AppDataBase(context).appDao()
        check(dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllFinances().isEmpty())
        val notifications = context.getSystemService(NotificationManager::class.java)
        val cal = ReminderCalendar(TimeZone.getDefault())
        val day = cal.day(System.currentTimeMillis()) + 2
        var now = cal.at(day, 1320)
        reminders.clock = { now }
        fun await(call: (() -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            call(latch::countDown)
            assertTrue(latch.await(12, TimeUnit.SECONDS))
        }
        fun state() = HabitReminderStore(context).load()
        try {
            for (id in 1..3) {
                dao.insertGoal(GoalData(id, "Private $id", BigDecimal.TEN, BigDecimal.ZERO, "EUR", null, Date(), null))
            }
            await { reminders.refresh(true, it) }
            for (id in 1..3) reminders.saveRule(ReminderTarget(ReminderKind.GOAL, id),
                ReminderCadence.WEEKLY, cal.weekday(day), if (id == 3) 1381 else 1380)
            reminders.saveRule(ReminderTarget(ReminderKind.EXPENSE), ReminderCadence.DAILY, 1, 1380)
            await { reminders.refresh(done = it) }
            val token = checkNotNull(state().armed).token
            now = cal.at(day, 1385)
            repeat(2) { await { reminders.deliver(token, it) } }
            assertEquals(3, state().deliveries.size)
            val group = state().deliveries.single { it.slots.size == 2 }
            val next = state().armed
            val row = notifications.activeNotifications.single { it.tag == group.tag }
            assertFalse(row.notification.extras.getCharSequence("android.text").toString().contains("Private"))
            repeat(2) { row.notification.actions.single().actionIntent.send() }
            val until = System.currentTimeMillis() + 5000
            while (state().deliveries.none { it.snooze != null } && System.currentTimeMillis() < until) Thread.sleep(50)
            assertEquals(now + 3_600_000, state().deliveries.single { it.token == group.token }.snooze)
            reminders.removeRule(ReminderTarget(ReminderKind.GOAL, 1))
            await { reminders.refresh(done = it) }
            assertEquals(next, state().armed)
            now += 3_600_000
            repeat(2) { await { reminders.respond(group.token, HabitReminders.REPEAT, it) } }
            assertEquals(2, state().deliveries.single().slots.single().target.goalId)
            assertEquals(next, state().armed)
        } finally {
            reminders.clock = System::currentTimeMillis
        }
    }
}
