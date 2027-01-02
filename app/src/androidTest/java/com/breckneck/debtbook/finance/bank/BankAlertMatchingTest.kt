package com.breckneck.debtbook.finance.bank

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.bank.BankAccount
import com.breckneck.deptbook.domain.bank.BankRow
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import database.BankSourceLabel
import entity.FinanceCategoryData
import entity.FinanceData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import repository.BankChoice
import repository.BankStore
import util.FinanceCategoryStateData.EXPENSE

class BankAlertMatchingTest {
    @Test fun scopedMatchingAndStatementLabels() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.bankDao()
            val account = BankAccount("a", "eu.test", "Main", "EUR", "1234")
            dao.insertAccount(account)
            db.appDao().insertFinanceCategory(FinanceCategoryData(4, "Food", EXPENSE, "#123456", 123))
            val store = BankStore(db)
            val epoch = dao.epoch()
            val row = BankRow("2026-12-31", "9007199254740993.01".toBigDecimal(), "EUR", false)
            val legacy = FinanceData(0, row.amount, LedgerDate.localDate("2027-01-03")!!, null, 4, "EUR")
            val different = row.copy(amount = "9007199254740993.02".toBigDecimal())
            dao.insertFinances(listOf(legacy, legacy.copy(sum = different.amount, currency = "USD"),
                legacy.copy(sum = different.amount, calendarDay = "2027-01-04")))
            store.receive("a", "mask", row, 4, epoch, account.copy(mask = "9999")) { true }
            assertTrue(dao.batches().isEmpty())
            store.receive("a", "legacy", row, 4, epoch, account) { true }
            assertEquals("review", dao.entries().single().state)
            repeat(2) { store.receive("a", "new", different, 4, epoch, account) { true } }
            val budget = dao.entries().single { it.state == "budget" }
            val label = BankSourceLabel(requireNotNull(budget.financeId), "Main", true)
            assertEquals(listOf(label), dao.sourceLabels().first())
            val preview = store.preview(account, listOf(different), "file", "")
            store.commit(preview, mapOf(0 to BankChoice.Link(budget.id)))
            assertEquals(listOf(label.copy(unverified = false)), dao.sourceLabels().first())
            store.receive("a", "repeat", different, 4, epoch, account) { true }
            assertEquals(2, store.read().pending.size)
            assertEquals(4, dao.finances().size)
        } finally { db.close() }
    }
}
