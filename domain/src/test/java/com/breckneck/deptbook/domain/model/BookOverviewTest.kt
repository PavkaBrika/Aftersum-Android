package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.util.Date
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BookOverviewTest {
    private val today = "2026-11-20"
    private val people = listOf(
        HumanDomain(1, "Mikhail", (-4200).toBigDecimal(), "RUB", 0.toBigDecimal()),
        HumanDomain(2, "Anna", 12400.toBigDecimal(), "RUB", 0.toBigDecimal()),
        HumanDomain(3, "USD", 80.toBigDecimal(), "USD"),
    )
    private val loans = listOf(
        DebtDomain(1, (-4200).toBigDecimal(), 1, "Tickets", "2026-11-01", dueDay = "2026-11-18"),
        DebtDomain(2, 16000.toBigDecimal(), 2, "Order", "2026-11-01", dueDay = "2026-11-21"),
        DebtDomain(3, (-3600).toBigDecimal(), 2, null, "2026-11-02", repaymentOfId = 2),
    )
    private val first = ExpenseLimit(1, "RUB", 5000.toBigDecimal(), true)
    private val second = ExpenseLimit(2, "RUB", 800.toBigDecimal())
    private val target = Goal(1, "Headphones", 18000.toBigDecimal(), 12000.toBigDecimal(), "RUB", null,
        Date(0), null, goalDay = "2026-11-26")
    private fun category(id: Int, amount: Int, day: String = today) = FinanceCategoryWithFinances(
        FinanceCategory(id, "Category $id", FinanceCategoryState.EXPENSE, "#123456", 1),
        financeList = mutableListOf(Finance(id, amount.toBigDecimal(), Date(0), "", id, "RUB", day)),
    )
    private val book = FinanceBook(listOf(
        category(1, 3650), category(2, 960), category(3, 1240), category(4, 9000, "2026-11-21"),
    ))

    private fun overview(
        paid: Boolean = true,
        currency: String = "RUB",
        goals: List<Goal> = listOf(target.copy(id = 2, goalDay = "2027-03-01"), target),
        rows: List<DebtDomain> = loans,
        limits: List<ExpenseLimit> = listOf(first, second),
    ) = BookOverview(today, "RUB", currency, DebtBook(people, rows), goals, book, limits, paid)

    @Test fun `loan balances limits expenses and goals have independent scopes`() {
        val paid = overview()
        assertEquals(1, paid.urgent?.id)
        assertEquals(2, paid.upcoming?.id)
        assertEquals(12400.toBigDecimal(), paid.upcoming?.loan?.remaining)
        assertEquals(4200.toBigDecimal(), paid.payable)
        assertEquals(12400.toBigDecimal(), paid.receivable)
        assertEquals(5850.toBigDecimal(), paid.expenses)
        assertEquals(6000.toBigDecimal(), paid.goal?.remaining)
        assertEquals(2, paid.limitCount)
        assertEquals((-160).toBigDecimal(), paid.priorityLimit?.remaining)
        assertFalse(paid.expensesFirst)
        val free = overview(paid = false)
        assertEquals(1, free.limitCount)
        assertEquals(1350.toBigDecimal(), free.priorityLimit?.remaining)
        val expired = overview(paid = false, limits = listOf(first.copy(selected = false), second))
        assertTrue(expired.chooseLimit)
        assertNull(expired.priorityLimit)
        val dollars = overview(currency = "USD")
        assertEquals(80.toBigDecimal(), dollars.receivable)
        assertNull(dollars.goal)
        assertNull(dollars.expenses)
        assertNull(dollars.priorityLimit)
        assertNull(dollars.urgent)
    }

    @Test fun `repaying a loan makes the next date the priority without changing expenses`() {
        val payments = listOf(loans.first().copy(id = 4, sum = 4200.toBigDecimal(), dueDay = null, repaymentOfId = 1))
        val settled = overview(rows = loans + payments)
        assertEquals(2, settled.urgent?.id)
        assertNull(settled.upcoming)
        assertEquals(5850.toBigDecimal(), settled.expenses)
    }

    @Test fun `same day prefers payable and then id while the eighth day stays below expenses`() {
        val date = "2026-11-26"
        val firstDay = loans[0].copy(dueDay = date, id = 5)
        val secondDay = loans[1].copy(dueDay = date, id = 1)
        assertEquals(4, overview(rows = listOf(secondDay, firstDay, firstDay.copy(id = 4))).urgent?.id)
        val quiet = overview(rows = listOf(firstDay.copy(dueDay = "2026-11-27")), goals = emptyList(), limits = listOf(first))
        assertNull(quiet.urgent)
        assertEquals(5, quiet.upcoming?.id)
        assertTrue(quiet.expensesFirst)
    }

    @Test fun `goals skip reached and archived and prefer upcoming then expired then undated`() {
        val expired = target.copy(id = 3, goalDay = "2026-11-05")
        val noDate = target.copy(id = 4, goalDay = null)
        val archived = target.copy(id = 5, archivedDay = today, savedSum = 0.toBigDecimal())
        val done = target.copy(id = 6, savedSum = target.sum)
        val group = listOf(archived, noDate, done, expired)
        assertEquals(target, overview(goals = group + target).goal?.goal)
        assertEquals(expired, overview(goals = group).goal?.goal)
        assertEquals(noDate, overview(goals = group - expired).goal?.goal)
    }

    @Test fun `journal totals change the card not the individual deadline`() {
        val debts = DebtBook(people, loans, mapOf(1 to 5000.toBigDecimal()))
        val data = BookOverview(today, "RUB", null, debts, emptyList(), book, emptyList(), false)
        assertEquals(13200.toBigDecimal(), data.receivable)
        assertEquals(0, data.payable.signum())
        assertEquals(4200.toBigDecimal(), data.urgent?.loan?.remaining)
    }
}
