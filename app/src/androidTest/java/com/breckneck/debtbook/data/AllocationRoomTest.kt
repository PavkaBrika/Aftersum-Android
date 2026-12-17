package com.breckneck.debtbook.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.Receivables
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.Human
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AllocationRoomTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDataBase::class.java).build()
    private val dao = db.appDao()
    private fun rows() = dao.getAllDebtsById(1)
    private fun owner() = requireNotNull(dao.getHuman(1))
    private fun book() = requireNotNull(Receivables.from(owner().toDomain(), rows().map { it.toDomain() }))
    private fun allocation(first: Int = 1500, second: Int = 1500) = RepaymentAllocation(book(), (first + second).toBigDecimal(),
        mapOf(1 to first.toBigDecimal(), 2 to second.toBigDecimal()), UUID.randomUUID().toString())

    @Before fun setUp() {
        dao.insertHuman(Human(1, "Олег", BigDecimal.ZERO, "RUB"))
        listOf(1500, 1500, 3000, -1000).forEachIndexed { i, amount ->
            dao.saveDebt(Debt(i + 1, amount.toBigDecimal(), 1, "Счёт " + i, "2026-11-15", dueDay = "2027-01-10",
                reminderMinute = 600, reminderToken = UUID.randomUUID().toString(), recordedAsLoan = true))
        }
    }

    @After fun tearDown() = db.close()

    @Test fun settlesBothVisitsKeepsPartsAndRestoresOnlyOneVisitWhenCancelled() {
        val request = allocation()
        assertEquals(AllocationResult.SAVED, dao.allocateRepayments(request))
        assertEquals(AllocationResult.ALREADY_RECORDED, dao.allocateRepayments(request))
        val after = rows()
        assertEquals(6, after.size)
        assertEquals(0, owner().sumDebt.compareTo(2000.toBigDecimal()))
        assertEquals(setOf(3, 4), after.filter { it.reminderToken != null }.map { it.id }.toSet())
        assertEquals(setOf(3), book().byId.keys)
        val written = after.filter { it.repaymentOfId != null }
        assertTrue(written.all { it.date == LedgerDate.today() && !it.cancelled })
        dao.removeDebt(written.single { it.repaymentOfId == 1 })
        assertEquals(AllocationResult.ALREADY_RECORDED, dao.allocateRepayments(request))
        assertEquals(setOf(1, 3), book().byId.keys)
        assertEquals(0, owner().sumDebt.compareTo(3500.toBigDecimal()))
    }

    @Test fun changedBalancesRequireReselectionAndPartialPaymentsKeepReminders() {
        val stale = allocation(100, 200)
        assertEquals(AllocationResult.SAVED, dao.allocateRepayments(allocation(1500, 300)))
        assertEquals(AllocationResult.CHANGED, dao.allocateRepayments(stale))
        assertEquals(6, rows().size)
        assertEquals(setOf(2, 3, 4), rows().filter { it.reminderToken != null }.map { it.id }.toSet())
        assertEquals(0, book().byId.getValue(2).remaining.compareTo(1200.toBigDecimal()))
    }

    @Test fun failureOnTheSecondWriteRollsBackEverythingIncludingReminders() {
        val before = rows()
        val person = owner()
        val request = allocation()
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_second BEFORE INSERT ON debt WHEN NEW.repaymentOfId = 2 " +
                "BEGIN SELECT RAISE(ABORT, 'second payment failed'); END",
        )
        try {
            dao.allocateRepayments(request)
            fail("Second write should fail")
        } catch (e: SQLiteException) {
            assertTrue(e.message.orEmpty().contains("second payment failed"))
        }
        assertEquals(before, rows())
        assertEquals(person, owner())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_second")
        assertEquals(AllocationResult.SAVED, dao.allocateRepayments(request))
    }

    @Test fun concurrentSavesUseOneSnapshot() {
        val request = allocation(100, 200)
        val other = allocation(300, 400)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val results = executor.invokeAll(listOf(request, other).map { payment -> Callable { dao.allocateRepayments(payment) } })
            assertEquals(setOf(AllocationResult.SAVED, AllocationResult.CHANGED), results.map { it.get() }.toSet())
            assertEquals(6, rows().size)
            assertEquals(4, rows().count { it.reminderMinute == 600 })
        } finally {
            executor.shutdownNow()
        }
    }
}
