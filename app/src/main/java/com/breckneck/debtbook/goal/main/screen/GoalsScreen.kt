package com.breckneck.debtbook.goal.main.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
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
    onOpen: (Int) -> Unit,
) {
    val state by vm.collectAsState()
    val onAction = vm::onAction
    val colors = bubbleColors()
    val listScroll = rememberLazyListState()
    val resizingGoals = remember { mutableStateSetOf<Int>() }
    val showEmptyState = !state.loadFailed && state.listState == ListState.EMPTY
    val sectionReady = state.loadFailed || state.listState != ListState.LOADING
    BubbleScaffold(
        hostInsets = hostInsets,
        // The editor and sheets own the keyboard. A stale IME inset after returning
        // on Android 6 must not turn list padding into a clipped viewport.
        modifier = Modifier.consumeWindowInsets(WindowInsets.ime),
        scrollBehindBarsWithIme = true,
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
        val after = InlinePlacement.goals(state.goalList.size)
        val banner = rememberInlineBanner(
            AdScreen.Goals, padding,
            eligible = sectionReady && !state.loadFailed && state.listState == ListState.RECEIVED && after != null,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listScroll,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { BubbleRootTitle(stringResource(R.string.goals)) }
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
                ListState.RECEIVED -> adSections(state.goalList.size, after, banner, gap = 0.dp) { start, count ->
                    items(count, key = { state.goalList[start + it].goalId }, contentType = { "goal" }) { index ->
                        val goal = state.goalList[start + index]
                        // The changing card height already moves the rows below it on every frame.
                        val motion = if (resizingGoals.isEmpty()) Modifier.animateItem()
                            else Modifier.animateItem(placementSpec = null)
                        GoalItem(
                            goal,
                            modifier = motion.testTag("goal-card-${goal.goalId}"),
                            onResizing = { resizing ->
                                if (resizing) resizingGoals.add(goal.goalId) else resizingGoals.remove(goal.goalId)
                            },
                            onOpen = { onOpen(goal.goalId) },
                            onAdd = { onAction(GoalsAction.ShowAddDepositPopup(goal.goalId)) },
                            onDelete = { onAction(GoalsAction.ConfirmDelete(goal.goalId)) },
                        )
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
