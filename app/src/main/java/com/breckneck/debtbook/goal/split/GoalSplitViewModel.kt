package com.breckneck.debtbook.goal.split

import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.planning.SavedPlan
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalSplit
import com.breckneck.deptbook.domain.model.GoalSplitRule
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

internal class SplitOptions(
    goals: List<Goal>,
    val rule: GoalSplitRule?,
    val receipt: List<Pair<Goal, BigDecimal>> = emptyList(),
    val unallocated: BigDecimal? = null,
) {
    private val eligible = goals.filter { it.isUnfinished }
    private val counts = eligible.groupingBy { it.currency }.eachCount()
    val choices = eligible.filter { counts.getValue(it.currency) > 1 }
    val first = choices.firstOrNull { it.id == rule?.firstId } ?: choices.firstOrNull()
    val second = choices.firstOrNull { it.id == rule?.secondId && it.currency == first?.currency && first.id != it.id }
        ?: choices.firstOrNull { it.currency == first?.currency && first.id != it.id }
    val savedPair = rule != null && rule.firstId == first?.id && rule.secondId == second?.id
}

@HiltViewModel
internal class GoalSplitViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val goals: GetAllGoals,
    private val repository: GoalPlanRepository,
) : LedgerViewModel<SplitOptions>(access) {
    // A new distribution requires a new destination. Retries use the original request ID.
    private val requestId = saved.get<String>("splitRequest") ?: UUID.randomUUID().toString().also {
        saved["splitRequest"] = it
    }
    private val unallocated = saved.getStateFlow<String?>("splitUnallocated", null)

    override fun read(subscribed: Boolean): SplitOptions {
        if (!subscribed) return SplitOptions(emptyList(), null)
        return transaction.run {
            val available = goals.execute()
            // After process recreation, show what actually posted, even if one goal has reached its target.
            val receipt = repository.splitDeposits(requestId).map { deposit ->
                available.single { it.id == deposit.goalId } to deposit.sum
            }
            SplitOptions(available, repository.splitRule(), receipt, unallocated.value?.toBigDecimal())
        }
    }

    fun confirm(preview: GoalSplit) {
        val current = state.value
        if (!current.subscribed || current.saving || current.data?.receipt?.isEmpty() != true) return
        saved["splitUnallocated"] = preview.unallocated.toPlainString()
        change(SavedPlan.SPLIT) { repository.confirmSplit(preview, requestId) }
    }
}
