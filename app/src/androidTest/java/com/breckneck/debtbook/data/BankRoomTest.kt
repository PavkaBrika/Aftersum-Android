package com.breckneck.debtbook.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankBatch
import com.breckneck.deptbook.domain.bank.BankEntry
import com.google.gson.JsonParser
import database.AppDataBase
import database.DatabaseMigrations
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import util.FinanceCategoryStateData
import java.util.Date
import java.util.UUID

class BankRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val account = BankAccount("A", "eu.test", "Card", "EUR", "1234,5678")
    private val batch = BankBatch("F", "A", "a".repeat(64), "file", 1)
    private val day = "2026-12-31"
    private val entry = BankEntry("E", "F", "A", day, "24.15".toBigDecimal(), "EUR", false)
    private val category = FinanceCategoryData(4, "Coffee", FinanceCategoryStateData.EXPENSE, "#654321", 123)
    private val finance = FinanceData(8, entry.amount, Date(45), "Keep me", 4, "EUR", day)

    @Test fun migrate25And26AfterAnInterruptedAttemptAndReopen() = runBlocking {
        for (version in 25..26) {
            val name = "bank-migration-" + UUID.randomUUID()
            val path = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
            fun open() = Room.databaseBuilder(context, AppDataBase::class.java, name)
                .addMigrations(*DatabaseMigrations.ALL).build()
            try {
                SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                    val schema = InstrumentationRegistry.getInstrumentation().context.assets
                        .open("database.AppDataBase/$version.json").bufferedReader().use { JsonParser.parseReader(it) }
                        .asJsonObject.getAsJsonObject("database").getAsJsonArray("entities")
                    for (item in schema) {
                        val table = item.asJsonObject
                        fun create(sql: String) = db.execSQL(sql.replace("\u0024{TABLE_NAME}", table["tableName"].asString))
                        create(table["createSql"].asString)
                        for (index in table.getAsJsonArray("indices")?.toList().orEmpty()) {
                            create(index.asJsonObject["createSql"].asString)
                        }
                    }
                    db.execSQL("INSERT INTO FinanceCategoryData VALUES (4, 'Coffee', 1, '#654321', 123, 0, 0)")
                    db.execSQL("INSERT INTO FinanceData VALUES (8, '24.15', 45, 'Keep me', 4, 'EUR', '2026-12-31')")
                    if (version == 26) db.execSQL("INSERT INTO ExpenseLimitData VALUES (4, 'EUR', '32.15')")
                    // Conflict on the final table after preceding statements have executed.
                    db.execSQL("CREATE TABLE BankEpoch (legacy INTEGER)")
                    db.version = version
                }
                val failed = open()
                try {
                    assertThrows(Exception::class.java) { failed.appDao().getAllFinances() }
                } finally { failed.close() }
                SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                    assertEquals(version, db.version)
                    db.rawQuery("SELECT 1 FROM sqlite_master WHERE name = 'BankEntry'", null).use {
                        assertFalse(it.moveToFirst())
                    }
                    db.execSQL("DROP TABLE BankEpoch")
                    if (version == 26) db.execSQL("CREATE TABLE OrderLinkData (id INTEGER)")
                }
                if (version == 26) {
                    val demo = open()
                    try {
                        assertThrows(Exception::class.java) { demo.appDao().getAllFinances() }
                    } finally { demo.close() }
                    SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                        assertEquals(26, db.version)
                        db.execSQL("DROP TABLE OrderLinkData")
                    }
                }
                val db = open()
                val epoch = try {
                    assertEquals(listOf(finance), db.appDao().getAllFinances())
                    assertEquals(listOf(category), db.appDao().getAllFinanceCategories())
                    if (version == 26) assertEquals("32.15", db.appDao().expenseLimits().single().amount.toPlainString())
                    db.bankDao().insertAccount(account)
                    db.bankDao().epoch()
                } finally { db.close() }
                val reopened = open()
                try {
                    assertEquals(listOf(account), reopened.bankDao().accounts())
                    assertEquals(epoch, reopened.bankDao().epoch())
                    assertEquals(listOf(finance), reopened.appDao().getAllFinances())
                } finally { reopened.close() }
            } finally { context.deleteDatabase(name) }
        }
    }

    @Test fun linkingHidesBudgetRowsAndDeletingLeavesEvidence() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val bank = db.bankDao()
            dao.insertFinanceCategory(category)
            dao.insertFinance(finance)
            dao.saveExpenseLimit(ExpenseLimitData(4, "EUR", "32.15".toBigDecimal()))
            val initial = bank.epoch()
            val excluded = entry.copy(state = "transfer", financeId = finance.id)
            db.withTransaction {
                bank.insertAccount(account)
                bank.insertBatch(batch)
                bank.insertEntry(excluded)
                bank.ensureCapacity()
            }
            assertEquals(listOf(finance), dao.backupFinances())
            assertFalse(dao.hasFinanceEntries())
            assertTrue(dao.getAllFinances().isEmpty())
            assertTrue(dao.getFinanceByCategoryId(4).isEmpty())
            assertTrue(dao.getAllFinanceCategoriesWithFinances().single().financeDataList.isEmpty())
            assertTrue(dao.financePeriodRows(day, day).isEmpty())
            assertTrue(dao.financeCurrencies().isEmpty())
            assertTrue(dao.monthlyLimitEntries("2026-12", 4, "EUR").isEmpty())
            assertTrue(dao.reminderFinanceKinds().isEmpty())
            assertTrue(dao.reminderFinanceKindsOn(day, 0, 50).isEmpty())
            assertEquals(0, dao.deleteEmptyFinanceCategory(4))
            bank.updateEntry(excluded.copy(state = "budget"))
            assertEquals(listOf(finance), dao.getAllFinanceCategoriesWithFinances().single().financeDataList)
            assertEquals(listOf(finance), dao.monthlyLimitEntries("2026-12", 4, "EUR"))
            val changed = finance.copy(info = "Edited", sum = "19.15".toBigDecimal())
            dao.updateFinanceEntry(changed)
            assertEquals(8, bank.entries().single().financeId)
            dao.deleteFinance(changed)
            val deleted = excluded.copy(state = "budget", financeId = null)
            assertEquals(listOf(deleted), bank.entries())
            assertThrows(Exception::class.java) {
                dao.replaceAllAppData(emptyList(), emptyList(), listOf(category), emptyList(), emptyList(),
                    emptyList(), bankEntries = dao.backupEntries())
            }
            assertEquals(initial, bank.epoch())
            assertEquals(listOf(deleted), bank.entries())
            dao.replaceAllAppData(emptyList(), emptyList(), listOf(category), listOf(finance), emptyList(), emptyList())
            assertNotEquals(initial, bank.epoch())
            assertTrue(bank.entries().isEmpty())
            assertFalse(bank.hasDigest(batch.digest))
            assertEquals(listOf(finance), dao.getAllFinances())
        } finally { db.close() }
    }
}
