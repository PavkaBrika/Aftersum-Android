package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.math.RoundingMode

data class DatedLoan(val person: HumanDomain, val loan: LoanHistory, val dueDay: String) {
    val id get() = loan.original.id
    val payable get() = loan.original.sum.signum() < 0
}

data class LoanFollowUp(val debt: DatedLoan, val checkDay: String?)

/** Individual loan balances stay separate even when two loans on one card offset each other. */
class DebtBook(
    val people: List<HumanDomain>,
    debts: List<DebtDomain>,
    private val journalTotals: Map<Int, BigDecimal> = emptyMap(),
) {
    private val byPerson = debts.groupBy { it.idHuman }
    val histories = people.associate { it.id to PersonDebtHistory.from(byPerson[it.id].orEmpty()) }
    val balances by lazy {
        people.associate { person ->
            val roundoff = histories.getValue(person.id).openingRoundoff(person.openingAdjustment, person.currency)
            person.id to (person.sumDebt - roundoff + (journalTotals[person.id] ?: BigDecimal.ZERO))
        }
    }

    val dated by lazy {
        people.flatMap { person ->
            histories.getValue(person.id).openLoans.mapNotNull { loan ->
                loan.original.dueDay?.let { DatedLoan(person, loan, it) }
            }
        }.sortedWith(compareBy({ it.dueDay }, { !it.payable }, { it.id }))
    }

    fun followUps(checks: List<LoanCheck>, today: String): List<LoanFollowUp> {
        val days = checks.associate { it.debtId to it.day }
        return dated.filter { !it.payable && it.dueDay <= today }
            .map { LoanFollowUp(it, days[it.id]) }
            .sortedBy { it.checkDay?.takeIf { day -> day > today } ?: today }
    }
}

fun List<DatedLoan>.dueBeforeIncome(currency: String, payday: String) =
    filter { it.person.currency == currency && it.payable && it.dueDay < payday }

/** A temporary calculation. Neither the available balance nor the proposed price is a journal entry. */
class UntilIncome(
    loans: List<DatedLoan>,
    currency: String,
    today: String,
    payday: String,
    balance: BigDecimal,
    reserve: BigDecimal,
    price: BigDecimal,
) {
    init {
        require(payday > today)
        require(balance.signum() >= 0 && reserve.signum() >= 0 && price.signum() >= 0)
    }

    val deductions = loans.dueBeforeIncome(currency, payday)
    val available = balance - reserve - deductions.sumOf { it.loan.remaining }
    val afterPurchase = available - price
    // UTC picker dates have no DST offset, so this includes today and excludes payday.
    val days = (LedgerDate.pickerMillis(payday) - LedgerDate.pickerMillis(today)) / 86_400_000L
    val daily = afterPurchase.takeIf { it.signum() >= 0 }
        ?.divide(days.toBigDecimal(), MoneyPolicy.scale(currency), RoundingMode.DOWN)
}
