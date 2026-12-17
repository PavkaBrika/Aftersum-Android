package com.breckneck.debtbook.goal.main.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.onboarding.FirstAddTip
import com.breckneck.debtbook.core.onboarding.FirstEntryHint
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.components.BubbleScreenTabs
import com.breckneck.debtbook.core.ui.components.BubbleAddFab
import com.breckneck.debtbook.core.ui.components.BubbleRootTitle
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.ShimmerListPlaceholder
import com.breckneck.debtbook.core.ui.components.bubbleRootTitleTopPadding
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.goal.main.GoalsAction
import com.breckneck.debtbook.goal.main.GoalsViewModel
import com.breckneck.debtbook.goal.ui.DeleteGoalSheet
import com.breckneck.deptbook.domain.util.ListState
import org.orbitmvi.orbit.compose.collectAsState

@Composable
internal fun GoalsScreen(
    vm: GoalsViewModel,
    hostInsets: PaddingValues,
    claimAddTip: () -> Boolean,
    onAdd: () -> Unit,
    onSplit: () -> Unit,
    onOpen: (Int) -> Unit,
) {
    val state by vm.collectAsState()
    val onAction = vm::onAction
    val colors = bubbleColors()
    val listScroll = rememberLazyListState()
    var showArchive by rememberSaveable { mutableStateOf(false) }
    val canSplit = remember(state.goalList) {
        val currencies = mutableSetOf<String>()
        state.goalList.any { !it.isReached && !currencies.add(it.currency) }
    }
    val showEmptyState = !state.loadFailed && state.listState == ListState.EMPTY
    val sectionReady = state.loadFailed || state.listState != ListState.LOADING
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = bubbleRootTitleTopPadding, bottom = 8.dp),
        floatingActionButton = {
            FirstAddTip(claimAddTip, sectionReady) { tipVisible ->
                BubbleAddFab(
                    stringResource(R.string.goal_create), onAdd, Modifier.testTag("addGoalButton"),
                    showLabel = true, pulse = showEmptyState || tipVisible,
                )
            }
        },
        tabs = { BubbleScreenTabs(MainTab.GOALS) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listScroll,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BubbleRootTitle(stringResource(R.string.goals), Modifier.padding(end = 8.dp))
                    if (canSplit) {
                        BubbleOutlinedButton(planClick(PlanAction.OPEN_SPLIT, onSplit),
                            Modifier.align(Alignment.CenterVertically).planExposure(PlanAction.OPEN_SPLIT)) {
                            Text(stringResource(R.string.split_title))
                        }
                    }
                }
            }
            if (state.loadFailed) {
                item {
                    Column {
                        Text(stringResource(R.string.something_went_wrong), color = colors.danger)
                        TextButton(onClick = { onAction(GoalsAction.Retry) }) { Text(stringResource(R.string.form_retry)) }
                    }
                }
            }
            when (state.listState) {
                ListState.LOADING -> if (!state.loadFailed) item { ShimmerListPlaceholder(rowCount = 2, rowHeight = 156.dp) }
                ListState.EMPTY -> if (showEmptyState) item(key = "empty-goals") {
                    FirstEntryHint(
                        FirstEntrySection.GOALS,
                        Modifier.fillParentMaxWidth().fillParentMaxHeight(0.72f),
                    )
                }
                ListState.RECEIVED -> items(state.goalList, key = { it.goalId }) { goal ->
                    GoalItem(
                        goal,
                        modifier = Modifier.animateItem().testTag("goal-card-${goal.goalId}"),
                        onOpen = { onOpen(goal.goalId) },
                        onAdd = { onAction(GoalsAction.ShowAddDepositPopup(goal.goalId)) },
                        onDelete = { onAction(GoalsAction.ConfirmDelete(goal.goalId)) },
                    )
                }
            }
            if (state.archived.isNotEmpty()) {
                item(key = "archive") {
                    val action = if (showArchive) PlanAction.HIDE_ARCHIVE else PlanAction.SHOW_ARCHIVE
                    BubbleOutlinedButton(planClick(action) { showArchive = !showArchive },
                        Modifier.fillMaxWidth().animateItem().planExposure(action)) {
                        Text(stringResource(R.string.goal_archive_count, state.archived.size))
                        Icon(if (showArchive) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    }
                }
                if (showArchive) {
                    items(state.archived, key = { "archived-${it.goalId}" }) { goal ->
                        BubbleGroup(Modifier.animateItem()) {
                            BubbleListRow(
                                Modifier.planExposure(PlanAction.OPEN_GOAL).clickable(role = Role.Button,
                                    onClick = planClick(PlanAction.OPEN_GOAL) { onOpen(goal.goalId) }).padding(16.dp),
                            ) {
                                Text(goal.name)
                                Text("${goal.totalAmount} · ${regionalDate(requireNotNull(goal.archivedDay))}", color = colors.muted)
                            }
                        }
                    }
                }
            }
        }
    }

    state.adjustment?.let { adjustment ->
        state.goalList.firstOrNull { it.goalId == adjustment.goalId }?.let { goal ->
            GoalAdjustmentSheet(
                goal = goal,
                adjustment = adjustment,
                onSumChange = { onAction(GoalsAction.UpdateDepositSum(it)) },
                onConfirm = { onAction(GoalsAction.AddGoalDeposit) },
                onDismiss = { onAction(GoalsAction.DismissAddDepositPopup) },
            )
        }
    }
    state.deletion?.let { deletion ->
        state.goalList.firstOrNull { it.goalId == deletion.goalId }?.let { goal ->
            DeleteGoalSheet(
                name = goal.name,
                deletion = deletion,
                onConfirm = { onAction(GoalsAction.DeleteGoal) },
                onDismiss = { onAction(GoalsAction.DismissDelete) },
            )
        }
    }
}
