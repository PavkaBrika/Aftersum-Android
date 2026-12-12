package com.breckneck.deptbook.domain.model

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class DatedLoansTest {
    private val today = "2026-11-20"
    private val people = listOf(HumanDomain(1, "Mike", 0.toBigDecimal(), "RUB"), HumanDomain(2, "Ann", 0.toBigDecimal(), "USD"))
    private fun loan(id: Int, sum: Int, due: String? = today, person: Int = 1) =
        DebtDomain(id, sum.toBigDecimal(), person, "Loan", "2026-11-01", dueDay = due, recordedAsLoan = true)
    private val rows = listOf(
        loan(1, -4200, "2026-11-18"), loan(2, 12400), loan(3, -950, "2026-11-27"),
        loan(4, -1000, null), loan(5, -400, person = 2), loan(6, -1200, "2026-11-28"),
    )
    private val paid = loan(7, 1200, null).copy(repaymentOfId = 1, recordedAsLoan = false)

    @Test fun `testing prices and recording a repayment preserve the same free amount`() {
        fun checkPrice(balance: Int, price: Int, debts: List<DebtDomain> = rows) =
            UntilIncome(DebtBook(people, debts).dated, "RUB", today, "2026-11-27",
                balance.toBigDecimal(), 8000.toBigDecimal(), price.toBigDecimal())
        val result = checkPrice(18000, 6500)
        assertEquals(listOf(1), result.deductions.map { it.id })
        assertEquals(5800.toBigDecimal(), result.available)
        assertEquals((-700).toBigDecimal(), result.afterPurchase)
        assertNull(result.daily)
        assertEquals("685.71", checkPrice(18000, 1000).daily?.toPlainString())
        assertEquals(4800.toBigDecimal(), checkPrice(16800, 1000, rows + paid).afterPurchase)
        assertEquals(5800.toBigDecimal(), checkPrice(18000, 0, rows + paid.copy(cancelled = true)).available)
    }

    @Test fun `follow ups include only issued open amounts with reached due dates`() {
        val later = listOf(LoanCheck(2, "2026-11-23"))
        val payments = rows + loan(8, -2400, null).copy(repaymentOfId = 2) + loan(9, 7500)
        val queue = DebtBook(people, payments).followUps(later, today)
        assertEquals(listOf(9, 2), queue.map { it.debt.id })
        assertEquals(10000.toBigDecimal(), queue.last().debt.loan.remaining)
        val closed = payments + loan(10, -10000, null).copy(repaymentOfId = 2)
        assertEquals(9, DebtBook(people, closed).followUps(later, today).single().debt.id)
    }
}
