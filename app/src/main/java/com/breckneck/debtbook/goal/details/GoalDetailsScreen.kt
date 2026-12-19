package com.breckneck.debtbook.goal.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.common.localDay
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.navigation.RouteLoadingScreen
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.components.BubbleValueRow
import com.breckneck.debtbook.core.ui.components.ConfirmationBottomSheet
import com.breckneck.debtbook.core.ui.components.ShimmerListPlaceholder
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.goal.main.GoalSheetPhase
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.debtbook.goal.main.mapper.toUi
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.debtbook.goal.main.screen.GoalAdjustmentSheet
import com.breckneck.debtbook.goal.main.screen.GoalBalanceCard
import com.breckneck.debtbook.goal.ui.DeleteGoalSheet
import com.breckneck.debtbook.goal.ui.GoalActionsMenu
import com.breckneck.deptbook.domain.util.MonthlyGoalContribution
import org.orbitmvi.orbit.compose.collectAsState

@Composable
internal fun GoalDetailsScreen(
    vm: GoalDetailsViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    reminder: (@Composable () -> Unit)? = null,
    onEdit: () -> Unit,
) {
    val state by vm.collectAsState()
    val record = state.goal
    if (record == null) {
        RouteLoadingScreen(hostInsets, R.string.goals, onBack, state.loadFailed) { vm.retryHistory() }
        return
    }
    val goal = remember(record) { record.toUi() }
    val today = localDay()
    val contribution = remember(record, today) {
        if (record.archivedDay == null) MonthlyGoalContribution.forGoal(record, today) else null
    }
    var showContribution by rememberSaveable(goal.goalId) { mutableStateOf(false) }
    GoalDetailsContent(
        goal = goal,
        state = state,
        hostInsets = hostInsets,
        onBack = onBack,
        onAdd = { vm.openAdjustment(withdraw = false) },
        onSubtract = { vm.openAdjustment(withdraw = true) },
        onEdit = onEdit,
        onDelete = { vm.openDelete() },
        onArchive = { vm.changeArchive() },
        onDeleteDeposit = { vm.openDepositDeletion(it) },
        onRetry = { vm.retryHistory() },
        reminder = reminder.takeUnless { goal.isReached },
        onCalculateContribution = contribution?.let { { showContribution = true } },
    )
    if (showContribution && contribution != null) {
        MonthlyGoalContributionSheet(contribution, onDismiss = { showContribution = false })
    }
    state.adjustment?.let {
        GoalAdjustmentSheet(
            goal = goal,
            adjustment = it,
            withdraw = state.withdraw,
            onSumChange = { value -> vm.changeAmount(value) },
            onConfirm = { vm.confirmAdjustment() },
            onDismiss = { vm.dismissAdjustment() },
        )
    }
    state.depositDeletion?.let { deletion ->
        DeleteDepositSheet(
            deletion,
            onConfirm = { vm.confirmDepositDeletion() },
            onDismiss = { vm.dismissDepositDeletion() },
        )
    }
    state.deletion?.let { deletion ->
        DeleteGoalSheet(
            name = goal.name,
            deletion = deletion,
            onConfirm = { vm.confirmDelete() },
            onDismiss = { vm.dismissDelete() },
        )
    }
}

@Composable
private fun DeleteDepositSheet(deletion: DepositDeletion, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val row = deletion.movement
    val preview = deletion.preview
    val balance = preview.balanceAfter.formatGoalMoney(preview.currency, exact = true)
    ConfirmationBottomSheet(
        title = stringResource(row.type.label),
        message = if (row.date != null) {
            stringResource(R.string.goal_delete_movement_message, row.amount, regionalDate(row.date), balance)
        } else {
            stringResource(R.string.goal_delete_adjustment_message, row.amount, balance)
        },
        confirmText = stringResource(row.type.deleteLabel),
        dismissText = stringResource(R.string.cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        enabled = deletion.phase == GoalSheetPhase.READY,
        hideRequested = deletion.phase == GoalSheetPhase.SAVED,
        errorMessage = if (deletion.failed) stringResource(R.string.something_went_wrong) else null,
    )
}

@Composable
private fun GoalDetailsContent(
    goal: GoalUi,
    state: GoalDetailsState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onSubtract: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDeleteDeposit: (GoalMovement) -> Unit,
    onRetry: () -> Unit,
    hostInsets: PaddingValues = PaddingValues(0.dp),
    onCalculateContribution: (() -> Unit)? = null,
    onArchive: () -> Unit = {},
    reminder: (@Composable () -> Unit)? = null,
) {
    val colors = bubbleColors()
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        topBar = {
            BubbleTopBar(
                title = goal.name,
                onBack = onBack,
                hostInsets = hostInsets,
            ) { diameter ->
                if (goal.archivedDay != null || state.changingArchive) {
                    androidx.compose.foundation.layout.Spacer(Modifier.size(diameter))
                } else {
                    GoalActionsMenu(
                        onDelete = onDelete, onEdit = onEdit, diameter = diameter,
                        onArchive = onArchive.takeIf { goal.savedValue.signum() == 0 },
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding,
        ) {
            if (state.archiveFailed) {
                item { Text(stringResource(R.string.history_change_failed), color = colors.danger) }
            }
            if (goal.archivedDay != null) {
                item {
                    BubbleGroup {
                        BubbleValueRow(stringResource(R.string.goal_target_amount), goal.totalAmount)
                        BubbleValueRow(stringResource(R.string.goal_created), regionalDate(goal.creationDate))
                        BubbleValueRow(stringResource(R.string.goal_archived_on), regionalDate(goal.archivedDay))
                    }
                    BubbleButton(planClick(PlanAction.RESTORE_GOAL, onArchive), Modifier.fillMaxWidth().padding(top = 12.dp)
                        .planExposure(PlanAction.RESTORE_GOAL, !state.changingArchive), enabled = !state.changingArchive) {
                        Text(stringResource(R.string.goal_restore))
                    }
                }
            } else {
                item { GoalBalanceCard(goal, onTopUp = onAdd) }
                if (reminder != null) item(key = "topUpReminder") {
                    BubbleGroup(Modifier.padding(top = 8.dp), content = reminder)
                }
                item {
                    BubbleOutlinedButton(
                        onClick = onSubtract,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        enabled = goal.hasSavings,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.CallMade, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.goal_withdraw), Modifier.padding(start = 6.dp))
                    }
                }
                item {
                    BubbleGroup(Modifier.padding(top = 12.dp)) {
                        BubbleValueRow(stringResource(R.string.goal_remaining), goal.remainingAmount)
                        if (onCalculateContribution != null) {
                            BubbleButton(
                                onClick = onCalculateContribution,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.mint, contentColor = colors.onMint),
                            ) {
                                Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
                                Text(stringResource(R.string.goal_calculate_contribution), Modifier.padding(start = 6.dp))
                            }
                        }
                        HorizontalDivider(color = colors.border)
                        BubbleValueRow(stringResource(R.string.goal_created), regionalDate(goal.creationDate))
                        if (goal.isReached && goal.deadline != null) {
                            HorizontalDivider(color = colors.border)
                            BubbleValueRow(stringResource(R.string.goal_deadline), regionalDate(goal.deadline))
                        }
                    }
                }
            }
            item {
                BubbleSectionTitle(stringResource(R.string.history), Modifier.padding(top = 16.dp, bottom = 8.dp))
            }
            if (state.loadFailed) {
                item {
                    Text(stringResource(R.string.something_went_wrong), color = colors.danger)
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.form_retry)) }
                }
            } else if (state.history.isEmpty()) {
                item {
                    if (state.isLoading) ShimmerListPlaceholder(rowCount = 2, rowHeight = 42.dp)
                    else Text(stringResource(R.string.goal_empty_history), color = colors.muted)
                }
            }
            itemsIndexed(state.history, key = { _, row -> row.id ?: "openingAdjustment" }) { index, row ->
                GoalHistoryRow(
                    row,
                    first = index == 0,
                    last = index == state.history.lastIndex,
                    onDeleteDeposit = onDeleteDeposit.takeIf { goal.archivedDay == null && !state.changingArchive },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun GoalHistoryRow(
    row: GoalMovement,
    first: Boolean,
    last: Boolean,
    onDeleteDeposit: ((GoalMovement) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    val top = if (first) 24.dp else 0.dp
    val bottom = if (last) 24.dp else 0.dp
    val largeText = LocalDensity.current.fontScale >= 1.3f
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.paper,
        contentColor = colors.ink,
        shape = RoundedCornerShape(top, top, bottom, bottom),
    ) {
        Column {
            BubbleListRow(
                modifier = Modifier
                    .then(if (onDeleteDeposit == null) Modifier else Modifier.clickable(
                        role = Role.Button, onClickLabel = stringResource(row.type.deleteLabel),
                    ) { onDeleteDeposit(row) })
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                leading = {
                    val (icon, background, tint) = when (row.type) {
                        GoalMovementType.OPENING_ADJUSTMENT -> Triple(Icons.Outlined.Tune, colors.background, colors.muted)
                        GoalMovementType.WITHDRAWAL -> Triple(Icons.AutoMirrored.Outlined.CallMade, colors.outgoingContainer, colors.outgoingOnPaper)
                        else -> Triple(Icons.AutoMirrored.Outlined.CallReceived, colors.mint, colors.onMint)
                    }
                    Icon(icon, null, Modifier.size(36.dp).background(background, CircleShape).padding(10.dp), tint = tint)
                },
                trailing = {
                    if (!largeText) {
                        Column(Modifier.weight(0.9f), horizontalAlignment = Alignment.End) { GoalMovementAmount(row) }
                    }
                    if (onDeleteDeposit != null) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
                },
            ) {
                Text(
                    stringResource(row.type.label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                row.date?.let { Text(regionalDate(it), style = MaterialTheme.typography.bodySmall, color = colors.muted) }
                if (largeText) GoalMovementAmount(row)
            }
            if (!last) HorizontalDivider(color = colors.border)
        }
    }
}

@Composable
private fun GoalMovementAmount(row: GoalMovement) {
    val colors = bubbleColors()
    Text(
        row.amount,
        color = if (row.type == GoalMovementType.WITHDRAWAL) colors.outgoingOnPaper else colors.ink,
        fontWeight = FontWeight.SemiBold,
    )
}

@PreviewLightDark
@Composable
private fun GoalDetailsPreview() {
    val goal = GoalUi(
        goalId = 1,
        name = "Trip",
        photoPath = null,
        savedAmount = "36,000 ₽",
        totalAmount = "90,000 ₽",
        currency = "RUB",
        isReached = false,
        remainingAmount = "54,000 ₽",
        deadline = "2027-03-01",
        creationDate = "2026-10-01",
        isOverdue = false,
        percent = 40,
        savedValue = 36000.toBigDecimal(),
        progress = .4f,
    )
    DebtBookTheme {
        GoalDetailsContent(
            goal = goal,
            state = GoalDetailsState(history = listOf(GoalMovement(1, "+8,500 ₽", "2026-11-17", GoalMovementType.DEPOSIT))),
            onBack = {}, onAdd = {}, onSubtract = {}, onEdit = {}, onDelete = {}, onDeleteDeposit = {}, onRetry = {},
            onCalculateContribution = {},
        )
    }
}
