package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.backup.BackupCodec
import com.breckneck.deptbook.domain.util.DebtOrderAttribute
import com.breckneck.deptbook.domain.util.Filter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class PersonDebtHistoryTest {
    private val lent = DebtDomain(1, BigDecimal("1000"), 1, "Поездка", "2026-10-01", recordedAsLoan = true)
    private val borrowed = DebtDomain(2, BigDecimal("-1000"), 1, "Билеты", "2026-10-04", recordedAsLoan = true)

    private fun payment(original: DebtDomain, id: Int, amount: String, date: String) = DebtDomain(
        id, BigDecimal(amount), original.idHuman, null, date,
        repaymentOfId = original.id, operationId = "request-000000000$id"
    )

    private fun assertVisibleIn(history: PersonDebtHistory, balance: BigDecimal, vararg filters: Filter) {
        assertEquals(filters.toSet(), Filter.entries.filter { history.matches(it, balance) }.toSet())
    }

    private fun assertAmount(expected: String, actual: BigDecimal) {
        assertEquals(0, actual.compareTo(BigDecimal(expected)), "Expected $expected, got $actual")
    }

    @Test fun oppositeLoansKeepTheirOwnPaymentsWhenSettlementIsUndone() {
        val first = lent.copy(sum = BigDecimal("100"))
        val second = borrowed.copy(sum = BigDecimal("-100"))
        val partial = payment(first, 3, "-30", "2026-10-05")
        val rows = listOf(first, second, partial)
        assertAmount("70", PersonDebtHistory.from(rows).loan(first.id)!!.remaining)
        assertAmount("100", PersonDebtHistory.from(rows).loan(second.id)!!.remaining)
        val both = rows + payment(second, 4, "30", "2026-10-06")
        val final = payment(first, 5, "-70", "2026-10-07")
        val closed = PersonDebtHistory.from(both + final)
        assertEquals(first, closed.settledLoans.single().original)
        assertEquals(second, closed.openLoans.single().original)
        val reopened = PersonDebtHistory.from(both + final.copy(cancelled = true))
        assertEquals(2, reopened.openLoans.size)
        reopened.openLoans.forEach { assertAmount("70", it.remaining) }
        assertTrue(reopened.includesEntry(partial, Filter.POSITIVE))
        assertTrue(reopened.includesEntry(both.last(), Filter.NEGATIVE))
    }

    @Test fun `mixed card uses separate exact balances and stable movement keys`() {
        val income = lent.copy(id = 10, sum = BigDecimal("18000"), recordedAsLoan = false)
        val supplies = borrowed.copy(id = 11, sum = BigDecimal("-3200"), recordedAsLoan = false)
        val receipt = income.copy(id = 12, sum = BigDecimal("5400"), date = "unrecognized")
        val loan = lent.copy(id = 13, sum = BigDecimal("3000"), date = "2026-10-20")
        val payment = payment(loan, 14, "-1000", "2026-10-21")
        val outlay = JournalEntry(14, 1, BigDecimal("-450"), payment.date, null, "journal")
        val debts = listOf(receipt, loan, payment, supplies, income)
        val person = HumanDomain(1, "Store", BigDecimal("22200"), "RUB", BigDecimal.ZERO)
        val journal = CardJournal(person, debts, listOf(outlay))
        assertAmount("22200", journal.debtBalance)
        assertAmount("21750", journal.balance)
        assertEquals(listOf("debt-14", "entry-14", "debt-13", "debt-11", "debt-10", "debt-12"),
            journal.movements.map { it.key })
        assertEquals(listOf("debt-10", "debt-11", "debt-13", "debt-14", "entry-14", "debt-12"),
            journal.sortedMovements(JournalSort.OLDEST).map { it.key })
        assertEquals(listOf("debt-11", "debt-14", "entry-14", "debt-13", "debt-12", "debt-10"),
            journal.sortedMovements(JournalSort.LOWEST_AMOUNT).map { it.key })
        val principal = journal.movements.filterIsInstance<JournalMovement.Debt>().single { it.kind == JournalKind.LOAN }
        assertAmount("3000", principal.amount)
        assertAmount("2000", principal.loan!!.remaining)
        assertEquals(listOf("entry-14", "debt-11", "debt-10", "debt-12"), journal.journalEntries.map { it.key })
        assertEquals(listOf("debt-11", "entry-14"),
            journal.sortedJournalEntries(Filter.NEGATIVE, DebtOrderAttribute.Sum to true).map { it.key })
        val loansOnly = journal.statement(includeSettled = false, includeJournal = false)
        assertEquals(listOf("debt-14", "debt-13"), loansOnly.movements.map { it.key })
        assertAmount("2000", loansOnly.balance)
        val withJournal = journal.statement(includeSettled = false, includeJournal = true)
        assertEquals(journal.movements, withJournal.movements)
        assertAmount("21750", withJournal.balance)

        val cancelled = CardJournal(
            person.copy(sumDebt = BigDecimal("23200")),
            debts.map { if (it == payment) it.copy(cancelled = true) else it }, listOf(outlay),
        )
        assertAmount("22750", cancelled.displayBalance)
        assertFalse(cancelled.movements.any { it.key == "debt-${payment.id}" })
        val reopened = cancelled.movements.filterIsInstance<JournalMovement.Debt>().single { it.kind == JournalKind.LOAN }
        assertAmount("3000", reopened.loan!!.remaining)
        assertTrue(reopened.loan.repayments.isEmpty())
        val statement = cancelled.statement(includeSettled = false, includeJournal = false)
        assertEquals(listOf(reopened), statement.movements)
        assertAmount("3000", statement.balance)
    }

    @Test fun `only reproducible legacy roundoff is omitted from the balance labels`() {
        val credit = lent.copy(sum = BigDecimal("57.21"), legacyDate = lent.date, recordedAsLoan = false)
        val debit = borrowed.copy(sum = BigDecimal("-12.34"), legacyDate = borrowed.date, recordedAsLoan = false)
        val artifact = BigDecimal("0.000000000000005")
        val history = PersonDebtHistory.from(listOf(debit, credit))
        assertAmount(artifact.toPlainString(), history.openingRoundoff(artifact, "USD"))
        assertAmount("0", history.openingRoundoff(BigDecimal("7.89"), "USD"))
        assertAmount("0", history.openingRoundoff(BigDecimal("0.001"), "USD"))
        val unrelated = PersonDebtHistory.from(listOf(credit.copy(legacyDate = null), debit.copy(legacyDate = null)))
        assertAmount("0", unrelated.openingRoundoff(artifact, "USD"))
        val subCent = PersonDebtHistory.from(listOf(credit.copy(sum = BigDecimal("0.001"))))
        assertAmount("0", subCent.openingRoundoff(artifact, "USD"))
    }

    @Test fun `opposite loans keep their own outstanding balance through closure reload and cancellation`() {
        val originals = listOf(lent, borrowed)
        val initial = PersonDebtHistory.from(originals)
        assertEquals(originals, initial.openLoans.map { it.original })
        assertTrue(initial.settledLoans.isEmpty())
        assertVisibleIn(initial, BigDecimal.ZERO, Filter.ALL, Filter.POSITIVE, Filter.NEGATIVE)

        val first = payment(lent, 3, "-400", "2026-10-05")
        val partial = PersonDebtHistory.from(originals + first)
        assertAmount("600", partial.openLoans.single { it.original == lent }.remaining)
        assertAmount("1000", partial.openLoans.single { it.original == borrowed }.remaining)
        assertTrue(partial.settledLoans.isEmpty())
        assertVisibleIn(partial, first.sum, Filter.ALL, Filter.POSITIVE, Filter.NEGATIVE)

        val last = payment(lent, 4, "-600", "2026-10-06")
        val rows = listOf(last, lent, first, borrowed)
        val closed = PersonDebtHistory.from(rows)
        assertEquals(borrowed, closed.openLoans.single().original)
        assertEquals(lent, closed.settledLoans.single().original)
        assertEquals(listOf(first, last), closed.settledLoans.single().repayments)
        assertAmount("0", closed.settledLoans.single().remaining)
        assertEquals(closed.settledLoans.single(), closed.loan(lent.id))
        assertEquals(closed.openLoans.single(), closed.loan(borrowed.id))
        assertNull(closed.loan(last.id))
        assertVisibleIn(closed, borrowed.sum, Filter.ALL, Filter.NEGATIVE)

        val person = HumanDomain(1, "Анна", BigDecimal("-1000"), "RUB", BigDecimal.ZERO)
        val backup = AppDataLists(listOf(person), rows, emptyList(), emptyList(), emptyList(), emptyList())
        val codec = BackupCodec()
        val restored = codec.decode(codec.encode(backup)).data
        val archive = PersonDebtHistory.from(restored.debtList)
        assertEquals(listOf(first.id, last.id), archive.settledLoans.single().repayments.map { it.id })
        assertEquals(lent.date, archive.settledLoans.single().original.date)
        assertAmount("1000", archive.settledLoans.single().original.sum)
        assertEquals("RUB", restored.humanList.single().currency)
        assertVisibleIn(archive, person.sumDebt, Filter.ALL, Filter.NEGATIVE)

        val reopened = PersonDebtHistory.from(restored.debtList.map {
            if (it.id == last.id) it.copy(cancelled = true) else it
        })
        val loan = reopened.openLoans.single { it.original.id == lent.id }
        assertAmount("600", loan.remaining)
        assertEquals(listOf(first.id), loan.repayments.map { it.id })
        assertTrue(loan.hasRepaymentHistory)
        assertTrue(reopened.settledLoans.isEmpty())
        assertVisibleIn(reopened, first.sum, Filter.ALL, Filter.POSITIVE, Filter.NEGATIVE)
    }

    @Test fun `unlinked entries match the net balance without creating loans`() {
        val positive = lent.copy(recordedAsLoan = false)
        val negative = positive.copy(id = 2, sum = -positive.sum)
        for ((entries, filters) in listOf(
            listOf(positive) to listOf(Filter.ALL, Filter.POSITIVE),
            listOf(negative) to listOf(Filter.ALL, Filter.NEGATIVE),
            listOf(positive, negative) to listOf(Filter.ALL)
        )) {
            val history = PersonDebtHistory.from(entries)
            assertEquals(entries, history.earlyEntries)
            assertTrue(history.openLoans.isEmpty())
            assertTrue(history.settledLoans.isEmpty())
            entries.forEach { assertNull(history.loan(it.id)) }
            assertEquals(filters, Filter.entries.filter { history.matches(it, entries.sumOf { row -> row.sum }) })
        }
    }

    @Test fun `statement preserves the order of tied early entries and loans`() {
        val early = lent.copy(recordedAsLoan = false)
        val open = lent.copy(id = 3)
        val closed = open.copy(id = 2)
        val zero = early.copy(id = 4, sum = BigDecimal.ZERO)
        val full = payment(closed, 5, "-1000", "2026-10-05")
        val history = PersonDebtHistory.from(listOf(zero, closed, early, open, full))
        assertEquals(listOf(open), history.statementOriginals(includeSettled = false, includeEarlyEntries = false))
        assertEquals(listOf(open, closed), history.statementOriginals(includeSettled = true, includeEarlyEntries = false))
        assertEquals(listOf(early, open, zero), history.statementOriginals(includeSettled = false, includeEarlyEntries = true))
        assertEquals(listOf(early, open, closed, zero), history.statementOriginals(includeSettled = true, includeEarlyEntries = true))
    }

    @Test fun `due date and linked payments identify loans independently of origin`() {
        val old = borrowed.copy(recordedAsLoan = false)
        val scheduled = lent.copy(recordedAsLoan = false, dueDay = "2026-12-10")
        assertVisibleIn(PersonDebtHistory.from(listOf(old, scheduled)), BigDecimal.ZERO, Filter.ALL, Filter.POSITIVE)
        val mixed = PersonDebtHistory.from(listOf(old.copy(sum = BigDecimal("-1200")), scheduled))
        assertVisibleIn(mixed, BigDecimal("-200"), Filter.ALL, Filter.POSITIVE, Filter.NEGATIVE)
        val original = scheduled.copy(dueDay = null)
        val full = payment(original, 3, "-1000", "2026-11-12")
        val closed = PersonDebtHistory.from(listOf(old, original, full))
        assertEquals(listOf(old), closed.earlyEntries)
        assertEquals(listOf(full), closed.settledLoans.single().repayments)
        assertVisibleIn(closed, old.sum, Filter.ALL, Filter.NEGATIVE)
        val reopened = PersonDebtHistory.from(listOf(old, original, full.copy(cancelled = true)))
        assertEquals(listOf(old), reopened.earlyEntries)
        assertAmount("1000", reopened.openLoans.single().remaining)
        assertVisibleIn(reopened, BigDecimal.ZERO, Filter.ALL, Filter.POSITIVE)
    }

    @Test fun `borrowed loan preserves exact legacy amounts until the last fraction is repaid`() {
        val old = borrowed.copy(recordedAsLoan = false, sum = BigDecimal("-9007199254740993.00001"), date = "unknown legacy day")
        val first = payment(old, 3, "9007199254740993", "2026-11-02")
        val last = payment(old, 4, "0.00001", "2026-11-02")
        val partial = PersonDebtHistory.from(listOf(first, old))
        assertAmount("0.00001", partial.openLoans.single().remaining)
        assertVisibleIn(partial, old.sum + first.sum, Filter.ALL, Filter.NEGATIVE)

        val closed = PersonDebtHistory.from(listOf(last, old, first))
        val loan = closed.settledLoans.single()
        assertEquals(old, loan.original)
        assertEquals(listOf(first, last), loan.repayments)
        assertTrue(closed.openLoans.isEmpty())
        assertVisibleIn(closed, BigDecimal.ZERO, Filter.ALL)
    }

    @Test fun `legacy zero entries and opening adjustment do not create open or settled loans`() {
        val legacy = lent.copy(recordedAsLoan = false, sum = BigDecimal("0.00"), date = "undated")
        val adjustment = BigDecimal("30.5001")
        val person = HumanDomain(1, "Анна", adjustment, "RUB", adjustment)
        val backup = AppDataLists(listOf(person), listOf(legacy), emptyList(), emptyList(), emptyList(), emptyList())
        val restored = BackupCodec().run { decode(encode(backup)).data }
        assertEquals(person, restored.humanList.single())
        val history = PersonDebtHistory.from(restored.debtList)
        assertEquals(legacy.id, history.earlyEntries.single().id)
        assertTrue(history.openLoans.isEmpty())
        assertTrue(history.settledLoans.isEmpty())
        assertVisibleIn(history, adjustment, Filter.ALL, Filter.POSITIVE)
        assertVisibleIn(PersonDebtHistory.from(emptyList()), adjustment, Filter.ALL, Filter.POSITIVE)
    }
}
