package com.breckneck.debtbook.debt.checks

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.LoanChecks
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.planning.SavedPlan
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

internal data class FollowUps(
    val today: String,
    val loans: List<LoanFollowUp>,
    val recordedRequest: String? = null,
)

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
    private val paymentRequest = saved.getStateFlow<String?>("paymentRequest", null)
    private val route = saved.toRoute<LoanChecks>()
    val fromOverview = route.fromOverview
    val currency = saved.getStateFlow("currencyCode", route.currency)
    fun selectCurrency(code: String) { saved["currencyCode"] = code }

    override fun read(subscribed: Boolean): FollowUps {
        val today = LedgerDate.today()
        if (!subscribed) return FollowUps(today, emptyList())
        val (persons, rows, checks) = transaction.run { Triple(people.execute(), debts.execute(), plans.checks()) }
        val recorded = paymentRequest.value?.takeIf { request -> rows.any { it.operationId == request } }
        return FollowUps(today, DebtBook(persons, rows).followUps(checks, today), recorded)
    }

    fun schedule(id: Int, day: String?) =
        change(if (day == null) SavedPlan.TODAY else SavedPlan.CHECK) { plans.scheduleCheck(id, day) }

    fun record(loan: DatedLoan, amount: BigDecimal, request: String) {
        if (state.value.saving) return
        saved["paymentRequest"] = request
        change {
            check(access.isActive.value)
            payments.record(loan.loan.original, amount, LedgerDate.today(), request)
        }
    }
}
