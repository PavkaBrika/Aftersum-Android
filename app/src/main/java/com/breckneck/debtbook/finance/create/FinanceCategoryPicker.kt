package com.breckneck.debtbook.finance.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption

@Composable
internal fun FinanceCategoryPicker(
    vm: CreateFinanceViewModel,
    options: List<FinanceCategoryOption>,
    selectedId: Int,
    onDismiss: () -> Unit,
    onSelect: (FinanceCategory) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = bubbleColors()
    val pendingId by vm.pendingCategoryRemoval.observeAsState()
    val changing by vm.categoryChanging.observeAsState(false)
    val failed by vm.categoryChangeFailed.observeAsState(false)
    val pending = options.find { it.category.id == pendingId && !it.category.archived }
    val (archived, active) = options.partition { it.category.archived }
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }

    BubbleBottomSheet(
        onDismiss = {
            vm.cancelCategoryRemoval()
            onDismiss()
        },
        dismissEnabled = !changing && pending == null,
    ) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.you_must_select_category), close, enabled = enabled)
        BubbleOutlinedButton(onAdd, Modifier.fillMaxWidth(), enabled = enabled) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Text(stringResource(R.string.create_new_category), Modifier.padding(start = 8.dp))
        }
        if (failed && pending == null) CategoryChangeError()
        if (archived.isNotEmpty()) {
            TextButton(onClick = { archiveExpanded = !archiveExpanded }, enabled = enabled) {
                Text(
                    stringResource(
                        if (archiveExpanded) R.string.finance_hide_archived_categories else R.string.finance_archived_categories,
                    ),
                )
                Spacer(Modifier.width(4.dp))
                Icon(if (archiveExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
        }
        AnimatedVisibility(archiveExpanded && archived.isNotEmpty()) {
            BubbleGroup {
                archived.forEachIndexed { index, option ->
                    val category = option.category
                    key(category.id) {
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        val name = category.localizedName()
                        val restoreLabel = stringResource(R.string.finance_restore_category_named, name)
                        BubbleListRow(
                            modifier = Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                            leading = { CategoryBadge(category, Modifier.size(32.dp)) },
                            trailing = {
                                TextButton(
                                    onClick = { vm.restoreCategory(category.id) },
                                    enabled = enabled,
                                    modifier = Modifier.semantics { contentDescription = restoreLabel },
                                ) {
                                    Text(stringResource(R.string.finance_restore_category))
                                }
                            },
                        ) { Text(name) }
                    }
                }
            }
        }
        if (active.isNotEmpty()) {
            BubbleGroup(Modifier.selectableGroup()) {
                active.forEachIndexed { index, option ->
                    val category = option.category
                    key(category.id) {
                        val selected = category.id == selectedId
                        val name = category.localizedName()
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BubbleListRow(
                                Modifier.weight(1f)
                                    .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
                                        onSelect(category)
                                        close()
                                    }
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                leading = { CategoryBadge(category, Modifier.size(32.dp)) },
                                trailing = { if (selected) Icon(Icons.Outlined.Check, null, tint = colors.ink) },
                            ) { Text(name) }
                            BubbleActionsMenu(
                                description = stringResource(R.string.finance_category_actions, name),
                                diameter = 36.dp,
                                modifier = Modifier.padding(end = 4.dp),
                                enabled = enabled,
                            ) { dismiss ->
                                BubbleActionItem(
                                    label = stringResource(
                                        if (option.hasTransactions) R.string.finance_archive_category else R.string.delete_category,
                                    ),
                                    icon = if (option.hasTransactions) Icons.Outlined.Archive else Icons.Outlined.Delete,
                                    onClick = {
                                        dismiss()
                                        vm.requestCategoryRemoval(category.id)
                                    },
                                    destructive = !option.hasTransactions,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (pending != null) {
        val archive = pending.hasTransactions
        AlertDialog(
            onDismissRequest = vm::cancelCategoryRemoval,
            properties = DialogProperties(dismissOnBackPress = !changing, dismissOnClickOutside = !changing),
            containerColor = colors.paper,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
            title = { Text(stringResource(if (archive) R.string.finance_archive_category else R.string.delete_category)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (archive) R.string.finance_archive_category_message else R.string.finance_delete_empty_category_message,
                            pending.category.localizedName(),
                        ),
                    )
                    if (failed) CategoryChangeError()
                }
            },
            confirmButton = {
                TextButton(vm::confirmCategoryRemoval, enabled = !changing) {
                    if (archive) {
                        Text(stringResource(R.string.finance_archive))
                    } else {
                        Text(stringResource(R.string.delete), color = if (changing) colors.muted else colors.danger)
                    }
                }
            },
            dismissButton = {
                TextButton(vm::cancelCategoryRemoval, enabled = !changing) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun CategoryChangeError() {
    Text(
        stringResource(R.string.history_change_failed),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = bubbleColors().danger,
    )
}
