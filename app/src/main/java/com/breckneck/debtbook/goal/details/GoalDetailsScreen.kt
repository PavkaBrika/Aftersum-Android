package com.breckneck.debtbook.goal.details

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.dayHeading
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.navigation.RouteLoadingScreen
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleGroupedRow
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.components.BubbleValueRow
import com.breckneck.debtbook.core.ui.components.ConfirmationBottomSheet
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.components.ShimmerListPlaceholder
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.goal.main.GoalSheetPhase
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.debtbook.goal.main.mapper.toUi
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.debtbook.goal.main.screen.GoalAdjustmentSheet
import com.breckneck.debtbook.goal.main.screen.GoalBalanceCard
import com.breckneck.debtbook.goal.ui.DeleteGoalSheet
import com.breckneck.debtbook.goal.ui.GoalActionsMenu
import com.breckneck.deptbook.domain.util.LedgerDate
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
    val today = LedgerDate.today()
    val contribution = remember(record, today) { MonthlyGoalContribution.forGoal(record, today) }
    var showContribution by rememberSaveable(goal.goalId) { mutableStateOf(false) }
    GoalDetailsContent(
        goal = goal,
        today = today,
        state = state,
        hostInsets = hostInsets,
        onBack = onBack,
        onAdd = { vm.openAdjustment(withdraw = false) },
        onSubtract = { vm.openAdjustment(withdraw = true) },
        onEdit = onEdit,
        onDelete = { vm.openDelete() },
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
    today: String = LedgerDate.today(),
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onSubtract: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDeleteDeposit: (GoalMovement) -> Unit,
    onRetry: () -> Unit,
    hostInsets: PaddingValues = PaddingValues(0.dp),
    onCalculateContribution: (() -> Unit)? = null,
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
                GoalActionsMenu(onDelete = onDelete, onEdit = onEdit, diameter = diameter)
            }
        },
    ) { padding ->
        // A legacy balance correction is always last and is not a deposit.
        val movements = state.history.size - if (state.history.lastOrNull()?.type == GoalMovementType.OPENING_ADJUSTMENT) 1 else 0
        val after = InlinePlacement.goalHistory(movements)
        val banner = rememberInlineBanner(
            AdScreen.Goal, padding,
            eligible = !state.isLoading && !state.loadFailed && after != null,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding,
        ) {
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
            adSections(state.history.size, after, banner) { start, count ->
                state.history.forEachHistoryGroup(start, count) { offset, size, day ->
                    if (day != null) {
                        item(key = "day-$start-$day", contentType = "day") {
                            Text(
                                dayHeading(day, today),
                                Modifier.animateItem().padding(top = if (offset == start) 0.dp else 14.dp, bottom = 5.dp)
                                    .semantics { heading() },
                                color = colors.muted,
                                style = MaterialTheme.typography.labelLarge.bubbleHeading(),
                            )
                        }
                    }
                    items(size, key = { state.history[offset + it].id ?: "openingAdjustment" }) { index ->
                        val gap = if (day == null && offset != start && index == 0) 8.dp else 0.dp
                        BubbleGroupedRow(index, size, Modifier.animateItem().padding(top = gap)) {
                            GoalHistoryRow(state.history[offset + index], day != null, onDeleteDeposit)
                        }
                    }
                }
            }
        }
    }
}

// Keep consecutive singletons in one compact card. A banner starts a fresh section,
// even if its first movement continues the previous day.
internal inline fun List<GoalMovement>.forEachHistoryGroup(
    start: Int,
    count: Int,
    emit: (offset: Int, size: Int, day: String?) -> Unit,
) {
    val end = start + count
    var singles = start
    var index = start
    while (index < end) {
        val day = this[index].date
        var next = index + 1
        while (next < end && day != null && this[next].date == day) next++
        val acrossBanner = (index == start && getOrNull(start - 1)?.date == day) ||
            (next == end && getOrNull(end)?.date == day)
        if (day != null && (next - index > 1 || acrossBanner)) {
            if (singles < index) emit(singles, index - singles, null)
            emit(index, next - index, day)
            singles = next
        }
        index = next
    }
    if (singles < end) emit(singles, end - singles, null)
}

@Composable
private fun GoalHistoryRow(
    row: GoalMovement,
    grouped: Boolean,
    onDeleteDeposit: (GoalMovement) -> Unit,
) {
    val colors = bubbleColors()
    val date = row.date?.let { regionalDate(it) }
    val amount = row.amount
    val amountStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .semantics { if (grouped && date != null) stateDescription = date }
            .clickable(role = Role.Button, onClickLabel = stringResource(row.type.deleteLabel)) {
                onDeleteDeposit(row)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        val stackAmount = LocalDensity.current.fontScale >= 1.3f ||
            rememberTextMeasurer().measure(amount, amountStyle).size.width > constraints.maxWidth * 0.4f
        Column {
            BubbleListRow(
                leading = {
                    val (icon, background, tint) = when (row.type) {
                        GoalMovementType.OPENING_ADJUSTMENT -> Triple(Icons.Outlined.Tune, colors.background, colors.muted)
                        GoalMovementType.WITHDRAWAL -> Triple(Icons.AutoMirrored.Outlined.CallMade, colors.outgoingContainer, colors.outgoingOnPaper)
                        else -> Triple(Icons.AutoMirrored.Outlined.CallReceived, colors.mint, colors.onMint)
                    }
                    Icon(icon, null, Modifier.size(36.dp).background(background, CircleShape).padding(10.dp), tint = tint)
                },
                trailing = {
                    if (!stackAmount) GoalMovementAmount(row, amount)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
                },
            ) {
                Text(
                    stringResource(row.type.label),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (!grouped && date != null) {
                    Text(date, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }
            if (stackAmount) GoalMovementAmount(row, amount, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GoalMovementAmount(row: GoalMovement, amount: String, modifier: Modifier = Modifier) {
    val colors = bubbleColors()
    Text(
        amount,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.End,
        maxLines = 1,
        autoSize = MaxFirstTextAutoSize(8.sp, MaterialTheme.typography.bodyLarge.fontSize),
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
        totalValue = 90000.toBigDecimal(),
        currency = "RUB",
        isReached = false,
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
            state = GoalDetailsState(history = listOf(GoalMovement(1, 8500.toBigDecimal(), "RUB", "2026-11-17", GoalMovementType.DEPOSIT))),
            onBack = {}, onAdd = {}, onSubtract = {}, onEdit = {}, onDelete = {}, onDeleteDeposit = {}, onRetry = {},
            onCalculateContribution = {},
        )
    }
}
