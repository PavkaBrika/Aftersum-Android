package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.util.UUID

data class Receivable(
    val id: Int,
    val day: String,
    val note: String?,
    val principal: BigDecimal,
    val remaining: BigDecimal,
    val dueDay: String?,
)

/** Only explicitly identified loans made to this person can receive the transfer. */
@ConsistentCopyVisibility
data class Receivables private constructor(
    val humanId: Int,
    val name: String,
    val currency: String,
    val loans: List<Receivable>,
) {
    val byId = loans.associateBy(Receivable::id)
    val outstanding = loans.sumOf { it.remaining }

    companion object {
        fun from(owner: HumanDomain?, rows: List<DebtDomain>): Receivables? {
            if (owner?.cardMode != CardMode.DEBTS) return null
            require(rows.all { it.idHuman == owner.id })
            val loans = PersonDebtHistory.from(rows).openLoans.mapNotNull { loan ->
                val row = loan.original
                if (row.sum.signum() <= 0 || loan.remaining.signum() <= 0) return@mapNotNull null
                Receivable(row.id, row.date.ifBlank { row.legacyDate.orEmpty() }, row.info, row.sum.stripTrailingZeros(),
                    loan.remaining.stripTrailingZeros(), row.dueDay)
            }.sortedWith(compareByDescending<Receivable> { it.day }.thenByDescending { it.id })
            return Receivables(owner.id, owner.name, owner.currency, loans)
        }
    }
}

enum class AllocationResult { SAVED, ALREADY_RECORDED, CHANGED }

class RepaymentAllocation(
    val expected: Receivables,
    val amount: BigDecimal,
    parts: Map<Int, BigDecimal>,
    requestId: String,
) {
    val parts = parts.toSortedMap().toMap()

    init {
        require(UUID.fromString(requestId).toString() == requestId)
        require(expected.loans.size >= 2 && parts.isNotEmpty())
        require(amount.signum() > 0 && MoneyPolicy.parse(amount.toPlainString(), expected.currency) != null)
        require(parts.values.sumOf { it }.compareTo(amount) == 0)
        parts.forEach { (id, value) ->
            val remaining = requireNotNull(expected.byId[id]).remaining
            require(value.signum() > 0 && value <= remaining)
            // Allow an exact payoff of a legacy amount with extra decimal places.
            require(value.compareTo(remaining) == 0 || MoneyPolicy.parse(value.toPlainString(), expected.currency) != null)
        }
    }

    // Each payment keeps an ordinary independent operation key. A retry always checks
    // the same first key, even if a caller incorrectly reused the request with other loans.
    private val keys = this.parts.keys.mapIndexed { index, id ->
        id to if (index == 0) requestId else UUID.nameUUIDFromBytes("$requestId-$index".toByteArray()).toString()
    }.toMap()

    fun alreadyRecorded(history: List<DebtDomain>): Boolean {
        val previous = history.filter { it.operationId != null }.associateBy { it.operationId }
        if (keys.values.none(previous::containsKey)) return false
        return keys.all { (loanId, key) ->
            val row = previous[key]
            row != null && row.idHuman == expected.humanId && row.repaymentOfId == loanId &&
                row.sum.negate().compareTo(parts.getValue(loanId)) == 0
        }.also { require(it) { "Repayment request reused" } }
    }

    fun payments(): List<DebtDomain> {
        val day = LedgerDate.today()
        return parts.map { (id, value) ->
            DebtDomain(0, value.negate(), expected.humanId, null, day, repaymentOfId = id, operationId = keys.getValue(id))
        }
    }
}
