package com.breckneck.debtbook.goal.split

import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalSplit
import com.breckneck.deptbook.domain.model.GoalSplitRule
import com.breckneck.deptbook.domain.model.acceptsSplit
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject

internal class SplitOptions(goals: List<Goal>, val rule: GoalSplitRule?) {
    private val eligible = goals.filter { it.acceptsSplit }
    private val counts = eligible.groupingBy { it.currency }.eachCount()
    val choices = eligible.filter { counts.getValue(it.currency) > 1 }
    val first = choices.firstOrNull { it.id == rule?.firstId } ?: choices.firstOrNull()
    val second = choices.firstOrNull { it.id == rule?.secondId && it.currency == first?.currency && first.id != it.id }
        ?: choices.firstOrNull { it.currency == first?.currency && first.id != it.id }
    val savedPair = rule != null && rule.firstId == first?.id && rule.secondId == second?.id
}

internal data class SubmittedSplit(val first: Goal, val second: Goal, val preview: GoalSplit)

@HiltViewModel
internal class GoalSplitViewModel @Inject constructor(
    access: SubscriptionAccess,
    saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val goals: GetAllGoals,
    private val repository: GoalPlanRepository,
) : LedgerViewModel<SplitOptions>(access) {
    // A new distribution requires a new destination. Retries use the original request ID.
    private val requestId = saved.get<String>("splitRequest") ?: UUID.randomUUID().toString().also {
        saved["splitRequest"] = it
    }
    var submitted: SubmittedSplit? = null
        private set

    override fun read(subscribed: Boolean): SplitOptions {
        if (!subscribed) return SplitOptions(emptyList(), null)
        val (available, rule) = transaction.run { goals.execute() to repository.splitRule() }
        return SplitOptions(available, rule)
    }

    fun confirm(first: Goal, second: Goal, preview: GoalSplit) {
        val current = state.value
        if (!current.subscribed || current.saving || current.revision > 0) return
        submitted = SubmittedSplit(first, second, preview)
        change { repository.confirmSplit(preview, requestId) }
    }
}
