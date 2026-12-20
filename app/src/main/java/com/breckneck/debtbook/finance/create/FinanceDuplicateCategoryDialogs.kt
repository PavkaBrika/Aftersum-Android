package com.breckneck.debtbook.finance.create

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.CancellationException

@Composable
internal fun duplicateCategoryContext(option: FinanceCategoryOption): String? {
    val history = option.duplicateHistory ?: return null
    val latest = history.latest ?: return stringResource(R.string.finance_duplicate_no_entries)
    return stringResource(
        if (option.category.state == FinanceCategoryState.EXPENSE) R.string.finance_duplicate_last_expense
        else R.string.finance_duplicate_last_income,
        latest.sum.financeMoney(latest.currency), latest.displayDay(),
    )
}

@Composable
internal fun CategoryPickerLabel(option: FinanceCategoryOption, name: String) {
    Text(name)
    duplicateCategoryContext(option)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = bubbleColors().muted)
    }
}

@Composable
internal fun DuplicateCategoryHistoryDialog(
    option: FinanceCategoryOption,
    load: suspend (Int) -> List<Finance>,
    onDismiss: () -> Unit,
) {
    val colors = bubbleColors()
    var retry by remember { mutableIntStateOf(0) }
    val entries by produceState<Result<List<Finance>>?>(null, option.category.id, retry) {
        value = null
        value = try {
            Result.success(load(option.category.id))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
        title = { Text(stringResource(R.string.finance_duplicate_history_title, option.category.localizedName())) },
        text = {
            val rows = entries?.getOrNull()
            when {
                entries == null -> CircularProgressIndicator()
                rows == null -> TextButton({ retry++ }) { Text(stringResource(R.string.history_retry)) }
                rows.isEmpty() -> Text(stringResource(R.string.finance_duplicate_no_entries))
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(rows, key = { it.id }) { row ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(row.sum.financeMoney(row.currency), style = MaterialTheme.typography.titleSmall)
                            Text(row.displayDay(), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                            row.info?.takeIf { it.isNotBlank() }?.let { Text(it) }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.finance_duplicate_close)) } },
    )
}

@Composable
internal fun MergeFinanceCategoriesDialog(
    source: FinanceCategoryOption,
    targets: List<FinanceCategoryOption>,
    busy: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (FinanceCategory) -> Unit,
) {
    var targetId by rememberSaveable { mutableIntStateOf(0) }
    val target = targets.firstOrNull { it.category.id == targetId }
    val count = source.duplicateHistory?.count ?: return
    val colors = bubbleColors()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !busy, dismissOnClickOutside = !busy),
        containerColor = colors.paper,
        titleContentColor = colors.ink,
        textContentColor = colors.ink,
        title = { Text(stringResource(R.string.finance_duplicate_merge_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (target == null) {
                    Text(stringResource(R.string.finance_duplicate_choose_target))
                    BubbleGroup(Modifier.selectableGroup()) {
                        targets.forEachIndexed { index, option ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 10.dp))
                            MergeCategoryRow(
                                option,
                                Modifier.selectable(false, enabled = !busy, role = Role.Button) { targetId = option.category.id },
                            )
                        }
                    }
                } else {
                    Text(stringResource(R.string.finance_duplicate_keep))
                    BubbleGroup { MergeCategoryRow(target) }
                    Text(pluralStringResource(R.plurals.finance_duplicate_merge_count, count, count))
                    if (source.hasExpenseLimit) {
                        Text(stringResource(R.string.finance_removed_category_limits), color = colors.danger)
                    }
                }
                if (failed) Text(
                    stringResource(R.string.finance_duplicate_merge_retry),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.danger,
                )
            }
        },
        dismissButton = {
            TextButton(onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            if (target != null) TextButton({ onConfirm(target.category) }, enabled = !busy) {
                Text(stringResource(R.string.finance_duplicate_merge_confirm))
            }
        },
    )
}

@Composable
private fun MergeCategoryRow(option: FinanceCategoryOption, modifier: Modifier = Modifier) {
    val name = option.category.localizedName()
    BubbleListRow(
        modifier.heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        leading = { CategoryBadge(option.category, Modifier.size(32.dp)) },
    ) {
        CategoryPickerLabel(option, name)
        if (option.category.archived) Text(
            stringResource(R.string.finance_duplicate_target_archived),
            style = MaterialTheme.typography.bodySmall, color = bubbleColors().muted,
        )
    }
}

private fun Finance.displayDay(): String = LedgerDate.display(calendarDay ?: LedgerDate.fromDate(date))
