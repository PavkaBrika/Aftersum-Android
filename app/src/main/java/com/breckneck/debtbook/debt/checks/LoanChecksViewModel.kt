package com.breckneck.debtbook.debt.checks

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.LoanChecks
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.debtbook.debt.details.RecordLoanPayment
import com.breckneck.deptbook.domain.model.DatedLoan
import com.breckneck.deptbook.domain.model.DebtBook
import com.breckneck.deptbook.domain.model.LoanFollowUp
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.LoanCheckRepository
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject

internal data class FollowUps(val today: String, val loans: List<LoanFollowUp>)

@HiltViewModel
internal class LoanChecksViewModel @Inject constructor(
    private val access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val people: GetAllHumansUseCase,
    private val debts: GetAllDebts,
    private val plans: LoanCheckRepository,
    private val payments: RecordLoanPayment,
) : LedgerViewModel<FollowUps>(access) {
    val currency = saved.getStateFlow("currencyCode", saved.toRoute<LoanChecks>().currency)
    fun selectCurrency(code: String) { saved["currencyCode"] = code }

    override fun read(subscribed: Boolean): FollowUps {
        val today = LedgerDate.today()
        if (!subscribed) return FollowUps(today, emptyList())
        val (persons, rows, checks) = transaction.run { Triple(people.execute(), debts.execute(), plans.checks()) }
        return FollowUps(today, DebtBook(persons, rows).followUps(checks, today))
    }

    fun schedule(id: Int, day: String?) = change { plans.scheduleCheck(id, day) }

    fun record(loan: DatedLoan, amount: BigDecimal, request: String) = change {
        check(access.isActive.value)
        payments.record(loan.loan.original, amount, LedgerDate.today(), request)
    }
}
