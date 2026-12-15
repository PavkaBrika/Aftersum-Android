package com.breckneck.debtbook.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.deptbook.domain.model.DepositRemoval
import com.breckneck.deptbook.domain.usecase.Goal.GoalCurrencyPrecisionMismatch
import com.google.gson.JsonParser
import database.AppDataBase
import database.DatabaseMigrations
import entity.GoalData
import entity.GoalDepositData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.util.Date

class GoalSavingsRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun newGoalReturnsTheIdUsedByItsInitialSavingsEntry() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val draft = GoalData(0, "Trip", "30000".toBigDecimal(), "6000".toBigDecimal(), "RUB",
                photoPath = null, creationDate = Date(1000), goalDate = null)
            val goalId = dao.createGoal(draft)
            assertEquals("Trip", checkNotNull(dao.getGoal(goalId)).name)
            assertEquals(GoalDepositData(
                id = 0, sum = draft.savedSum, date = draft.creationDate, goalId = goalId, isInitial = true,
            ), dao.getGoalDepositsByGoalId(goalId).single().copy(id = 0))

            val goalWithoutSavings = dao.createGoal(draft.copy(savedSum = BigDecimal.ZERO))
            assertEquals("Trip", checkNotNull(dao.getGoal(goalWithoutSavings)).name)
            assertEquals(emptyList<GoalDepositData>(), dao.getGoalDepositsByGoalId(goalWithoutSavings))
        } finally {
            db.close()
        }
    }

    @Test fun deletingOneOfTwoMatchingDepositsPreservesOpeningAdjustmentAndRejectsStaleConfirmation() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val opening = "12.25".toBigDecimal()
            val id = dao.insertGoal(GoalData(0, "Kit", BigDecimal.TEN, opening, "USD", null, Date(), null)).toInt()
            val deposit = GoalDepositData(0, "0.75".toBigDecimal(), Date(1000), id)
            repeat(2) { dao.addGoalDeposit(deposit.copy()) }
            val rows = dao.getGoalDepositsByGoalId(id).sortedBy { it.id }
            val removal = DepositRemoval(id, rows.last().toDomain(), opening, "USD", "13.00".toBigDecimal())
            assertThrows(IllegalArgumentException::class.java) {
                dao.removeGoalDeposit(removal.copy(currency = "EUR"))
            }
            assertThrows(IllegalArgumentException::class.java) {
                dao.removeGoalDeposit(removal.copy(balanceAfter = opening))
            }
            assertAmount("13.75", dao.getGoal(id)!!.savedSum)
            assertEquals(rows, dao.getGoalDepositsByGoalId(id).sortedBy { it.id })

            dao.removeGoalDeposit(removal)
            assertThrows(IllegalArgumentException::class.java) { dao.removeGoalDeposit(removal) }
            assertEquals(rows.first(), dao.getGoalDepositsByGoalId(id).single())
            assertAmount("13", dao.getGoal(id)!!.savedSum)
            assertAmount("12.25", dao.getGoal(id)!!.openingAdjustment)

            val adjustment = DepositRemoval(id, null, opening, "USD", deposit.sum)
            assertThrows(IllegalArgumentException::class.java) {
                dao.removeGoalDeposit(adjustment.copy(openingAdjustment = BigDecimal.ONE))
            }
            dao.removeGoalDeposit(adjustment)
            assertThrows(IllegalArgumentException::class.java) { dao.removeGoalDeposit(adjustment) }
            assertEquals(rows.first(), dao.getGoalDepositsByGoalId(id).single())
            assertAmount("0.75", dao.getGoal(id)!!.savedSum)
            assertAmount("0", dao.getGoal(id)!!.openingAdjustment)
        } finally {
            db.close()
        }
    }

    @Test fun currencyChangeChecksTargetAndCurrentHistoryEvenWhenBalanceIsWhole() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val id = dao.createGoal(GoalData(0, "Trip", BigDecimal.TEN, BigDecimal.ONE, "USD", null, Date(), null))
            val draft = checkNotNull(dao.getGoal(id)).copy(currency = "JPY")
            assertThrows(GoalCurrencyPrecisionMismatch::class.java) {
                dao.updateGoalDetails(draft.copy(sum = "10.01".toBigDecimal()))
            }
            dao.addGoalDeposit(GoalDepositData(0, "0.49".toBigDecimal(), Date(), id))
            dao.addGoalDeposit(GoalDepositData(0, "-0.49".toBigDecimal(), Date(), id))
            assertThrows(GoalCurrencyPrecisionMismatch::class.java) { dao.updateGoalDetails(draft) }
            val unchanged = checkNotNull(dao.getGoal(id))
            assertEquals("USD", unchanged.currency)
            assertAmount("1", unchanged.savedSum)
            assertEquals(3, dao.getGoalDepositsByGoalId(id).size)
            dao.updateGoalDetails(draft.copy(currency = "EUR"))
            assertEquals("EUR", checkNotNull(dao.getGoal(id)).currency)
        } finally {
            db.close()
        }
    }

    @Test fun legacyFractionalYenCanBeChangedBackToDollarsAndWithdrawn() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            val id = dao.createGoal(GoalData(0, "Trip", BigDecimal.TEN, "0.47".toBigDecimal(), "JPY", null, Date(), null))
            val goal = checkNotNull(dao.getGoal(id))
            dao.updateGoalDetails(goal.copy(name = "Renamed"))
            dao.updateGoalDetails(goal.copy(currency = "USD"))
            dao.addGoalDeposit(GoalDepositData(0, "-0.47".toBigDecimal(), Date(), id))
            assertAmount("0", checkNotNull(dao.getGoal(id)).savedSum)
        } finally {
            db.close()
        }
    }

    @Test fun editingMigratedGoalKeepsCurrentSavingsAndHistoryAfterReopen() {
        val name = "goal-savings-room-18"
        context.deleteDatabase(name)
        try {
            createRoom18Fixture(name)
            fun withDatabase(test: (AppDataBase) -> Unit) {
                val db = Room.databaseBuilder(context, AppDataBase::class.java, name)
                    .addMigrations(*DatabaseMigrations.ALL).build()
                try {
                    test(db)
                } finally {
                    db.close()
                }
            }
            withDatabase { db ->
                val dao = db.appDao()
                val draft = checkNotNull(dao.getGoal(1))
                assertAmount("100", draft.savedSum)
                assertAmount("80.25", draft.openingAdjustment)
                assertAmount("19.75", dao.getGoalDepositsByGoalId(1).single().sum)

                // The form was opened against the old balance before the other write.
                dao.addGoalDeposit(GoalDepositData(0, "60".toBigDecimal(), Date(2000), 1))
                dao.updateGoalDetails(draft.copy(
                    name = "Renamed trip", photoPath = "/goal/replacement.png",
                    goalDate = Date(4000), goalDay = "2099-12-31",
                    openingAdjustment = BigDecimal.ZERO,
                ))
            }
            withDatabase { db ->
                val dao = db.appDao()
                val goal = checkNotNull(dao.getGoal(1))
                assertEquals("Renamed trip", goal.name)
                assertEquals("/goal/replacement.png", goal.photoPath)
                assertEquals("2099-12-31", goal.goalDay)
                assertEquals(Date(4000), goal.goalDate)
                assertEquals(Date(1000), goal.creationDate)
                assertAmount("160", goal.savedSum)
                assertAmount("80.25", goal.openingAdjustment)
                assertAmount("-5.125", checkNotNull(dao.getGoal(2)).openingAdjustment)
                assertAmount("0", checkNotNull(dao.getGoal(3)).openingAdjustment)
                val rows = dao.getAllGoalDeposits().sortedBy { it.date }
                assertEquals(listOf(1, 2, 3, 1), rows.map { it.goalId })
                assertEquals(listOf(1100L, 1200L, 1300L, 2000L), rows.map { it.date.time })
                assertEquals(listOf("19.75", "6.125", "12.5", "60"), rows.map { it.sum.toPlainString() })
                rows.forEach { assertFalse(it.isInitial) }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createRoom18Fixture(name: String) {
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("database.AppDataBase/18.json").bufferedReader().use { JsonParser.parseReader(it) }
            .asJsonObject.getAsJsonObject("database")
        val path = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            schema.getAsJsonArray("entities").forEach { row ->
                val entity = row.asJsonObject
                val table = entity.get("tableName").asString
                fun create(sql: String) = db.execSQL(sql.replace("\u0024{TABLE_NAME}", table))
                create(entity.get("createSql").asString)
                entity.getAsJsonArray("indices")?.forEach { create(it.asJsonObject.get("createSql").asString) }
            }
            db.execSQL("""
                INSERT INTO GoalData VALUES
                (1, 'Trip', '500', '100', 'USD', NULL, 1000, NULL, '80.25', NULL),
                (2, 'Adjusted', '500', '1', 'USD', NULL, 1000, NULL, '-5.125', NULL),
                (3, 'No adjustment', '500', '12.5', 'USD', NULL, 1000, NULL, '0', NULL)
            """.trimIndent())
            db.execSQL("""
                INSERT INTO GoalDepositData VALUES
                (1, '19.75', 1100, 1),
                (2, '6.125', 1200, 2),
                (3, '12.5', 1300, 3)
            """.trimIndent())
            db.version = 18
        }
    }

    private fun assertAmount(expected: String, actual: BigDecimal) =
        assertEquals(0, expected.toBigDecimal().compareTo(actual))
}
