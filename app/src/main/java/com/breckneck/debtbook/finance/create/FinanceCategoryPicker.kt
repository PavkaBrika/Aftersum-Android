package com.breckneck.debtbook.finance.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.util.matchingNames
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
    onEdit: (FinanceCategory) -> Unit,
) {
    val colors = bubbleColors()
    val pendingId by vm.pendingCategoryRemoval.observeAsState()
    val changing by vm.categoryChanging.observeAsState(false)
    val failed by vm.categoryChangeFailed.observeAsState(false)
    val pending = options.find { it.category.id == pendingId && !it.category.archived }
    val (archived, active) = options.partition { it.category.archived }
    val visibleArchive = if (vm.editing) emptyList() else archived
    val listScrollState = rememberScrollState()
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }

    var historyId by rememberSaveable { mutableIntStateOf(0) }
    var mergeSourceId by rememberSaveable { mutableIntStateOf(0) }
    val history = options.firstOrNull { it.category.id == historyId }
    val mergeSource = options.firstOrNull { it.category.id == mergeSourceId && it.duplicateHistory != null }
    val targets = mergeSource?.let { source ->
        val ids = options.map { it.category }.matchingNames(source.category, vm::categoryLabel).mapTo(mutableSetOf()) { it.id }
        options.filter { it.category.id in ids && it.duplicateHistory != null }
    }.orEmpty()
    val onHistory: (FinanceCategoryOption) -> Unit = { historyId = it.category.id }
    val onMerge: (FinanceCategoryOption) -> Unit = {
        vm.clearCategoryChangeError()
        mergeSourceId = it.category.id
    }

    BubbleBottomSheet(
        onDismiss = {
            vm.cancelCategoryRemoval()
            onDismiss()
        },
        dismissEnabled = !changing && pending == null && history == null && mergeSource == null,
        scrollState = null,
    ) { enabled, close ->
        BubbleSheetLayout(
            header = {
                // Keyboard navigation can focus a row behind the header and scroll a restored list.
                val closeFocus = remember { FocusRequester() }
                val input = LocalInputModeManager.current
                LaunchedEffect(closeFocus) {
                    if (input.inputMode == InputMode.Keyboard) closeFocus.requestFocus()
                }
                BubbleSheetHeader(
                    stringResource(R.string.you_must_select_category), close, enabled = enabled,
                    closeModifier = Modifier.focusRequester(closeFocus), floating = LocalFullHeightSheet.current,
                )
            },
            footer = {
                BubbleButton(onAdd, Modifier.fillMaxWidth(), enabled = enabled) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.create_new_category), Modifier.padding(start = 8.dp))
                }
            },
        ) { padding ->
            val scrollable = LocalFullHeightSheet.current
            WithScrollClearance(padding) {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("categoryChoices")
                        .verticalScroll(listScrollState, enabled = scrollable)
                        .padding(padding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (failed && pending == null && mergeSource == null) CategoryChangeError()
                    if (active.isNotEmpty()) {
                        ActiveCategoryList(
                            categories = active,
                            selectedId = selectedId,
                            enabled = enabled,
                            onSelect = {
                                onSelect(it)
                                close()
                            },
                            showCategoryActions = !vm.editing,
                            onRemove = vm::requestCategoryRemoval,
                            onEdit = onEdit,
                            onHistory = onHistory,
                            onMerge = onMerge,
                        )
                    }
                    if (visibleArchive.isNotEmpty()) {
                        ArchivedCategoryList(
                            categories = visibleArchive,
                            enabled = enabled,
                            expanded = archiveExpanded,
                            onExpandedChange = { archiveExpanded = it },
                            onRestore = vm::restoreCategory,
                            onHistory = onHistory,
                            onMerge = onMerge,
                        )
                    }
                }
            }
        }
    }
    if (history != null) {
        DuplicateCategoryHistoryDialog(history, load = vm::categoryHistory, onDismiss = { historyId = 0 })
    }
    if (mergeSource != null && targets.isNotEmpty()) {
        key(mergeSource.category.id) {
            MergeFinanceCategoriesDialog(
                source = mergeSource,
                targets = targets,
                busy = changing,
                failed = failed,
                onDismiss = { mergeSourceId = 0; vm.clearCategoryChangeError() },
                onConfirm = { vm.mergeCategories(mergeSource, it) },
            )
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (archive) R.string.finance_archive_category_message else R.string.finance_delete_empty_category_message,
                            pending.category.localizedName(),
                        ),
                    )
                    if (pending.hasExpenseLimit && !archive) {
                        Text(stringResource(R.string.finance_removed_category_limits), color = colors.danger)
                    }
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
private fun ActiveCategoryList(
    categories: List<FinanceCategoryOption>,
    selectedId: Int,
    enabled: Boolean,
    onSelect: (FinanceCategory) -> Unit,
    showCategoryActions: Boolean,
    onRemove: (Int) -> Unit,
    onEdit: (FinanceCategory) -> Unit,
    onHistory: (FinanceCategoryOption) -> Unit,
    onMerge: (FinanceCategoryOption) -> Unit,
) {
    val colors = bubbleColors()
    BubbleGroup(Modifier.selectableGroup()) {
        categories.forEachIndexed { index, option ->
            val category = option.category
            key(category.id) {
                val selected = category.id == selectedId
                val name = category.localizedName()
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                val revealSelection = if (selected) {
                    val requester = remember { BringIntoViewRequester() }
                    var placed by remember { mutableStateOf(false) }
                    LaunchedEffect(placed) {
                        if (placed) requester.bringIntoView()
                    }
                    Modifier.bringIntoViewRequester(requester).onPlaced { placed = true }
                } else Modifier
                Row(revealSelection, verticalAlignment = Alignment.CenterVertically) {
                    BubbleListRow(
                        Modifier.weight(1f)
                            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
                                onSelect(category)
                            }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        leading = { CategoryBadge(category, Modifier.size(32.dp)) },
                        trailing = { if (selected) Icon(Icons.Outlined.Check, null, tint = colors.ink) },
                    ) { CategoryPickerLabel(option, name) }
                    if (showCategoryActions) {
                        BubbleActionsMenu(
                            description = categoryActionsLabel(option, name),
                            diameter = 36.dp,
                            modifier = Modifier.padding(end = 4.dp),
                            enabled = enabled,
                        ) { dismiss ->
                            BubbleActionItem(
                                label = stringResource(R.string.finance_edit_category),
                                icon = Icons.Outlined.Edit,
                                onClick = { dismiss(); onEdit(category) },
                            )
                            DuplicateCategoryMenuItems(option, onHistory, onMerge, dismiss)
                            BubbleActionItem(
                                label = stringResource(R.string.finance_remove_category),
                                icon = Icons.Outlined.RemoveCircleOutline,
                                onClick = {
                                    dismiss()
                                    onRemove(category.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivedCategoryList(
    categories: List<FinanceCategoryOption>,
    enabled: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onRestore: (Int) -> Unit,
    onHistory: (FinanceCategoryOption) -> Unit,
    onMerge: (FinanceCategoryOption) -> Unit,
) {
    var revealOnExpand by remember { mutableStateOf(false) }
    val archiveVisibility = remember { MutableTransitionState(expanded) }
    archiveVisibility.targetState = expanded
    val firstArchivedRow = remember { BringIntoViewRequester() }
    LaunchedEffect(expanded, archiveVisibility.isIdle, revealOnExpand) {
        if (expanded && archiveVisibility.isIdle && revealOnExpand) {
            firstArchivedRow.bringIntoView()
            revealOnExpand = false
        }
    }

    val disclosureState = stringResource(
        if (expanded) R.string.finance_archive_expanded else R.string.finance_archive_collapsed,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(ArchiveMotionMillis),
        label = "Archive chevron",
    )
    Column {
        TextButton(
            onClick = {
                onExpandedChange(!expanded)
                revealOnExpand = !expanded
            },
            modifier = Modifier.fillMaxWidth().semantics { stateDescription = disclosureState },
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = bubbleColors().muted),
        ) {
            Text(stringResource(R.string.finance_archived_categories), Modifier.weight(1f))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.rotate(chevronRotation))
        }
        AnimatedVisibility(
            visibleState = archiveVisibility,
            modifier = Modifier.testTag("financeArchivedCategoryList"),
            enter = expandVertically(tween(ArchiveMotionMillis), expandFrom = Alignment.Top) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(ArchiveMotionMillis), shrinkTowards = Alignment.Top) + fadeOut(tween(180)),
        ) {
            BubbleGroup {
                categories.forEachIndexed { index, option ->
                    val category = option.category
                    key(category.id) {
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        val name = category.localizedName()
                        val restoreLabel = stringResource(R.string.finance_restore_category_named, name)
                        Row(
                            modifier = if (index == 0) Modifier.bringIntoViewRequester(firstArchivedRow) else Modifier,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BubbleListRow(
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                leading = { CategoryBadge(category, Modifier.size(32.dp)) },
                                trailing = {
                                    TextButton(
                                        onClick = { onRestore(category.id) },
                                        enabled = enabled && expanded,
                                        modifier = Modifier.semantics { contentDescription = restoreLabel },
                                    ) { Text(stringResource(R.string.finance_restore_category)) }
                                },
                            ) { CategoryPickerLabel(option, name) }
                            if (option.duplicateHistory != null) {
                                BubbleActionsMenu(
                                    description = categoryActionsLabel(option, name),
                                    diameter = 36.dp,
                                    modifier = Modifier.padding(end = 4.dp),
                                    enabled = enabled && expanded,
                                ) { dismiss -> DuplicateCategoryMenuItems(option, onHistory, onMerge, dismiss) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun categoryActionsLabel(option: FinanceCategoryOption, name: String): String =
    if (option.duplicateHistory != null) stringResource(
        R.string.finance_duplicate_category_actions,
        name, duplicateCategoryContext(option).orEmpty(),
    ) else stringResource(R.string.finance_category_actions, name)

@Composable
private fun DuplicateCategoryMenuItems(
    option: FinanceCategoryOption,
    onHistory: (FinanceCategoryOption) -> Unit,
    onMerge: (FinanceCategoryOption) -> Unit,
    dismiss: () -> Unit,
) {
    if (option.duplicateHistory == null) return
    BubbleActionItem(stringResource(R.string.finance_duplicate_view_entries), Icons.Outlined.ReceiptLong, {
        dismiss(); onHistory(option)
    })
    BubbleActionItem(stringResource(R.string.finance_duplicate_merge_action), Icons.Outlined.MergeType, {
        dismiss(); onMerge(option)
    })
}

private const val ArchiveMotionMillis = 240

@Composable
private fun CategoryChangeError() {
    Text(
        stringResource(R.string.history_change_failed),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = bubbleColors().danger,
    )
}
