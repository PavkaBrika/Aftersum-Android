package com.breckneck.debtbook.finance.bank

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import entity.FinanceData
import entity.ExpenseLimitData
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import repository.*
import util.FinanceCategoryStateData.*

class BankStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val a = BankAccount("a", "ru.sber", "A", "RUB")
    private val b = BankAccount("b", "ru.tbank", "B", "RUB")
    private val transfer = BankRow("2026-01-07", 20000.toBigDecimal(), "RUB", false, externalId = "A2", kind = "own", transferRef = "my-transfer")
    private val food = BankRow("2026-01-08", 2400.toBigDecimal(), "RUB", false, externalId = "B2")
    private val coffee = BankRow("2026-01-09", 340.toBigDecimal(), "RUB", false, externalId = "B3")
    private val income = BankRow("2026-01-05", 80000.toBigDecimal(), "RUB", true, externalId = "A1")

    private fun withBook(block: suspend (AppDataBase, BankStore) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            dao.insertFinanceCategory(FinanceCategoryData(1, "Cafe", EXPENSE, "#345345", 1))
            dao.insertFinanceCategory(FinanceCategoryData(2, "Food", EXPENSE, "#453453", 2))
            dao.insertFinanceCategory(FinanceCategoryData(3, "Salary", INCOME, "#555555", 3))
            dao.saveExpenseLimit(ExpenseLimitData(1, "RUB", 1000.toBigDecimal()))
            dao.saveExpenseLimit(ExpenseLimitData(2, "RUB", 3000.toBigDecimal()))
            db.bankDao().insertAccount(a)
            db.bankDao().insertAccount(b)
            block(db, BankStore(db))
        } finally {
            db.close()
        }
    }

    @Test fun correctWithoutLosingTheSourceOrReopeningTheBudgetOnReplay() = withBook { _, store ->
        val review = store.preview(b, listOf(food), "correction", "")
        val choice = BankChoice.Record(1, 95.toBigDecimal(), "2026-01-07", false)
        assertTrue(store.commit(review, mapOf(0 to choice)))
        val revisedFile = store.preview(b, listOf(food), "another", "")
        assertEquals(BankReason.REPEAT, revisedFile.matches.single().reason)
        assertTrue(store.commit(revisedFile, emptyMap()))
        val book = store.read()
        val payment = book.finances.single()
        assertEquals(95.toBigDecimal(), payment.sum)
        assertEquals(1, payment.financeCategoryId)
        assertEquals("2026-01-07", payment.calendarDay)
        assertEquals(food.amount, book.entries.first().amount)
        val changed = store.preview(b, listOf(food.copy(amount = 110.toBigDecimal())), "changed", "")
        assertEquals(BankReason.CONFLICT, changed.matches.single().reason)
        assertTrue(store.commit(changed, emptyMap()))
        assertEquals(listOf(payment), store.read().finances)
    }

    @Test fun manualLinkBeyondTheFirstPage() = withBook { db, store ->
        repeat(41) {
            db.appDao().insertFinance(FinanceData(it + 1, coffee.amount, LedgerDate.localDate(coffee.day)!!,
                "cafe", 1, "RUB", coffee.day))
        }
        val review = store.preview(b, listOf(coffee), "many", "")
        val firstPage = review.matches.single().manual
        assertEquals(40, firstPage.size)
        val last = review.book.index.match(review.rows.single(), limit = Int.MAX_VALUE).manual.single { it !in firstPage }
        assertTrue(store.commit(review, mapOf(0 to BankChoice.Attach(last))))
        assertEquals(last, store.read().entries.single().financeId)
        assertEquals(41, store.read().finances.size)
    }

    @Test fun controlBookInBothOrdersWithAndWithoutReferences() {
        for (reverse in listOf(false,true)) for (identified in listOf(false,true)) withBook { db, store ->
            val dao = db.appDao()
            val epoch = store.read().epoch
            fun BankRow.variant() = if (identified) this else copy(externalId = null, transferRef = null)
            val manual = FinanceData(91, coffee.amount, LedgerDate.localDate(coffee.day)!!, "встреча", 1, "RUB", coffee.day)
            dao.insertFinance(manual)
            val fromA = listOf(income, transfer).map { it.variant() }
            val fromB = listOf(transfer.copy(income = true, externalId = "B1"), food, coffee, coffee.copy(externalId = "B4")).map { it.variant() }
            suspend fun push() {
                repeat(2) { store.receive(b.id, "delivery", food.copy(externalId = null), 2, epoch) { true } }
            }
            suspend fun importA() {
                val data = store.preview(a, fromA, "first", "")
                val choices = mutableMapOf<Int, BankChoice>(0 to BankChoice.Record(3))
                if (reverse && !identified) choices[1] = BankChoice.Transfer(data.book.entries.single { it.kind == "own" }.id)
                assertTrue(store.commit(data, choices))
                assertFalse(store.commit(data, choices))
            }
            if (!reverse) { push(); importA() }
            val preview = store.preview(b, fromB, "second", "")
            val choices = mutableMapOf<Int, BankChoice>(2 to BankChoice.Attach(91), 3 to BankChoice.Record(1))
            if (!reverse && !identified) choices[0] = BankChoice.Transfer(preview.book.entries.single { it.kind == "own" }.id)
            choices[1] = if (reverse) BankChoice.Record(2) else BankChoice.Link(preview.matches[1].same.single().id)
            store.commit(preview, choices)
            if (reverse) {
                importA()
                push()
                val book = store.read()
                val push = book.pending.single()
                store.decide(book, push, BankChoice.Link(book.index.match(push).same.single().id))
            }
            val overlap = store.preview(b, fromB.drop(1).reversed(), "overlap", "")
            val links = if (identified) emptyMap() else {
                val candidates = overlap.matches[0].same.filter { it.amount == coffee.amount }
                mapOf(0 to BankChoice.Link(candidates.first().id), 1 to BankChoice.Link(candidates.last().id),
                    2 to BankChoice.Link(overlap.matches[2].same.single().id))
            }
            assertTrue(store.commit(overlap, links))
            val book = store.read()
            val rows = dao.getAllFinances()
            assertEquals(4, rows.size)
            assertEquals(manual, rows.single { it.id == 91 })
            assertEquals(6, book.entries.count { it.state != "linked" })
            assertEquals(2, book.entries.count { it.state == "transfer" && it.pairId != null })
            assertEquals(80000.toBigDecimal(), rows.single { it.financeCategoryId == 3 }.sum)
            assertEquals(3080.toBigDecimal(), rows.filter { it.financeCategoryId != 3 }.sumOf { it.sum })
            assertEquals(680.toBigDecimal(), dao.monthlyLimitEntries("2026-01", 1, "RUB").sumOf { it.sum })
            assertEquals(2400.toBigDecimal(), dao.monthlyLimitEntries("2026-01", 2, "RUB").sumOf { it.sum })
            assertTrue(book.pending.isEmpty())
            val third = store.preview(b, listOf(coffee.copy(externalId = "B5").variant()), "third", "")
            store.commit(third, mapOf(0 to BankChoice.Record(1)))
            assertFalse(store.commit(third, emptyMap()))
            assertEquals(1020.toBigDecimal(), dao.monthlyLimitEntries("2026-01", 1, "RUB").sumOf { it.sum })
        }
    }

    @Test fun rollbackStalePreviewDeletionAndUndo() = withBook { db, store ->
        val dao = db.appDao()
        val initial = store.preview(b, listOf(food, coffee), "batch", "")
        val actions = mapOf(0 to BankChoice.Record(2), 1 to BankChoice.Record(1))
        assertTrue(runCatching { store.commit(initial, actions + (1 to BankChoice.Record(3))) }.isFailure)
        assertEquals(initial.book, store.read())
        store.receive(b.id, "before-restore", food, 2, "expired") { true }
        assertEquals(initial.book, store.read())
        store.receive(b.id, "push", income, null, initial.book.epoch) { true }
        assertTrue(runCatching { store.commit(initial, actions) }.exceptionOrNull() is ChangedBook)
        val fresh = store.preview(b, listOf(food, coffee), "batch", "")
        val results = coroutineScope { List(2) { async { store.commit(fresh, actions) } }.awaitAll() }
        assertEquals(1, results.count { it })
        val old = dao.getAllFinances().single { it.financeCategoryId == 2 }
        val edited = old.copy(sum = 95.toBigDecimal(), info = "retained")
        dao.updateFinanceEntry(edited)
        val other = store.preview(b, listOf(food.copy(amount = 110.toBigDecimal())), "other", "")
        assertEquals(BankReason.CONFLICT, other.matches.single().reason)
        dao.deleteFinance(dao.getAllFinances().single { it.financeCategoryId == 1 })
        assertFalse(store.commit(fresh, actions))
        assertEquals(BankReason.REPEAT, store.preview(b, listOf(coffee), "repeat", "").matches.single().reason)
        store.undo(store.read(), fresh.batch)
        assertEquals(listOf(edited), dao.getAllFinances())
    }

    @Test fun differentValuesInOneCurrencyRequireAnExplicitFeeBreakdown() = withBook { _, store ->
        store.commit(store.preview(a, listOf(transfer), "outgoing", ""), emptyMap())
        val incoming = transfer.copy(income = true, amount = 19999.toBigDecimal())
        val preview = store.preview(b, listOf(incoming), "incoming", "")
        assertNull(preview.matches.single().target)
        val pair = BankChoice.Transfer(preview.book.entries.single().id)
        assertTrue(runCatching { store.commit(preview, mapOf(0 to pair)) }.isFailure)
        assertEquals(preview.book, store.read())
    }

    @Test fun pairAndUnpairExistingRecordsAcrossYearAndCurrencies() = withBook { db, store ->
        val c = BankAccount("c", "us.chase", "C", "USD")
        db.bankDao().insertAccount(c)
        for ((account, row) in listOf(
            a to coffee.copy(day = "2025-12-31"), c to income.copy(currency = "USD", day = "2026-01-01")
        )) {
            val preview = store.preview(account, listOf(row), "same file", "")
            store.commit(preview, mapOf(0 to BankChoice.Record(if (row.income) 3 else 1)))
        }
        val book = store.read()
        val previous = db.appDao().getAllFinances()
        store.transfer(book, book.entries.first(), book.entries.last().id)
        assertTrue(db.appDao().getAllFinances().isEmpty())
        assertTrue(runCatching { store.transfer(book, book.entries.first(), book.entries.last().id) }.isFailure)
        val linked = store.read()
        store.reopen(linked, linked.entries.first())
        assertEquals(previous, db.appDao().getAllFinances())
    }
}
