package com.breckneck.debtbook.reminders

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.reminders.*
import database.AppDataBase
import entity.Debt
import entity.Human
import java.math.BigDecimal
import java.util.TimeZone
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderBookTest {
    @Test fun migrateKnownManualEntryCountOnce() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefs = app.getSharedPreferences("offer-migration-test", Context.MODE_PRIVATE)
        val store = HabitReminderStore(object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = prefs
        })
        try {
            for (count in 0..2) {
                prefs.edit().clear().putStringSet("financeDays", (1..count).map(Int::toString).toSet()).commit()
                assertEquals(count, store.load().financeOfferEntries)
                store.save(store.load().copy(financeOfferEntries = 2))
                assertEquals(2, store.load().financeOfferEntries)
                assertEquals(false, prefs.contains("financeDays"))
            }
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun migrateSingleDaysAndRoundTripMultipleSelections() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefs = app.getSharedPreferences("day-migration-test", Context.MODE_PRIVATE)
        val store = HabitReminderStore(object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = prefs
        })
        try {
            for (v2 in listOf(false, true)) {
                prefs.edit().clear().apply {
                    if (v2) putBoolean("v2", true)
                    putStringSet("rules", setOf("GOAL|1|WEEKLY|5|1080|50|127", "GOAL|2|MONTHLY|31|540|51|127",
                        "FINANCE|0|DAILY|1|1140|52|21"))
                }.commit()
                val old = store.load()
                assertEquals(listOf(5), old.goalRule(1)?.selectedDays)
                assertEquals(listOf(31), old.goalRule(2)?.selectedDays)
                assertEquals(if (v2) 21 else 127, old.financeRule?.dayMask)
                val updated = old.rules.map { rule ->
                    if (rule.target.kind == ReminderKind.GOAL) rule.copy(dayMask = rule.dayMask or 1) else rule
                }
                store.save(old.copy(rules = updated))
                assertEquals(updated, store.load().rules)
            }
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun financeInvalidationDoesNotRereadLedgerHistories() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val reads = mutableListOf<String>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java)
            .setQueryCallback(RoomDatabase.QueryCallback { sql, _ ->
                if (sql.startsWith("SELECT", true) && !sql.contains("room_", true)) reads.add(sql)
            }, Executor { it.run() }).build()
        try {
            val dao = db.appDao()
            db.runInTransaction {
                repeat(1000) {
                    dao.insertHuman(Human(it + 1, "Test", BigDecimal.ZERO, "EUR"))
                    dao.insertDebt(Debt(it + 1, BigDecimal.TEN, it + 1, null, "2026-11-16"))
                }
            }
            val cal = ReminderCalendar(TimeZone.getDefault())
            val now = System.currentTimeMillis()
            val state = HabitReminderState(financeKind = ReminderKind.INCOME,
                rules = listOf(HabitRule(ReminderTarget(ReminderKind.FINANCE), ReminderCadence.DAILY, 127, 1020, now),
                    HabitRule(ReminderTarget(ReminderKind.GOAL, 1), ReminderCadence.WEEKLY, 16, 1080, now)))
            val book = ReminderBook(db)
            reads.clear()
            val cold = book.snapshot(state, cal, now, true)
            assertEquals(reads.toString(), 6, reads.size)
            reads.clear()
            book.invalidate(setOf("FinanceData"))
            assertEquals(cold, book.snapshot(state, cal, now, true))
            assertEquals(2, reads.size)
        } finally { db.close() }
    }
}
