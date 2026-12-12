package com.breckneck.debtbook.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.GoalSplitRule
import com.breckneck.deptbook.domain.model.activeLimits
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import repository.PlanningStore
import util.FinanceCategoryStateData
import java.math.BigDecimal.ZERO
import java.util.Date
import java.util.UUID

class PlanningRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
    private val dao = db.appDao()
    private var paid = false
    private val store = PlanningStore(db) { paid }

    @After fun close() = db.close()

    private fun category() = dao.insertFinanceCategory(
        FinanceCategoryData(1, "Food", FinanceCategoryStateData.EXPENSE, "#123456", 1),
    )

    @Test fun freeChoiceSpansCurrenciesAndDoesNotEraseInactiveSettings() {
        category()
        val first = ExpenseLimit(1, "EUR", 19.toBigDecimal())
        val second = ExpenseLimit(1, "USD", 27.toBigDecimal())
        store.saveLimit(first)
        assertThrows(IllegalStateException::class.java) { store.saveLimit(second) }
        paid = true
        store.saveLimit(second)
        assertEquals(listOf(first, second), store.limits().activeLimits(true))
        paid = false
        assertTrue(store.limits().activeLimits(false).isEmpty())
        store.selectLimit(second)
        assertThrows(IllegalStateException::class.java) { store.saveLimit(first) }
        assertEquals(second.copy(selected = true), store.limits().activeLimits(false).single())
        store.removeLimit(second)
        assertEquals(first, store.limits().activeLimits(false).single())
    }

    @Test fun orderLinksAreExclusiveAndNeverChangeTheJournal() {
        category()
        val entry = FinanceData(3, 9.toBigDecimal(), Date(), "Bread", 1, "EUR")
        dao.insertFinance(entry)
        val one = store.createOrder("First", "EUR")
        store.linkEntry(one, 3)
        assertThrows(IllegalStateException::class.java) { store.createOrder("Second", "EUR") }
        assertThrows(IllegalStateException::class.java) { dao.updateFinanceEntry(entry.copy(currency = "USD")) }
        paid = true
        val two = store.createOrder("Second", "EUR")
        val other = store.createOrder("Other", "USD")
        assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) { store.linkEntry(two, 3) }
        store.unlinkEntry(one, 3)
        assertThrows(IllegalStateException::class.java) { store.linkEntry(other, 3) }
        store.linkEntry(two, 3)
        paid = false
        assertThrows(IllegalStateException::class.java) { store.unlinkEntry(two, 3) }
        assertEquals(3, store.orders().size)
        assertEquals(two, store.links().single().orderId)
        assertEquals(entry, dao.getAllFinances().single())
        dao.deleteAllFinances()
        assertTrue(store.links().isEmpty())
    }

    private fun addGoal(id: Int) = GoalData(id, "Goal $id", 99.toBigDecimal(), ZERO, "EUR", null, Date(), null)
        .also { dao.createGoal(it) }.toDomain()

    @Test fun archivedGoalsAreReadOnlyAndKeepTheirMovements() {
        addGoal(1)
        val deposit = GoalDepositData(0, 5.toBigDecimal(), Date(), 1)
        dao.addGoalDeposit(deposit)
        assertThrows(IllegalStateException::class.java) { store.setArchived(1, true) }
        dao.addGoalDeposit(deposit.copy(sum = -deposit.sum))
        store.setArchived(1, true)
        assertEquals(LedgerDate.today(), dao.getGoal(1)?.archivedDay)
        assertThrows(IllegalArgumentException::class.java) { dao.addGoalDeposit(deposit) }
        assertThrows(IllegalArgumentException::class.java) { dao.updateGoalDetails(dao.getGoal(1)!!.copy(name = "Edit")) }
        store.setArchived(1, false)
        dao.addGoalDeposit(deposit)
        assertEquals(3, dao.getAllGoalDeposits().size)
    }

    @Test fun stalePreviewRevocationRetriesAndRollbackNeverCreateHalfASplit() {
        val first = addGoal(1)
        val second = addGoal(2)
        val rule = GoalSplitRule(1, 2, 60)
        val preview = rule.preview(first, second, 100.toBigDecimal())
        val request = UUID.randomUUID().toString()
        assertThrows(IllegalStateException::class.java) { store.confirmSplit(preview, request) }
        paid = true
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_second BEFORE INSERT ON GoalDepositData WHEN NEW.goalId = 2
            BEGIN SELECT RAISE(ABORT, 'test failure'); END
        """.trimIndent())
        assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) { store.confirmSplit(preview, request) }
        assertTrue(dao.getAllGoalDeposits().isEmpty())
        assertNull(store.splitRule())
        assertEquals(ZERO, dao.getGoal(1)?.savedSum)
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_second")
        dao.addGoalDeposit(GoalDepositData(0, 95.toBigDecimal(), Date(), 2))
        assertThrows(IllegalStateException::class.java) { store.confirmSplit(preview, request) }
        val updated = rule.preview(first, dao.getGoal(2)!!.toDomain(), preview.amount)
        repeat(2) { store.confirmSplit(updated, request) }
        assertEquals("60", dao.getGoal(1)!!.savedSum.toPlainString())
        assertEquals("99", dao.getGoal(2)!!.savedSum.toPlainString())
        assertEquals(2, dao.getAllGoalDeposits().count { it.splitId == request })
        assertEquals(listOf(1 to "60", 2 to "4"), store.splitDeposits(request).map { it.goalId to it.sum.toPlainString() })
        assertTrue(store.splitDeposits(UUID.randomUUID().toString()).isEmpty())
        assertEquals(rule, store.splitRule())
    }

    @Test fun scheduledCheckDoesNotMoveTheOriginalDeadline() {
        val today = LedgerDate.today()
        dao.insertHuman(Human(1, "Anne", ZERO, "EUR"))
        val loan = Debt(1, 33.toBigDecimal(), 1, "Order", today, dueDay = today)
        dao.saveDebt(loan)
        val later = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(today) + 86_400_000L)
        assertThrows(IllegalStateException::class.java) { store.scheduleCheck(1, later) }
        paid = true
        store.scheduleCheck(1, later)
        assertEquals(today, dao.getAllDebts().single().dueDay)
        assertEquals(later, store.checks().single().day)
        dao.setDebtDueDate(1, null, null, null, System.currentTimeMillis())
        assertTrue(store.checks().isEmpty())
    }
}
