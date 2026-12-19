package com.breckneck.debtbook.goal.details

import com.breckneck.debtbook.reminders.*
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.GoalMovementKind
import com.breckneck.debtbook.app.SavedOperationAnalytics
import com.breckneck.debtbook.core.navigation.GoalDetails
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.core.planning.PlanEvents
import com.breckneck.debtbook.core.planning.SavedPlan
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.debtbook.goal.main.GoalAdjustment
import com.breckneck.debtbook.goal.main.GoalDeletion
import com.breckneck.debtbook.goal.main.GoalSheetPhase
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalDeposit
import com.breckneck.deptbook.domain.usecase.Goal.DeleteGoal
import com.breckneck.deptbook.domain.model.DepositRemoval
import com.breckneck.deptbook.domain.usecase.GoalDeposit.DeleteGoalDeposit
import com.breckneck.deptbook.domain.usecase.GoalDeposit.GetGoalDepositsByGoalId
import com.breckneck.deptbook.domain.usecase.GoalDeposit.SetGoalDeposit
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.orbitmvi.orbit.ContainerHost
import org.orbitmvi.orbit.syntax.Syntax
import org.orbitmvi.orbit.viewmodel.container
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import java.util.Date
import javax.inject.Inject

data class GoalDetailsState(
    val goal: Goal? = null,
    val history: List<GoalMovement> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val adjustment: GoalAdjustment? = null,
    val withdraw: Boolean = false,
    val deletion: GoalDeletion? = null,
    val changingArchive: Boolean = false,
    val archiveFailed: Boolean = false,
    val depositDeletion: DepositDeletion? = null,
)

data class DepositDeletion(
    val movement: GoalMovement,
    val preview: DepositRemoval,
    val phase: GoalSheetPhase = GoalSheetPhase.READY,
    val failed: Boolean = false,
)

enum class GoalMovementType(@param:StringRes val label: Int, @param:StringRes val deleteLabel: Int) {
    INITIAL_SAVINGS(R.string.already_saved_sum, R.string.goal_delete_initial),
    DEPOSIT(R.string.goal_deposit, R.string.goal_delete_deposit),
    SPLIT(R.string.goal_split_movement, R.string.goal_delete_deposit),
    WITHDRAWAL(R.string.goal_withdrawal, R.string.goal_delete_withdrawal),
    OPENING_ADJUSTMENT(R.string.goal_opening_adjustment, R.string.goal_delete_adjustment),
}

data class GoalMovement(val id: Int?, val amount: String, val date: String?, val type: GoalMovementType)

sealed interface GoalDetailsEffect {
    data class BalanceChanged(val goal: Goal) : GoalDetailsEffect
    data object WithdrawalRejected : GoalDetailsEffect
    data object ArchiveChanged : GoalDetailsEffect
    data object Deleted : GoalDetailsEffect
    data object Missing : GoalDetailsEffect
}

@HiltViewModel
class GoalDetailsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val getGoals: GetAllGoals,
    private val deleteGoalDeposit: DeleteGoalDeposit,
    private val setGoalDeposit: SetGoalDeposit,
    private val getGoalDepositsByGoalId: GetGoalDepositsByGoalId,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val deleteGoal: DeleteGoal,
    private val plans: GoalPlanRepository,
    private val savedOperationAnalytics: SavedOperationAnalytics,
) : ViewModel(), ContainerHost<GoalDetailsState, GoalDetailsEffect> {

    private val goalId = savedState.toRoute<GoalDetails>().goalId
    private lateinit var currentGoal: Goal
    private var deposits = emptyList<GoalDeposit>()
    private var historyLoad = 0

    override val container = container<GoalDetailsState, GoalDetailsEffect>(
        initialState = GoalDetailsState(),
        onCreate = { retryHistory() },
    )

    fun retryHistory() = intent { loadHistory() }

    fun changeArchive() = intent {
        val goal = state.goal ?: return@intent
        if (goal.savedSum.signum() != 0 || state.changingArchive || state.adjustment != null) return@intent
        reduce { state.copy(changingArchive = true, archiveFailed = false) }
        try {
            withContext(Dispatchers.IO) { plans.setArchived(goal.id, goal.archivedDay == null) }
            PlanEvents.saved(if (goal.archivedDay == null) SavedPlan.ARCHIVE else SavedPlan.RESTORE)
            postSideEffect(GoalDetailsEffect.ArchiveChanged)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(changingArchive = false, archiveFailed = true) }
            loadHistory()
        }
    }

    fun openAdjustment(withdraw: Boolean) = intent {
        if (currentGoal.archivedDay != null || state.changingArchive) return@intent
        val canAdjust = if (withdraw) currentGoal.savedSum.signum() > 0 else currentGoal.savedSum < currentGoal.sum
        if (canAdjust) {
            reduce { state.copy(adjustment = GoalAdjustment(currentGoal.id), withdraw = withdraw) }
        }
    }

    fun dismissAdjustment() = intent {
        val phase = state.adjustment?.phase ?: return@intent
        if (phase == GoalSheetPhase.SAVING) return@intent
        reduce { state.copy(goal = currentGoal, adjustment = null) }
        if (phase == GoalSheetPhase.SAVED) loadHistory()
    }

    fun changeAmount(text: String) = intent {
        val adjustment = state.adjustment?.takeIf { it.phase == GoalSheetPhase.READY } ?: return@intent
        if (DecimalInput.isEditable(text, currentGoal.currency)) {
            reduce { state.copy(adjustment = adjustment.copy(sumText = text, error = null)) }
        }
    }

    fun confirmAdjustment() = intent {
        val adjustment = state.adjustment?.takeIf { it.phase == GoalSheetPhase.READY } ?: return@intent
        val goal = currentGoal
        val amount = DecimalInput.parse(adjustment.sumText, goal.currency)
        val error = when {
            amount == null || amount.signum() <= 0 -> GoalAdjustment.Error.INVALID_AMOUNT
            state.withdraw && amount > goal.savedSum -> GoalAdjustment.Error.EXCEEDS_BALANCE
            else -> null
        }
        if (error != null) {
            if (error == GoalAdjustment.Error.EXCEEDS_BALANCE) postSideEffect(GoalDetailsEffect.WithdrawalRejected)
            reduce { state.copy(adjustment = adjustment.copy(error = error)) }
            return@intent
        }

        val withdrawing = state.withdraw
        val amountChange = checkNotNull(amount).let { if (withdrawing) -it else it }
        val kind = if (withdrawing) GoalMovementKind.WITHDRAWAL else GoalMovementKind.DEPOSIT
        reduce { state.copy(adjustment = adjustment.copy(phase = GoalSheetPhase.SAVING, error = null)) }
        try {
            withContext(Dispatchers.IO) {
                setGoalDeposit.execute(GoalDeposit(sum = amountChange, date = Date(), goalId = goal.id))
                if (kind == GoalMovementKind.DEPOSIT) reminderAnalytics.saved(ReminderSection.GOALS, goal.id)
                savedOperationAnalytics.goalMovementSaved(kind)
                interstitialActions.recordAction()
                ratingPrompt.recordSave()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(adjustment = adjustment.copy(error = GoalAdjustment.Error.SAVE_FAILED)) }
            return@intent
        }
        val updated = goal.copy(savedSum = goal.savedSum + amountChange)
        currentGoal = updated
        reduce { state.copy(adjustment = adjustment.copy(phase = GoalSheetPhase.SAVED, error = null)) }
        postSideEffect(GoalDetailsEffect.BalanceChanged(updated))
    }

    fun openDepositDeletion(movement: GoalMovement) = intent {
        if (currentGoal.archivedDay != null || state.changingArchive) return@intent
        if (state.isLoading || state.loadFailed || state.depositDeletion != null || movement !in state.history) return@intent
        val preview = DepositRemoval.preview(
            goalId, movement.id, currentGoal.currency, currentGoal.openingAdjustment, deposits,
        ) ?: return@intent
        reduce { state.copy(depositDeletion = DepositDeletion(movement, preview)) }
    }

    fun confirmDepositDeletion() = intent {
        val deletion = state.depositDeletion?.takeIf { it.phase == GoalSheetPhase.READY } ?: return@intent
        reduce { state.copy(depositDeletion = deletion.copy(phase = GoalSheetPhase.SAVING, failed = false)) }
        try {
            withContext(Dispatchers.IO) { deleteGoalDeposit.execute(deletion.preview) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(depositDeletion = deletion.copy(failed = true)) }
            return@intent
        }
        reduce { state.copy(depositDeletion = deletion.copy(phase = GoalSheetPhase.SAVED, failed = false)) }
    }

    fun dismissDepositDeletion() = intent {
        val deletion = state.depositDeletion ?: return@intent
        if (deletion.phase == GoalSheetPhase.SAVING) return@intent
        if (deletion.phase == GoalSheetPhase.SAVED) {
            val removal = deletion.preview
            currentGoal = currentGoal.copy(savedSum = removal.balanceAfter, openingAdjustment = removal.openingAfter)
            deposits = deposits.filterNot { it.id == removal.deposit?.id }
            reduce { state.copy(goal = currentGoal, history = formatHistory(currentGoal, deposits), depositDeletion = null) }
        } else {
            reduce { state.copy(depositDeletion = null) }
        }
        if (deletion.failed) loadHistory()
    }

    fun openDelete() = intent { reduce { state.copy(deletion = GoalDeletion(currentGoal.id)) } }

    fun dismissDelete() = intent {
        val phase = state.deletion?.phase ?: return@intent
        if (phase == GoalSheetPhase.SAVING) return@intent
        reduce { state.copy(deletion = null) }
        if (phase == GoalSheetPhase.SAVED) postSideEffect(GoalDetailsEffect.Deleted)
    }

    fun confirmDelete() = intent {
        val deletion = state.deletion?.takeIf { it.phase == GoalSheetPhase.READY } ?: return@intent
        reduce { state.copy(deletion = deletion.copy(phase = GoalSheetPhase.SAVING, failed = false)) }
        try {
            withContext(Dispatchers.IO) { deleteGoal.execute(currentGoal) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(deletion = deletion.copy(failed = true)) }
            return@intent
        }
        reduce { state.copy(deletion = deletion.copy(phase = GoalSheetPhase.SAVED, failed = false)) }
    }

    private suspend fun Syntax<GoalDetailsState, GoalDetailsEffect>.loadHistory() {
        val request = ++historyLoad
        reduce { state.copy(isLoading = true, loadFailed = false) }
        try {
            val records = withContext(Dispatchers.IO) {
                val goal = getGoals.execute().firstOrNull { it.id == goalId }
                goal?.let {
                    val deposits = getGoalDepositsByGoalId.execute(goalId)
                    Triple(it, deposits, formatHistory(it, deposits))
                }
            }
            if (request != historyLoad) return
            if (records == null) {
                postSideEffect(GoalDetailsEffect.Missing)
                return
            }
            val (goal, rows, history) = records
            currentGoal = goal
            deposits = rows
            reduce { state.copy(goal = goal, history = history, isLoading = false) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (request == historyLoad) reduce { state.copy(isLoading = false, loadFailed = true) }
        }
    }

    private fun formatHistory(goal: Goal, rows: List<GoalDeposit>): List<GoalMovement> = buildList {
        rows.sortedWith(compareByDescending<GoalDeposit> { it.date }.thenByDescending { it.id }).forEach { row ->
            val type = when {
                row.isInitial -> GoalMovementType.INITIAL_SAVINGS
                row.splitId != null -> GoalMovementType.SPLIT
                row.sum.signum() > 0 -> GoalMovementType.DEPOSIT
                else -> GoalMovementType.WITHDRAWAL
            }
            add(GoalMovement(
                row.id, row.sum.formatGoalMoney(goal.currency, showPlus = true, exact = true),
                LedgerDate.fromDate(row.date), type,
            ))
        }
        if (goal.openingAdjustment.signum() != 0) {
            // Older goals stored this separately from movements, without an adjustment date.
            add(GoalMovement(
                id = null,
                amount = goal.openingAdjustment.formatGoalMoney(goal.currency, showPlus = true, exact = true),
                date = null,
                type = GoalMovementType.OPENING_ADJUSTMENT,
            ))
        }
    }
}
