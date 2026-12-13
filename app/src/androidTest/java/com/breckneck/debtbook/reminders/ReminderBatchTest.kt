package com.breckneck.debtbook.reminders

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.reminders.*
import database.AppDataBase
import entity.GoalData
import entity.FinanceData
import repository.AppDataRepositoryImpl
import java.math.BigDecimal
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ReminderBatchTest {
    @Test fun goalCopyFollowsTheScheduledWeekDayAndGroup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "deadline-copy")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reminders = HabitReminders.get(context)
        val dao = AppDataBase(context).appDao()
        check(!reminders.needsPermission())
        check(dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllFinances().isEmpty())
        val manager = context.getSystemService(NotificationManager::class.java)
        val calendar = ReminderCalendar(TimeZone.getDefault())
        val start = calendar.day(System.currentTimeMillis())
        var now = calendar.at(start, 600)
        reminders.clock = { now }
        fun await(call: (() -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            call(latch::countDown)
            assertTrue(latch.await(12, TimeUnit.SECONDS))
        }
        fun deliver(day: Long, expected: HabitReminderCopy) {
            val store = HabitReminderStore(context)
            val alarm = checkNotNull(store.load().armed)
            assertEquals(day, alarm.slot.day)
            now = alarm.slot.at + 1000
            await { reminders.deliver(alarm.token, it) }
            val delivery = store.load().deliveries.single()
            assertNull(delivery.alternate)
            fun posted() = manager.activeNotifications.firstOrNull { it.tag == delivery.tag }?.notification
            val end = System.currentTimeMillis() + 5000
            while (posted() == null && System.currentTimeMillis() < end) Thread.sleep(50)
            val extras = checkNotNull(posted()).extras
            val copy = expected.text(null)
            assertEquals(context.getString(copy.title), extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(context.getString(copy.body), extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        }
        try {
            for (id in 1..3) {
                val deadline = start + if (id == 1) 8 else 16
                dao.insertGoal(GoalData(id, "Private $id", BigDecimal.TEN, BigDecimal.ZERO, "EUR", null,
                    Date(), null, goalDay = calendar.iso(deadline)))
            }
            reminders.deadline(ReminderSection.GOALS, true)
            await { reminders.refresh(true, it) }
            deliver(start + 1, HabitReminderCopy.WEEK_BEFORE_DEADLINE)
            deliver(start + 8, HabitReminderCopy.DEADLINE)
            deliver(start + 9, HabitReminderCopy.GROUP)
        } finally {
            reminders.clock = System::currentTimeMillis
        }
    }

    @Test fun topUpAfterMidnightCancelsSnoozeInTheSameWeek() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "top-up-snooze")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reminders = HabitReminders.get(context)
        val store = HabitReminderStore(context)
        val dao = AppDataBase(context).appDao()
        check(!reminders.needsPermission() && dao.getAllGoals().isEmpty())
        val cal = ReminderCalendar(TimeZone.getDefault())
        val today = cal.day(System.currentTimeMillis())
        val monday = today + 8 - cal.weekday(today)
        var now = cal.at(monday, 1320)
        fun await(call: (() -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            call(latch::countDown)
            assertTrue(latch.await(12, TimeUnit.SECONDS))
        }
        reminders.clock = { now }
        try {
            dao.insertGoal(GoalData(1, "Test goal", BigDecimal.TEN, BigDecimal.ZERO, "EUR", null, Date(), null))
            await { reminders.refresh(true, it) }
            reminders.saveRule(ReminderTarget(ReminderKind.GOAL, 1), ReminderCadence.WEEKLY, 1, 1425)
            await { reminders.refresh(true, it) }
            val alarm = checkNotNull(store.load().armed)
            now = cal.at(monday, 1425)
            await { reminders.deliver(alarm.token, it) }
            val first = store.load().deliveries.single()
            await { reminders.respond(first.token, HabitReminders.SNOOZE, it) }
            val repeat = checkNotNull(store.load().deliveries.single().snooze)
            assertEquals(cal.at(monday + 1, 45), repeat)
            now = cal.at(monday + 1, 5)
            dao.addGoalDeposit(entity.GoalDepositData(0, BigDecimal.ONE, Date(now), 1))
            await { reminders.refresh(true, it) }
            assertEquals(1, dao.getGoal(1)?.savedSum?.toInt())
            assertTrue(store.load().deliveries.isEmpty())
            now = repeat
            await { reminders.respond(first.token, HabitReminders.REPEAT, it) }
            val manager = context.getSystemService(NotificationManager::class.java)
            assertFalse(manager.activeNotifications.any { it.tag?.startsWith(HabitReminders.TAG) == true })
            assertTrue(store.load().deliveries.isEmpty())
            assertEquals(monday + 7, store.load().armed?.slot?.day)
        } finally {
            reminders.clock = System::currentTimeMillis
        }
    }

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
                ReminderCadence.WEEKLY, 1 shl (cal.weekday(day) - 1), if (id == 3) 1381 else 1380)
            reminders.saveRule(ReminderTarget(ReminderKind.FINANCE), ReminderCadence.DAILY, 127, 1380)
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
            val before = state()
            val repo = AppDataRepositoryImpl(context)
            val saved = repo.getAllAppData()
            val replacement = saved.copy(goalList = saved.goalList.map { it.copy(name = "Replacement") })
            repo.replaceAllAppData(replacement)
            assertNotEquals(before.book, state().book)
            assertNull(reminders.resolve(before.deliveries.single().token))
            assertTrue(state().rules.none { it.target.kind == ReminderKind.GOAL })
            assertEquals(before.financeRule, state().financeRule)
            repo.replaceAllAppData(saved)
            assertNotEquals(before.book, state().book)
            assertTrue(state().deliveries.isEmpty())
        } finally {
            reminders.clock = System::currentTimeMillis
        }
    }

    @Test fun pauseRepeatAndRealVisit() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "pause")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reminders = HabitReminders.get(context)
        val dao = AppDataBase(context).appDao()
        check(dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllFinances().isEmpty())
        val notifications = context.getSystemService(NotificationManager::class.java)
        val cal = ReminderCalendar(TimeZone.getDefault())
        val start = cal.day(System.currentTimeMillis())
        var now = cal.at(start, 600)
        reminders.clock = { now }
        fun await(call: (() -> Unit) -> Unit) {
            val latch = CountDownLatch(1)
            call(latch::countDown)
            assertTrue(latch.await(12, TimeUnit.SECONDS))
        }
        fun state() = HabitReminderStore(context).load()
        fun deliver(day: Long): Delivery {
            val alarm = checkNotNull(state().armed)
            assertEquals(day, alarm.slot.day)
            now = alarm.slot.at + 1000
            await { reminders.deliver(alarm.token, it) }
            return state().deliveries.single()
        }
        try {
            val category = dao.getAllFinanceCategories().first()
            dao.insertFinance(FinanceData(0, BigDecimal.ONE, Date(now), null, category.id))
            reminders.visit()
            reminders.recordUse(ReminderSection.FINANCE, ReminderKind.valueOf(category.state.name))
            await { reminders.refresh(true, it) }
            val first = deliver(start + 7)
            notifications.cancel(first.tag, 1)
            val second = deliver(start + 10)
            assertNotEquals(first.alternate, second.alternate)
            assertNull(state().armed)
            now = cal.at(start + 11, 600)
            reminders.visit()
            await { reminders.refresh(done = it) }
            assertTrue(state().deliveries.isEmpty())
            deliver(start + 18)
            now = cal.at(start + 19, 600)
            reminders.visit()
            await { reminders.refresh(done = it) }
            assertTrue(state().deliveries.isEmpty())
            assertNotEquals(start + 21, state().armed?.slot?.day)
        } finally {
            reminders.clock = System::currentTimeMillis
        }
    }
}
