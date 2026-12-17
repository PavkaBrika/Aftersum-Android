package com.breckneck.debtbook.goal.split

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalSplitRule
import java.math.BigDecimal

@Composable
internal fun GoalSplitScreen(
    vm: GoalSplitViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    openHistory: (Int) -> Unit,
) {
    val state by vm.state.collectAsState()
    val options = state.data
    val title = stringResource(R.string.split_title)
    if (options == null || !state.subscribed || options.receipt.isNotEmpty() || options.choices.isEmpty()) {
        LedgerScreen(title, insets, onBack, state, vm::refresh) { result ->
            item {
                when {
                    !state.subscribed -> SubscriptionNote(R.string.split_locked)
                    result.receipt.isNotEmpty() -> {
                        BubbleSectionTitle(stringResource(R.string.split_done), Modifier.padding(bottom = 12.dp))
                        SplitAmounts(result.receipt, result.unallocated, openHistory)
                        BubbleButton(planClick(PlanAction.BACK, onBack), Modifier.fillMaxWidth().padding(top = 16.dp)) {
                            Text(stringResource(R.string.goals))
                        }
                    }
                    else -> PlanHint(stringResource(R.string.split_no_pair))
                }
            }
        }
        return
    }

    val focus = LocalFocusManager.current
    var firstId by rememberSaveable { mutableIntStateOf(requireNotNull(options.first).id) }
    var secondId by rememberSaveable { mutableIntStateOf(requireNotNull(options.second).id) }
    val first = options.choices.find { it.id == firstId } ?: requireNotNull(options.first)
    val candidates = options.choices.filter { it.id != first.id && it.currency == first.currency }
    val second = candidates.find { it.id == secondId } ?: candidates.first()
    val percent = rememberTextFieldState(if (options.savedPair) options.rule!!.firstPercent.toString() else "50")
    val share = percent.text.toString().toIntOrNull()?.takeIf { it in 1..99 }
    val amount = key(first.currency) { rememberTextFieldState() }
    val total = amount.amount(first.currency)?.takeIf { it.signum() > 0 }
    val preview = if (total != null && share != null) {
        GoalSplitRule(first.id, second.id, share).preview(first, second, total)
    } else null
    val tooSmall = preview != null && (preview.firstAmount.signum() == 0 || preview.secondAmount.signum() == 0)
    var picking by rememberSaveable { mutableIntStateOf(0) }
    LedgerScreen(title, insets, onBack, state, vm::refresh) {
        item {
            if (options.rule != null && !options.savedPair) {
                PlanHint(stringResource(R.string.split_changed), Modifier.padding(bottom = 12.dp))
            }
            BubbleGroup {
                GoalChoice(PlanAction.CHOOSE_FIRST, stringResource(R.string.split_first), first, share, !state.saving) {
                    focus.clearFocus()
                    picking = 1
                }
                GoalChoice(PlanAction.CHOOSE_SECOND, stringResource(R.string.split_second), second, share?.let { 100 - it }, !state.saving) {
                    focus.clearFocus()
                    picking = 2
                }
                BubbleTextFieldRow(
                    Icons.Outlined.Percent, stringResource(R.string.split_percent), percent, "50",
                    enabled = !state.saving,
                    errorMessage = if (share == null) stringResource(R.string.split_percent_error) else null,
                    accepts = { it.length <= 2 && it.all { char -> char in '0'..'9' } },
                    onChange = {},
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                )
            }
            BubbleAmountField(
                amount, first.currency, {}, Modifier.padding(top = 12.dp),
                label = stringResource(R.string.split_payment), allowSign = false, acceptEdits = !state.saving,
            )
        }
        if (preview != null) item {
            BubbleSectionTitle(stringResource(R.string.split_preview), Modifier.padding(vertical = 12.dp))
            SplitAmounts(listOf(first to preview.firstAmount, second to preview.secondAmount), preview.unallocated)
            if (tooSmall) PlanHint(stringResource(R.string.split_too_small), error = true)
        }
        item {
            PlanHint(stringResource(R.string.split_explain), Modifier.padding(vertical = 12.dp))
            if (state.changeFailed) {
                PlanHint(stringResource(R.string.split_retry), Modifier.padding(bottom = 12.dp), error = true)
            }
            BubbleButton(
                onClick = planClick(PlanAction.DISTRIBUTE) {
                    focus.clearFocus()
                    preview?.let { vm.confirm(it) }
                },
                enabled = preview != null && !tooSmall && !state.saving,
                modifier = Modifier.fillMaxWidth().planExposure(
                    PlanAction.DISTRIBUTE, preview != null && !tooSmall && !state.saving,
                ),
            ) { Text(stringResource(R.string.split_confirm)) }
        }
    }
    if (picking != 0) PlanTracking(PlanScreen.GOAL_CHOICES) {
        val choices = if (picking == 1) options.choices else candidates
        BubbleBottomSheet({ picking = 0 }, scrollState = null) { enabled, close ->
            BubbleSheetHeader(
                stringResource(if (picking == 1) R.string.split_first else R.string.split_second),
                planClick(PlanAction.CLOSE, close), enabled = enabled,
            )
            LazyColumn {
                itemsIndexed(choices, key = { _, goal -> goal.id }) { index, goal ->
                    BubbleGroupedRow(index, choices.size) {
                        BubbleListRow(
                            Modifier.clickable(enabled = enabled, role = Role.Button, onClick = planClick(PlanAction.SELECT_GOAL) {
                                if (picking == 1) {
                                    firstId = goal.id
                                    if (second.id == goal.id) secondId = first.id
                                } else {
                                    secondId = goal.id
                                }
                                close()
                            }).padding(14.dp),
                        ) {
                            Text("${goal.name} · ${goal.currency}")
                            PlanHint("${stringResource(R.string.goal_remaining)} · ${(goal.sum - goal.savedSum).formatGoalMoney(goal.currency)}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalChoice(action: PlanAction, label: String, goal: Goal, percent: Int?, enabled: Boolean, onClick: () -> Unit) {
    BubbleFieldRow(
        Icons.Outlined.Savings, "$label · ${goal.currency}",
        Modifier.planExposure(action, enabled).clickable(enabled = enabled, role = Role.Button, onClick = planClick(action, onClick)),
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
    ) {
        Text(if (percent != null) stringResource(R.string.split_amount, goal.name, percent) else goal.name)
    }
}

@Composable
private fun SplitAmounts(
    parts: List<Pair<Goal, BigDecimal>>,
    unallocated: BigDecimal?,
    openHistory: ((Int) -> Unit)? = null,
) {
    BubbleGroup {
        for ((goal, amount) in parts) {
            val money = amount.formatGoalMoney(goal.currency, showPlus = true, exact = true)
            if (openHistory == null) {
                BubbleValueRow(goal.name, money)
            } else {
                BubbleListRow(
                    Modifier.planExposure(PlanAction.OPEN_GOAL).clickable(role = Role.Button,
                        onClick = planClick(PlanAction.OPEN_GOAL) { openHistory(goal.id) }).padding(14.dp),
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                ) {
                    Text(goal.name)
                    Text(money, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (unallocated != null) {
            BubbleValueRow(stringResource(R.string.split_free), unallocated.formatGoalMoney(parts.first().first.currency, exact = true))
        }
    }
}
