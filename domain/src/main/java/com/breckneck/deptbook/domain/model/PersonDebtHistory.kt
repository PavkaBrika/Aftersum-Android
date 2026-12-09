package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import java.math.BigDecimal

data class LoanHistory(
    val original: DebtDomain,
    val repayments: List<DebtDomain>,
    val remaining: BigDecimal,
    val hasRepaymentHistory: Boolean,
) {
    val hasKnownPurpose: Boolean
        get() = original.recordedAsLoan || hasRepaymentHistory || original.dueDay != null
}

/** Derived from a single person's ledger. Currency and opening adjustment belong to the person. */
class PersonDebtHistory private constructor(
    private val unsettledEntries: List<LoanHistory>,
    val settledLoans: List<LoanHistory>,
    private val zeroAmountEntries: List<DebtDomain>
) {
    val openLoans = unsettledEntries.filter(LoanHistory::hasKnownPurpose)
    val earlyEntries = unsettledEntries.filterNot(LoanHistory::hasKnownPurpose).map { it.original } + zeroAmountEntries

    private val loansById by lazy {
        (openLoans.asSequence() + settledLoans.asSequence()).associateBy { it.original.id }
    }

    fun loan(id: Int): LoanHistory? = loansById[id]

    /** Only debt summaries omit a discrepancy reproducible from the migrated Double history. */
    fun openingRoundoff(adjustment: BigDecimal, currency: String): BigDecimal {
        val scale = MoneyPolicy.scale(currency)
        if (adjustment.signum() == 0 || adjustment.abs() >= BigDecimal.ONE.movePointLeft(scale)) {
            return BigDecimal.ZERO
        }
        val migrated = statementOriginals(includeSettled = true, includeEarlyEntries = true)
            .filter { it.legacyDate != null }
        val exact = migrated.sumOf { it.sum }
        if (exact.signum() == 0 || exact.stripTrailingZeros().scale() > scale) return BigDecimal.ZERO

        val oldTotal = migrated.sortedBy { it.id }.sumOf { it.sum.toDouble() }
        return if (oldTotal.isFinite() && (BigDecimal.valueOf(oldTotal) - exact).compareTo(adjustment) == 0) {
            adjustment
        } else {
            BigDecimal.ZERO
        }
    }

    /** Preserve R2.4 ordering for equal dates or amounts. */
    fun statementOriginals(includeSettled: Boolean, includeEarlyEntries: Boolean): List<DebtDomain> = buildList {
        val entries = if (includeEarlyEntries) unsettledEntries else openLoans
        entries.mapTo(this) { it.original }
        if (includeSettled) settledLoans.mapTo(this) { it.original }
        if (includeEarlyEntries) addAll(zeroAmountEntries)
    }

    fun includesEntry(row: DebtDomain, filter: Filter): Boolean {
        val direction = row.repaymentOfId?.let { loan(it)?.original?.sum } ?: row.sum
        return when (filter) {
            Filter.ALL -> true
            Filter.POSITIVE -> direction.signum() >= 0
            Filter.NEGATIVE -> direction.signum() <= 0
        }
    }

    fun matches(filter: Filter, balance: BigDecimal): Boolean = when (filter) {
        Filter.ALL -> true
        Filter.POSITIVE -> balance.signum() > 0 || openLoans.any { it.original.sum.signum() > 0 }
        Filter.NEGATIVE -> balance.signum() < 0 || openLoans.any { it.original.sum.signum() < 0 }
    }

    companion object {
        fun from(rows: List<DebtDomain>): PersonDebtHistory {
            val byOriginal = rows.groupBy { it.repaymentOfId }
            val (originals, zeroAmountEntries) = byOriginal[null].orEmpty().partition { it.sum.signum() != 0 }
            val histories = originals.map { original ->
                // Linked repayments use ISO days. IDs break ties for multiple payments on the same day.
                val linked = byOriginal[original.id].orEmpty()
                val repayments = linked.filterNot { it.cancelled }.sortedWith(compareBy({ it.date }, { it.id }))
                LoanHistory(original, repayments, RepaymentPolicy.remaining(original, repayments), linked.isNotEmpty())
            }
            val (settled, unsettled) = histories.partition { it.hasKnownPurpose && it.remaining.signum() == 0 }
            return PersonDebtHistory(unsettled, settled, zeroAmountEntries)
        }
    }
}
