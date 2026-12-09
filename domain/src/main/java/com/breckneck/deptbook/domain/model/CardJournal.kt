package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.DebtOrderAttribute
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.sortDebtHistory
import java.math.BigDecimal

enum class JournalKind { EARLY, LOAN, REPAYMENT, ENTRY }
enum class JournalSort { NEWEST, OLDEST, HIGHEST_AMOUNT, LOWEST_AMOUNT }

sealed interface JournalMovement {
    val id: Int
    val day: String
    val amount: BigDecimal
    val comment: String?
    val kind: JournalKind
    val effectiveAmount: BigDecimal get() = amount
    val key: String get() = if (kind == JournalKind.ENTRY) "entry-$id" else "debt-$id"

    data class Debt(
        val row: DebtDomain,
        override val kind: JournalKind,
        val loan: LoanHistory?,
    ) : JournalMovement {
        override val id get() = row.id
        override val day get() = row.date
        override val amount get() = row.sum
        override val effectiveAmount get() = row.effectiveSum
        override val comment get() = row.info
    }

    data class Entry(val row: JournalEntry) : JournalMovement {
        override val id get() = row.id
        override val day get() = row.day
        override val amount get() = row.amount
        override val comment get() = row.comment
        override val kind get() = JournalKind.ENTRY
    }
}

class CardStatement(
    val movements: List<JournalMovement>,
    val openingAdjustment: BigDecimal,
) {
    val balance: BigDecimal = openingAdjustment + movements.sumOf { it.effectiveAmount }
}

class CardJournal(
    person: HumanDomain,
    debts: List<DebtDomain>,
    val entries: List<JournalEntry>,
    private val history: PersonDebtHistory = PersonDebtHistory.from(debts),
) {
    val debtBalance: BigDecimal = person.sumDebt
    val balance: BigDecimal = debtBalance + entries.sumOf { it.amount }
    private val openingRoundoff = history.openingRoundoff(person.openingAdjustment, person.currency)
    private val openingAdjustment = person.openingAdjustment - openingRoundoff
    val displayBalance: BigDecimal = balance - openingRoundoff

    val movements: List<JournalMovement> = buildList {
        for (row in debts) {
            if (row.cancelled) continue
            val loan = history.loan(row.repaymentOfId ?: row.id)
            val kind = when {
                row.repaymentOfId != null -> JournalKind.REPAYMENT
                loan != null -> JournalKind.LOAN
                else -> JournalKind.EARLY
            }
            add(JournalMovement.Debt(row, kind, loan))
        }
        entries.mapTo(this, JournalMovement::Entry)
    }.map { movement -> movement to LedgerDate.canonical(movement.day) }
        .sortedWith(compareByDescending<Pair<JournalMovement, String?>> { it.second }
            .thenByDescending { it.first.id }
            .thenBy { it.first.kind == JournalKind.ENTRY })
        .map { it.first }

    val journalEntries = movements.filter { it.kind == JournalKind.EARLY || it.kind == JournalKind.ENTRY }

    fun sortedMovements(sort: JournalSort): List<JournalMovement> = when (sort) {
        JournalSort.NEWEST -> movements
        JournalSort.OLDEST -> movements.sortedWith(compareBy(nullsLast(naturalOrder<String>())) { LedgerDate.canonical(it.day) })
        JournalSort.HIGHEST_AMOUNT -> movements.sortedByDescending { it.amount }
        JournalSort.LOWEST_AMOUNT -> movements.sortedBy { it.amount }
    }

    fun journalEntries(filter: Filter): List<JournalMovement> = journalEntries.filter { includes(it, filter) }

    fun sortedJournalEntries(filter: Filter, order: Pair<DebtOrderAttribute, Boolean>): List<JournalMovement> =
        sortDebtHistory(journalEntries(filter), order, JournalMovement::id, JournalMovement::day, JournalMovement::amount)

    fun statement(
        includeSettled: Boolean,
        includeJournal: Boolean,
        order: Pair<DebtOrderAttribute, Boolean>? = null,
    ): CardStatement {
        val selected = history.statementOriginals(includeSettled, includeJournal).mapTo(hashSetOf()) { it.id }
        val rows = movements.filter { movement ->
            when (movement) {
                is JournalMovement.Debt -> (movement.row.repaymentOfId ?: movement.id) in selected
                is JournalMovement.Entry -> includeJournal
            }
        }
        val sorted = if (order == null) rows else
            sortDebtHistory(rows, order, JournalMovement::id, JournalMovement::day, JournalMovement::amount)
        return CardStatement(sorted, openingAdjustment)
    }

    private fun includes(movement: JournalMovement, filter: Filter): Boolean = when (movement) {
        is JournalMovement.Debt -> history.includesEntry(movement.row, filter)
        is JournalMovement.Entry -> when (filter) {
            Filter.ALL -> true
            Filter.POSITIVE -> movement.amount.signum() > 0
            Filter.NEGATIVE -> movement.amount.signum() < 0
        }
    }
}
