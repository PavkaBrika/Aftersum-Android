package com.breckneck.debtbook.debt.main

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.HumanOrderAttribute
import com.breckneck.deptbook.domain.util.sortHumans
import java.math.BigDecimal

internal data class DebtListBalance(
    val currency: String,
    val receivable: BigDecimal,
    val payable: BigDecimal,
) {
    val total: BigDecimal get() = receivable + payable
}

// Keep just the list data after a refresh, not every loan and repayment in the book.
internal class DebtOverview(
    val people: List<HumanDomain>,
    rows: List<DebtDomain>,
    journalTotals: Map<Int, BigDecimal>,
    val order: Pair<HumanOrderAttribute, Boolean> = HumanOrderAttribute.Date to false,
    onHistory: (HumanDomain, PersonDebtHistory) -> Unit = { _, _ -> },
) {
    val currencies = people.map { it.currency }.distinct()
    val recordedCurrencies = mutableSetOf<String>()
    val amounts = mutableMapOf<Int, BigDecimal>()
    val deadlines = mutableMapOf<Int, String?>()
    val settled = mutableSetOf<Int>()
    private val loanCounts = Filter.entries.associateWith { sortedMapOf<String, Int>() }
    private val positive = mutableSetOf<Int>()
    private val negative = mutableSetOf<Int>()
    var hasEarlyEntries = false
        private set

    init {
        val rowsByPerson = rows.groupBy { it.idHuman }
        for (person in people) {
            val id = person.id
            val debts = rowsByPerson[id].orEmpty()
            if (debts.isNotEmpty()) recordedCurrencies += person.currency
            val history = PersonDebtHistory.from(debts)
            onHistory(person, history)
            if (history.earlyEntries.isNotEmpty()) hasEarlyEntries = true
            if (history.openLoans.isEmpty() && history.settledLoans.isNotEmpty()) settled += id
            deadlines[id] = history.openLoans.mapNotNull { it.original.dueDay }.minOrNull()
            val journal = journalTotals[id] ?: BigDecimal.ZERO
            val roundoff = history.openingRoundoff(person.openingAdjustment, person.currency)
            val balance = person.sumDebt - roundoff + journal
            amounts[id] = balance
            // Journal movements can offset the balance without closing individual loans.
            if (journal.signum() == 0) {
                if (history.matches(Filter.POSITIVE, balance)) positive += id
                if (history.matches(Filter.NEGATIVE, balance)) negative += id
            } else {
                if (balance.signum() > 0) positive += id
                if (balance.signum() < 0) negative += id
            }
            // A journal can change which direction shows this person. Never suggest an empty list.
            for ((filter, counts) in loanCounts) {
                if (!matches(id, filter)) continue
                val count = history.openLoans.count { history.includesEntry(it.original, filter) }
                if (count > 0) counts[person.currency] = (counts[person.currency] ?: 0) + count
            }
        }
    }

    fun openLoanCounts(filter: Filter): Map<String, Int> = loanCounts.getValue(filter)

    val ordered by lazy { sortHumans(people, order) { amounts.getValue(it.id) } }
    val balances = people.groupBy { it.currency }.mapValues { (currency, group) ->
        var receivable = BigDecimal.ZERO
        var payable = BigDecimal.ZERO
        for (person in group) {
            val amount = amounts.getValue(person.id)
            if (amount.signum() > 0) receivable += amount
            if (amount.signum() < 0) payable += amount
        }
        DebtListBalance(currency, receivable, payable)
    }

    fun matches(id: Int, filter: Filter) = when (filter) {
        Filter.ALL -> true
        Filter.POSITIVE -> id in positive
        Filter.NEGATIVE -> id in negative
    }
}
