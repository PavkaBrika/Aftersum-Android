package com.breckneck.debtbook.core.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun <T : Any> LedgerScreen(
    title: String,
    insets: PaddingValues,
    onBack: () -> Unit,
    state: LedgerState<T>,
    retry: () -> Unit,
    action: @Composable (Dp) -> Unit = { Spacer(Modifier.size(it)) },
    content: LazyListScope.(T) -> Unit,
) {
    BubbleScaffold(
        hostInsets = insets,
        topBar = { BubbleTopBar(title, planClick(PlanAction.BACK, onBack), insets, action = action) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
            when {
                state.failed -> item {
                    BubbleOutlinedButton(planClick(PlanAction.RETRY, retry), Modifier.planExposure(PlanAction.RETRY)) { Text(stringResource(R.string.history_retry)) }
                }
                state.data == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else -> content(state.data)
            }
        }
    }
}

/** Keep the editor mounted until BubbleBottomSheet has finished sliding out. */
@Composable
internal fun LedgerState<*>.savedSinceOpen(): Boolean {
    val openedAt = remember { revision }
    return revision > openedAt
}

@Composable
internal fun SubscriptionNote(
    @StringRes message: Int,
    modifier: Modifier = Modifier,
    source: PlusPlace = LocalPlanEvents.current?.screen?.place ?: PlusPlace.SETTINGS,
) {
    val colors = bubbleColors()
    val showPlus = LocalOpenPlus.current
    BubbleGroup(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BubbleListRow(leading = { Icon(Icons.Outlined.Lock, null, tint = colors.muted) }) {
                Text(stringResource(message), color = colors.muted)
            }
            BubbleButton(
                planClick(PlanAction.OPEN_PLUS) { showPlus(source) },
                Modifier.fillMaxWidth().planExposure(PlanAction.OPEN_PLUS),
            ) { Text(stringResource(R.string.plus_plans)) }
        }
    }
}

@Composable
internal fun PlanHint(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val colors = bubbleColors()
    Text(
        text, modifier, style = MaterialTheme.typography.bodyMedium,
        color = if (error) colors.danger else colors.muted,
    )
}

/** Lists share the pinned header and system insets of the finance category picker. */
@Composable
internal fun PlanSheetList(
    title: String,
    enabled: Boolean,
    close: () -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    BubbleSheetLayout(
        header = {
            BubbleSheetHeader(title, planClick(PlanAction.CLOSE, close), enabled = enabled,
                floating = LocalFullHeightSheet.current)
        },
        footer = footer,
    ) { padding ->
        WithScrollClearance(padding) {
            LazyColumn(
                modifier = modifier.fillMaxWidth(),
                contentPadding = padding,
                userScrollEnabled = LocalFullHeightSheet.current,
                content = content,
            )
        }
    }
}
