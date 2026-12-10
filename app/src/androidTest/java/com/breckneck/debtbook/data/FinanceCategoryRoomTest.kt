package com.breckneck.debtbook.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonParser
import database.AppDataBase
import database.DatabaseMigrations
import entity.FinanceCategoryData
import entity.FinanceData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import util.FinanceCategoryStateData

class FinanceCategoryRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun migratingAndArchivingACategoryPreservesItsTransactions() {
        val name = "finance-category-migration-23"
        context.deleteDatabase(name)
        try {
            createVersion23Database(name)
            val db = Room.databaseBuilder(context, AppDataBase::class.java, name)
                .addMigrations(DatabaseMigrations.MIGRATION_23_24)
                .build()
            try {
                val dao = db.appDao()
                val original = dao.getAllFinances().sortedBy { it.id }
                assertEquals(listOf("EUR", "RUB"), original.map { it.currency })

                val categories = dao.listFinanceCategoryOptions(FinanceCategoryStateData.EXPENSE)
                assertEquals(listOf(71, 72), categories.map { it.category.id })
                assertTrue(categories.none { it.category.archived })
                assertEquals(listOf(true, false), categories.map { it.hasTransactions })
                assertEquals(0, dao.deleteEmptyFinanceCategory(71))
                assertEquals(1, dao.setFinanceCategoryArchived(72, true))
                assertEquals(0, dao.deleteEmptyFinanceCategory(72))
                assertEquals(1, dao.setFinanceCategoryArchived(72, false))
                assertEquals(1, dao.deleteEmptyFinanceCategory(72))

                assertEquals(1, dao.updateActiveFinanceCategory(71, "Renamed", "#ABCDEF", 456))
                val renamed = dao.getAllFinanceCategoriesWithFinances().single { it.financeCategoryData.id == 71 }
                assertEquals("Renamed", renamed.financeCategoryData.name)
                assertEquals("#ABCDEF", renamed.financeCategoryData.color)
                assertEquals(456, renamed.financeCategoryData.image)
                assertEquals(FinanceCategoryStateData.EXPENSE, renamed.financeCategoryData.state)
                assertEquals(original, renamed.financeDataList.sortedBy { it.id })
                assertEquals(0, dao.updateActiveFinanceCategory(9999, "Missing", "#ABCDEF", 456))

                assertEquals(1, dao.setFinanceCategoryArchived(71, true))
                assertEquals(0, dao.updateActiveFinanceCategory(71, "Archived", "#ABCDEF", 456))
                assertFalse(dao.isFinanceCategoryActive(71))
                val archived = dao.getAllFinanceCategoriesWithFinances().single()
                assertTrue(archived.financeCategoryData.archived)
                assertEquals(original, archived.financeDataList.sortedBy { it.id })
                assertThrows(IllegalStateException::class.java) {
                    dao.insertFinanceForActiveCategory(original.first().copy(id = 0))
                }

                val edited = original.first().copy(info = "Edited")
                dao.updateFinanceEntry(edited)
                assertEquals(edited, dao.getAllFinances().single { it.id == edited.id })

                assertEquals(1, dao.setFinanceCategoryArchived(71, false))
                assertTrue(dao.isFinanceCategoryActive(71))
                dao.insertFinanceForActiveCategory(edited.copy(id = 0))
                assertEquals(3, dao.getAllFinances().size)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun movingAnEntryRequiresAnActiveCategoryOfTheSameType() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val source = FinanceCategoryData(0, "Source", FinanceCategoryStateData.EXPENSE, "#123456", 123)
            val sourceId = dao.insertFinanceCategory(source).toInt()
            val targetId = dao.insertFinanceCategory(source.copy(name = "Target", archived = true)).toInt()
            val wrongTypeId = dao.insertFinanceCategory(
                source.copy(name = "Income", state = FinanceCategoryStateData.INCOME),
            ).toInt()
            dao.insertFinance(FinanceData(0, 128.toBigDecimal(), Date(), "Fixture", sourceId, "RUB"))
            val original = dao.getAllFinances().single()
            val moved = original.copy(financeCategoryId = targetId)

            assertThrows(IllegalStateException::class.java) { dao.updateFinanceEntry(moved) }
            assertThrows(IllegalStateException::class.java) {
                dao.updateFinanceEntry(original.copy(financeCategoryId = wrongTypeId))
            }
            assertEquals(original, dao.getAllFinances().single())

            dao.setFinanceCategoryArchived(targetId, false)
            dao.updateFinanceEntry(moved)
            assertEquals(moved, dao.getAllFinances().single())
        } finally {
            db.close()
        }
    }

    @Test fun restoreKeepsDuplicateHistoriesUntilAnExplicitMerge() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val source = FinanceCategoryData(71, "Transit", FinanceCategoryStateData.EXPENSE, "#123456", 123)
            val target = source.copy(id = 72, archived = true)
            val income = source.copy(id = 73, state = FinanceCategoryStateData.INCOME)
            val original = listOf(
                FinanceData(81, "18.65".toBigDecimal(), Date(1735689600000), "Original", source.id, "USD", "2025-01-01"),
                FinanceData(82, "12.34".toBigDecimal(), Date(1767225600000), null, target.id, "EUR", "2026-01-01"),
                FinanceData(83, "4.25".toBigDecimal(), Date(1735689600001), "Other currency", source.id, "CHF", "2025-01-01"),
            )
            dao.replaceAllAppData(emptyList(), emptyList(), listOf(source, target, income), original, emptyList(), emptyList())
            assertEquals(listOf(source, target, income), dao.getAllFinanceCategories().sortedBy { it.id })
            assertEquals(original, dao.getAllFinances().sortedBy { it.id })
            assertEquals(original.last(), dao.latestFinanceCategoryEntry(source.id))

            assertFalse(dao.mergeFinanceCategoryHistory(source.id, source.id, 2))
            assertFalse(dao.mergeFinanceCategoryHistory(source.id, income.id, 2))
            assertFalse(dao.mergeFinanceCategoryHistory(source.id, target.id, 1))
            assertFalse(dao.mergeFinanceCategoryHistory(source.id, 9898, 2))
            assertEquals(original, dao.getAllFinances().sortedBy { it.id })
            assertEquals(listOf(source, target, income), dao.getAllFinanceCategories().sortedBy { it.id })

            assertTrue(dao.mergeFinanceCategoryHistory(source.id, target.id, 2))
            assertEquals(listOf(target, income), dao.getAllFinanceCategories().sortedBy { it.id })
            assertEquals(original.map { it.copy(financeCategoryId = target.id) }, dao.getAllFinances().sortedBy { it.id })
            assertFalse(dao.mergeFinanceCategoryHistory(source.id, target.id, 2))
        } finally {
            db.close()
        }
    }

    private fun createVersion23Database(name: String) {
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("database.AppDataBase/23.json").bufferedReader().use { JsonParser.parseReader(it) }
            .asJsonObject.getAsJsonObject("database").getAsJsonArray("entities")
        val path = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            for (entity in schema) {
                val table = entity.asJsonObject
                val tableName = table.get("tableName").asString
                fun create(sql: String) = db.execSQL(sql.replace("\u0024{TABLE_NAME}", tableName))
                create(table.get("createSql").asString)
                for (index in table.getAsJsonArray("indices")?.toList().orEmpty()) {
                    create(index.asJsonObject.get("createSql").asString)
                }
            }
            db.execSQL("""
                INSERT INTO FinanceCategoryData VALUES
                    (71, 'Used', 1, '#123456', 123),
                    (72, 'Empty', 1, '#123456', 123)
            """.trimIndent())
            db.execSQL("""
                INSERT INTO FinanceData VALUES
                    (81, '4.25', 1735689600000, 'Old record', 71, 'EUR', '2025-01-01'),
                    (82, '6', 1767225600000, NULL, 71, 'RUB', '2026-01-01')
            """.trimIndent())
            db.version = 23
        }
    }
}
