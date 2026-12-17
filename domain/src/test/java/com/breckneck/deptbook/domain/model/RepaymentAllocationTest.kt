package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import java.math.BigDecimal
import java.util.UUID
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RepaymentAllocationTest {
    private val owner = HumanDomain(7, "Oleg", BigDecimal.ZERO, "RUB")
    private fun loan(id: Int, sum: String) = DebtDomain(id, BigDecimal(sum), 7, "Job $id", "2026-12-03", recordedAsLoan = true)
    private fun payment(id: Int, original: Int) = DebtDomain(id, BigDecimal("-1"), 7, null, "2026-12-04",
        repaymentOfId = original, operationId = UUID.randomUUID().toString())
    private val rows = listOf(
        loan(1, "2.05"), loan(2, "1.01"), loan(3, "-1"), loan(4, "1").copy(recordedAsLoan = false),
        loan(5, "1"), payment(6, 1), payment(7, 5), payment(8, 1).copy(cancelled = true),
    )
    private val book = requireNotNull(Receivables.from(owner, rows))
    private val request = UUID.randomUUID().toString()
    private fun allocate(amount: String, vararg parts: Pair<Int, String>, source: Receivables = book) =
        RepaymentAllocation(source, BigDecimal(amount), parts.associate { it.first to BigDecimal(it.second) }, request)

    @Test fun knownOutstandingLoansOnly() {
        assertEquals(setOf(1, 2), book.byId.keys)
        assertEquals(BigDecimal("1.05"), book.byId.getValue(1).remaining)
        assertEquals(book, Receivables.from(owner, rows.reversed()))
        assertNull(Receivables.from(owner.copy(cardMode = CardMode.JOURNAL), rows))
        assertNull(Receivables.from(null, emptyList()))
        assertThrows(IllegalArgumentException::class.java) { Receivables.from(owner.copy(id = 6), rows) }
        assertNotEquals(book, Receivables.from(owner.copy(currency = "USD"), rows))
        assertNotEquals(book, Receivables.from(owner, rows.map { if (it.id == 2) it.copy(info = "other") else it }))
    }

    @Test fun rejectMismatchOverpaymentAndWrongCurrencyPrecision() {
        for (id in listOf(3, 4, 5, 7, 99)) {
            assertThrows(IllegalArgumentException::class.java) { allocate("1", id to "1") }
        }
        for (total in listOf("2.05", "2.07")) {
            assertThrows(IllegalArgumentException::class.java) { allocate(total, 1 to "1.05", 2 to "1.01") }
        }
        assertThrows(IllegalArgumentException::class.java) { allocate("1.06", 1 to "1.06") }
        assertThrows(IllegalArgumentException::class.java) { allocate("1.00", 1 to "1.00", 2 to "0") }
        assertThrows(IllegalArgumentException::class.java) { allocate("0.99", 1 to "1", 2 to "-0.01") }
        assertThrows(IllegalArgumentException::class.java) { allocate("1.01", 1 to "0.005", 2 to "1.005") }
        assertThrows(IllegalArgumentException::class.java) { allocate("0.001", 2 to "0.001") }
        val jpy = requireNotNull(Receivables.from(owner.copy(currency = "JPY"), rows.take(2)))
        assertThrows(IllegalArgumentException::class.java) { allocate("1", 1 to "0.5", 2 to "0.5", source = jpy) }
        assertEquals(1, allocate("1", 1 to "1", source = jpy).parts.size)
    }

    @Test fun writesTwoIndependentPaymentsAndAReplayDoesNotRestoreCancelledParts() {
        val allocation = allocate("1.06", 2 to "1.01", 1 to "0.05")
        val written = allocation.payments().mapIndexed { i, row -> row.copy(id = 10 + i) }
        assertEquals(2, written.size)
        assertTrue(written.all { it.idHuman == 7 && it.date == LedgerDate.today() && it.info == null })
        assertEquals(BigDecimal("-1.06"), written.sumOf { it.sum })
        RepaymentPolicy.validate(rows + written)
        assertFalse(allocation.alreadyRecorded(rows))
        assertTrue(allocate("1.06", 1 to "0.05", 2 to "1.01").alreadyRecorded(rows + written))
        assertTrue(allocation.alreadyRecorded(rows + written.map { it.copy(cancelled = true) }))
        assertThrows(IllegalArgumentException::class.java) { allocation.alreadyRecorded(rows + written.first()) }
        assertThrows(IllegalArgumentException::class.java) { allocate("1", 2 to "1").alreadyRecorded(rows + written) }
    }
}
