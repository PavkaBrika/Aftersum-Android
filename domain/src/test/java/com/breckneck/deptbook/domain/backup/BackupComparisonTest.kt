package com.breckneck.deptbook.domain.backup

import com.breckneck.deptbook.domain.backup.BackupSection.*
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.Date

class BackupComparisonTest {
    private val day = "2026-12-17"
    private val time = Date(1794700800123L)
    private val part = Finance(1, "850".toBigDecimal(), time, "Lunch", 1, "RUB", day)
    private val meal = FinanceCategory(1, "Food", FinanceCategoryState.EXPENSE, "#FF6600", 1)
    private val debt = DebtDomain(1, "150".toBigDecimal(), 1, "Parts", day, dueDay = day, recordedAsLoan = true)
    private val goal = Goal(1, "Travel", "900".toBigDecimal(), "50".toBigDecimal(), "RUB", "local", time, null)
    private val book = AppDataLists(
        listOf(HumanDomain(1, "Person", debt.sum, "RUB", photo = "phone")),
        listOf(debt), listOf(part, part.copy(id = 2)), listOf(meal),
        listOf(goal), listOf(GoalDeposit(1, "50".toBigDecimal(), time, 1)),
        journalEntryList = listOf(JournalEntry(1, 1, 10.toBigDecimal(), day, "Supplies", "key")),
        expenseLimits = listOf(ExpenseLimit(1, "RUB", 500.toBigDecimal())),
        loanChecks = listOf(LoanCheck(1, day)),
        workOrders = listOf(WorkOrder(1, "Repair", "RUB")), orderLinks = listOf(OrderLink(1, 1)),
    )

    @Test fun sameCountsAndSameTotalsCanHideTwoCorrections() {
        val edited = book.copy(financeList = listOf(part.copy(sum = 580.toBigDecimal()),
            part.copy(id = 2, sum = 1120.toBigDecimal())))
        assertEquals(setOf(FINANCES), book.differencesFrom(edited))
        assertEquals(setOf(FINANCES), edited.differencesFrom(book))
    }

    @Test fun ignoresOrderingMoneyScaleImagesAndLocalReminderState() {
        val same = book.copy(
            financeList = book.financeList.reversed().map { it.copy(sum = it.sum.setScale(2)) },
            financeCategoryList = listOf(meal.copy(isChecked = true)),
            goalList = listOf(goal.copy(photoPath = "another-phone")),
            humanList = listOf(book.humanList.single().copy(photo = null)),
            debtList = listOf(debt.copy(reminderMinute = 630, reminderToken = "next", reminderDelivered = true)),
            expenseLimits = listOf(ExpenseLimit(1, "RUB", "500.00".toBigDecimal())),
        )
        assertTrue(book.differencesFrom(same).isEmpty())
    }

    @Test fun reportsEachChangedSectionOnlyOnce() {
        val edited = book.copy(
            financeCategoryList = listOf(meal.copy(name = "Meals")),
            debtList = listOf(debt.copy(dueDay = null)),
            goalDepositList = emptyList(),
            orderLinks = listOf(OrderLink(2, 1)), loanChecks = emptyList(),
        )
        assertEquals(BackupSection.entries.toSet(), book.differencesFrom(edited))
    }

    @Test fun journalAndRepaymentLinksCountAsDebts() {
        val payment = debt.copy(id = 2, sum = (-1).toBigDecimal(), repaymentOfId = 1)
        val paid = book.copy(debtList = listOf(debt, payment))
        assertEquals(setOf(DEBTS), paid.differencesFrom(paid.copy(
            debtList = listOf(debt, payment.copy(repaymentOfId = null)))))
        assertEquals(setOf(DEBTS), book.differencesFrom(book.copy(journalEntryList = emptyList())))
    }
}
