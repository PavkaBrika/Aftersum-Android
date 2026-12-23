package com.breckneck.debtbook.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.util.LedgerDate
import com.google.gson.JsonParser
import database.AppDataBase
import database.DatabaseMigrations
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import repository.ExpenseLimitRepositoryImpl
import java.util.Date
import util.FinanceCategoryStateData

class FinanceCategoryRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun migrate25AndKeepMonthlyLimitsLinkedAcrossEditArchiveAndReopen() {
        val name = "finance-limits-25"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDataBase::class.java, name)
            .addMigrations(*DatabaseMigrations.ALL).build()
        val february = "2024-02-01"
        val eur = ExpenseLimit(71, "EUR", "7.15".toBigDecimal())
        val jpy = ExpenseLimit(71, "JPY", 5.toBigDecimal())
        try {
            createSchema(name, 25) {
                execSQL("""
                    INSERT INTO FinanceCategoryData VALUES
                        (71, 'Food', 1, '#123456', 123, 0, 1),
                        (72, 'Food', 1, '#ABCDEF', 234, 1, 0),
                        (73, 'Salary', 2, '#ABCDEF', 234, 0, 0)
                """.trimIndent())
                execSQL("""
                    INSERT INTO FinanceData VALUES
                        (81, '4.25', 0, 'First day', 71, 'EUR', '2024-02-01'),
                        (82, '6', 1, NULL, 71, 'EUR', '2024-02-29'),
                        (83, '11', 2, NULL, 71, 'EUR', '2024-03-01'),
                        (84, '3', 3, NULL, 71, 'JPY', '2024-02-29')
                """.trimIndent())
            }
            open().use { db ->
                val dao = db.appDao()
                val repository = ExpenseLimitRepositoryImpl(db)
                assertTrue(repository.limits().isEmpty())
                assertEquals(3, dao.getAllFinanceCategories().size)
                assertTrue(dao.getAllFinanceCategories().single { it.id == 71 }.preset)
                assertEquals(4, dao.getAllFinances().size)
                val first = dao.getAllFinances().single { it.id == 81 }
                assertEquals(FinanceData(81, "4.25".toBigDecimal(), Date(0), "First day", 71, "EUR", february), first)
                for (invalid in listOf(72, 73)) {
                    assertThrows(IllegalStateException::class.java) { repository.saveLimit(eur.copy(categoryId = invalid)) }
                }
                repository.saveLimit(eur)
                repository.saveLimit(eur)
                repository.saveLimit(jpy)
                val month = repository.progress(february)
                assertEquals(listOf("-3.10", "2"), month.map { it.remaining.toPlainString() })
                assertEquals(month.first(), repository.progress(71, "EUR", "2024-02-29"))
                assertEquals("1.15", repository.progress(71, "EUR", february, 81)!!.remaining.toPlainString())
                dao.updateFinanceEntry(first.copy(sum = "1.15".toBigDecimal()))
                assertEquals(0, repository.progress(71, "EUR", february)!!.remaining.signum())
                dao.insertFinance(first.copy(id = 85, calendarDay = null, date = requireNotNull(LedgerDate.localDate(february))))
                dao.setFinanceCategoryArchived(71, true)
                repository.saveLimit(eur.copy(amount = "9.75".toBigDecimal()))
                assertThrows(IllegalStateException::class.java) { repository.saveLimit(eur.copy(currency = "GBP")) }
            }
            open().use { db ->
                val dao = db.appDao()
                val repository = ExpenseLimitRepositoryImpl(db)
                val archived = requireNotNull(repository.progress(71, "EUR", february))
                assertTrue(archived.category.archived)
                assertEquals("-1.65", archived.remaining.toPlainString())
                assertEquals(listOf(82, 85, 81), archived.purchases.map { it.finance.id })
                assertEquals("11", repository.progress(71, "EUR", "2024-03-02")!!.spent.toPlainString())
                val options = dao.listFinanceCategoryOptions(FinanceCategoryStateData.EXPENSE)
                assertEquals(71, options.single { it.hasExpenseLimit }.category.id)
                repository.removeLimit(archived.limit)
                assertEquals(listOf(jpy), repository.limits())
                assertEquals(5, dao.getAllFinances().size)
                assertTrue(dao.mergeFinanceCategoryHistory(71, 72, 5))
                assertTrue(repository.limits().isEmpty())
                assertEquals(5, dao.countFinanceCategoryEntries(72))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun failedLimitInsertionRollsBackTheWholeReplacement() {
        Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build().use { db ->
            val dao = db.appDao()
            val category = FinanceCategoryData(71, "Food", FinanceCategoryStateData.EXPENSE, "#123456", 123)
            val old = ExpenseLimitData(71, "EUR", "1.25".toBigDecimal())
            dao.insertFinanceCategory(category)
            dao.saveExpenseLimit(old)
            val new = old.copy(categoryId = 72)
            assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
                dao.replaceAllAppData(
                    emptyList(), emptyList(), listOf(category.copy(id = 72)), emptyList(), emptyList(), emptyList(),
                    expenseLimits = listOf(new, new),
                )
            }
            assertEquals(category, dao.getAllFinanceCategories().single())
            assertEquals(old, dao.expenseLimits().single())
            assertEquals(1, dao.deleteEmptyFinanceCategory(71))
            assertTrue(dao.expenseLimits().isEmpty())
        }
    }

    @Test fun upgradeFillsOnlyMissingExpensesAndNeverReseedsOnOpen() {
        val name = "finance-presets-24"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDataBase::class.java, name)
            .addMigrations(*DatabaseMigrations.ALL).build()
        try {
            createSchema(name, 24) {
                execSQL("""
                    INSERT INTO FinanceCategoryData VALUES
                        (12, '  трАНСпорт ', 1, '#123456', 123, 0),
                        (13, 'Einkäufe', 1, '#ABCDEF', 234, 1),
                        (14, 'Cafés   et restaurants', 1, '#123456', 345, 0),
                        (15, 'Communications', 2, '#123456', 456, 0)
                """.trimIndent())
            }
            open().use { db ->
                val dao = db.appDao()
                val rows = dao.getAllFinanceCategories().sortedBy { it.id }
                assertEquals(5, rows.size)
                assertEquals("  трАНСпорт ", rows[0].name)
                assertEquals(FinanceCategoryData(13, "Einkäufe", FinanceCategoryStateData.EXPENSE,
                    "#ABCDEF", 234, archived = true), rows[1])
                val added = rows.single { it.preset }
                assertEquals(FinanceCategoryStateData.EXPENSE, added.state)
                assertEquals("Communications", added.name)
                assertEquals(0x1F4F1, added.image)
                dao.updateActiveFinanceCategory(added.id, added.name, "#FFEEDD", 789)
                assertTrue(dao.getAllFinanceCategories().single { it.id == added.id }.preset)
                dao.updateActiveFinanceCategory(added.id, "Mobile", "#FFEEDD", 789)
                assertFalse(dao.getAllFinanceCategories().single { it.id == added.id }.preset)
                assertEquals(1, dao.deleteEmptyFinanceCategory(added.id))
            }
            open().use { assertEquals(4, it.appDao().getAllFinanceCategories().size) }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun upgradeRespectsTranslatedAndArchivedExpenseNamesWithoutRetaggingOrMovingEntries() {
        val name = "finance-localized-presets-24"
        context.deleteDatabase(name)
        try {
            createSchema(name, 24) {
                execSQL("""
                    INSERT INTO FinanceCategoryData VALUES
                        (71, 'Compras', 1, '#123456', 123, 1),
                        (72, 'iletişim', 1, '#ABCDEF', 234, 0),
                        (73, 'ULAŞIM', 1, '#123456', 345, 0),
                        (74, 'Bar e ristoranti', 2, '#123456', 456, 0)
                """.trimIndent())
                execSQL("INSERT INTO FinanceData VALUES (81, '4.25', 0, NULL, 71, 'EUR', '2024-02-29')")
            }
            repeat(2) {
                Room.databaseBuilder(context, AppDataBase::class.java, name)
                    .addMigrations(*DatabaseMigrations.ALL).build().use { db ->
                        val rows = db.appDao().getAllFinanceCategories()
                        assertEquals("Cafés and restaurants", rows.single { it.preset }.name)
                        assertEquals(mapOf(71 to "Compras", 72 to "iletişim", 73 to "ULAŞIM", 74 to "Bar e ristoranti"),
                            rows.filterNot { it.preset }.associate { it.id to it.name })
                        assertTrue(rows.single { it.id == 71 }.archived)
                        assertEquals(FinanceData(81, "4.25".toBigDecimal(), Date(0), null, 71, "EUR", "2024-02-29"),
                            db.appDao().getAllFinances().single())
                    }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun orderUsesEntryCountsAcrossCurrenciesAndKeepsArchiveAndTiesStable() {
        Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build().use { db ->
            val dao = db.appDao()
            val expense = FinanceCategoryStateData.EXPENSE
            val income = FinanceCategoryStateData.INCOME
            fun add(id: Int, name: String, type: FinanceCategoryStateData = expense, archived: Boolean = false) {
                dao.insertFinanceCategory(FinanceCategoryData(id, name, type, "#123456", 123, archived))
            }
            add(1, "Rare")
            add(2, "Often")
            add(3, "Food")
            add(4, "Old", archived = true)
            add(5, "Older", archived = true)
            add(6, "Salary", income)
            add(7, "Other", income)
            fun order(type: FinanceCategoryStateData) = dao.listFinanceCategoryOptions(type).map { it.category.id }
            assertEquals(listOf(3, 1, 2, 4, 5), order(expense))
            fun entry(id: Int, currency: String = "EUR") =
                dao.insertFinance(FinanceData(0, (if (id == 1) 1000 else 1).toBigDecimal(), Date(), null, id, currency))
            entry(1)
            entry(2)
            entry(7)
            repeat(3) { entry(5) }
            assertEquals(listOf(1, 2, 3, 4, 5), order(expense))
            entry(2, "USD")
            assertEquals(listOf(2, 1, 3, 4, 5), order(expense))
            assertEquals(listOf(7, 6), order(income))
        }
    }

    @Test
    fun migratingAndArchivingACategoryPreservesItsTransactions() {
        val name = "finance-category-migration-23"
        context.deleteDatabase(name)
        try {
            createVersion23Database(name)
            val db = Room.databaseBuilder(context, AppDataBase::class.java, name)
                .addMigrations(*DatabaseMigrations.ALL)
                .build()
            try {
                val dao = db.appDao()
                val original = dao.getAllFinances().sortedBy { it.id }
                assertEquals(listOf("EUR", "RUB"), original.map { it.currency })

                val categories = dao.listFinanceCategoryOptions(FinanceCategoryStateData.EXPENSE)
                assertEquals(listOf(71, 72), categories.filterNot { it.category.preset }.map { it.category.id })
                assertEquals(4, categories.count { it.category.preset })
                assertTrue(categories.none { it.category.archived })
                assertEquals(71, categories.single { it.hasTransactions }.category.id)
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
                val archived = dao.getAllFinanceCategoriesWithFinances().single { it.financeCategoryData.id == 71 }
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

    private fun createSchema(name: String, version: Int, seed: SQLiteDatabase.() -> Unit) {
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("database.AppDataBase/$version.json").bufferedReader().use { JsonParser.parseReader(it) }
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
            db.seed()
            db.version = version
        }
    }

    private fun createVersion23Database(name: String) = createSchema(name, 23) {
        execSQL("""
            INSERT INTO FinanceCategoryData VALUES
                (71, 'Used', 1, '#123456', 123),
                (72, 'Empty', 1, '#123456', 123)
        """.trimIndent())
        execSQL("""
            INSERT INTO FinanceData VALUES
                (81, '4.25', 1735689600000, 'Old record', 71, 'EUR', '2025-01-01'),
                (82, '6', 1767225600000, NULL, 71, 'RUB', '2026-01-01')
        """.trimIndent())
    }
}

private inline fun <T> AppDataBase.use(block: (AppDataBase) -> T): T = try {
    block(this)
} finally {
    close()
}
