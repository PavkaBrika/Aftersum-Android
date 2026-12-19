package com.breckneck.debtbook.debt.details

import com.breckneck.debtbook.app.DebtUsageAnalytics
import com.breckneck.debtbook.app.SavedOperationAnalytics
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.usecase.Debt.RecordRepaymentUseCase
import com.breckneck.debtbook.reminders.reminderAnalytics
import com.breckneck.debtbook.reminders.ReminderSection
import com.breckneck.debtbook.core.planning.PlanEvents
import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import java.math.BigDecimal
import javax.inject.Inject

/** Shared by the person's card and the follow-up list. */
internal class RecordLoanPayment @Inject constructor(
    private val repayments: RecordRepaymentUseCase,
    private val operations: SavedOperationAnalytics,
    private val interstitials: InterstitialActionCounter,
    private val rating: AppRatingPrompt,
    private val usage: DebtUsageAnalytics,
) {
    fun allocate(allocation: RepaymentAllocation): AllocationResult {
        val result = repayments.allocate(allocation)
        if (result == AllocationResult.SAVED) {
            PlanEvents.allocationSaved(allocation.parts.size > 1)
            allocation.parts.keys.forEach { id ->
                reminderAnalytics.saved(ReminderSection.DEBTS, id)
                operations.debtRepaymentSaved()
            }
            countAction()
        }
        return result
    }

    private fun countAction() {
        interstitials.recordAction()
        rating.recordSave()
        usage.existingDebtActionSaved()
    }

    fun record(debt: DebtDomain, amount: BigDecimal, day: String, request: String): RecordRepaymentUseCase.Result {
        val result = repayments.execute(debt.id, debt.idHuman, amount, day, request)
        if (result != RecordRepaymentUseCase.Result.ALREADY_RECORDED) {
            reminderAnalytics.saved(ReminderSection.DEBTS, debt.id)
            operations.debtRepaymentSaved()
            countAction()
        }
        return result
    }
}
