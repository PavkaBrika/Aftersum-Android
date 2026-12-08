package com.breckneck.debtbook.finance.create

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState

@Composable
internal fun CreateFinanceScreen(
    vm: CreateFinanceViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    fromOnboarding: Boolean,
    onCurrencyClick: (String) -> Unit,
    onAddCategory: (FinanceCategoryState) -> Unit,
) {
    val colors = bubbleColors()
    val haptic = LocalHapticFeedback.current
    val direction by vm.direction.observeAsState(FinanceCategoryState.EXPENSE)
    val day by vm.day.observeAsState(requireNotNull(vm.day.value))
    val draftCurrency by vm.draftCurrency.observeAsState(vm.currency)
    val currency = if (vm.editing) vm.currency else draftCurrency
    val id by vm.categoryId.observeAsState(0)
    val categories by vm.categories.observeAsState(emptyList())
    val selected = categories.find { it.id == id }
    val saveState by vm.saveState.observeAsState()
    val deleting by vm.deleting.observeAsState(false)
    val enabled = saveState != CreateFinanceViewModel.SaveState.SAVING && saveState != CreateFinanceViewModel.SaveState.SAVED && !deleting
    com.breckneck.debtbook.core.navigation.RouteBackHandler(enabled = !enabled) {}
    val failed by vm.loadFailed.observeAsState(false)
    var attempted by rememberSaveable { mutableStateOf(false) }
    var revealInvalidField by remember { mutableIntStateOf(0) }
    var choosingCategory by rememberSaveable { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val amount = rememberTextFieldState(vm.amount)
    val comment = rememberTextFieldState(vm.comment)
    val expense = direction == FinanceCategoryState.EXPENSE
    val accentContainer = if (expense) colors.dangerContainer else colors.mint
    val accentContent = if (expense) colors.danger else colors.onMint
    val title = if (vm.editing) R.string.finance_edit_entry else if (expense)
        R.string.finance_new_expense else R.string.finance_new_income
    val invalidAmount = amount.text.isEmpty() || vm.parsedAmount() == null
    val missingCategory = !vm.editing && selected == null
    val amountError = if (attempted && invalidAmount) stringResource(R.string.repayment_invalid) else null
    val categoryError = attempted && missingCategory
    val amountRequester = remember { BringIntoViewRequester() }
    val categoryRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(revealInvalidField) {
        if (revealInvalidField > 0) {
            if (invalidAmount) amountRequester.bringIntoView()
            else if (missingCategory) categoryRequester.bringIntoView()
        }
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        bottomBarScrim = false,
        topBar = {
            BubbleTopBar(stringResource(title), onBack, hostInsets, backEnabled = enabled)
        },
        bottomAction = {
            Column(Modifier.fillMaxWidth().background(colors.background)) {
                if (saveState == CreateFinanceViewModel.SaveState.ERROR) {
                    Text(
                        stringResource(R.string.save_failed_retry),
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.danger,
                    )
                }
                BubbleButton(
                    {
                        attempted = true
                        if (invalidAmount || missingCategory) {
                            revealInvalidField++
                        } else {
                            focus.clearFocus()
                            vm.save()
                        }
                    },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    enabled = enabled,
                    colors = financeActionColors(direction),
                ) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                    val label = if (fromOnboarding) financeRecordLabel(direction) else R.string.finance_save_entry
                    Text(stringResource(label), Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        BubbleFormScroll(padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!vm.editing) {
                FinanceDirection(direction, enabled = enabled, select = vm::changeDirection)
            }

            Column(
                Modifier.bringIntoViewRequester(amountRequester),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BubbleAmountField(
                    amount,
                    currency,
                    vm::changeAmount,
                    acceptEdits = enabled,
                    errorMessage = amountError,
                    containerColor = accentContainer,
                    contentColor = accentContent,
                ) {
                    if (vm.canChangeCurrency) {
                        BubbleOutlinedButton(
                            onClick = {
                                focus.clearFocus()
                                keyboard?.hide()
                                onCurrencyClick(currency)
                            },
                            enabled = enabled,
                        ) {
                            Text(currency)
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                stringResource(R.string.select_currency),
                                Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Text(currency, color = accentContent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (amountError != null) Text(amountError, Modifier.padding(horizontal = 12.dp), color = colors.danger)
            }

            if (!vm.editing) {
                FinanceCategoryField(
                    selected,
                    enabled,
                    categoryError,
                    Modifier.bringIntoViewRequester(categoryRequester),
                ) {
                    focus.clearFocus()
                    keyboard?.hide()
                    choosingCategory = true
                }
            }

            BubbleGroup {
                BubbleFieldRow(Icons.Outlined.DateRange, stringResource(R.string.finance_entry_date),
                    Modifier.clickable(enabled = enabled, role = Role.Button) { focus.clearFocus(); calendar = true }) {
                    Text(regionalDate(day))
                }
                HorizontalDivider()
                BubbleTextFieldRow(Icons.Outlined.Edit, stringResource(R.string.comment), comment,
                    stringResource(R.string.due_optional), enabled, null, { true }, vm::changeComment)
            }
            if (vm.editing) {
                selected?.let { BubbleGroup { BubbleValueRow(stringResource(R.string.category), it.localizedName()) } }
            }
            if (failed) BubbleOutlinedButton(vm::reload) { Text(stringResource(R.string.history_retry)) }
        }
    }
    if (choosingCategory) {
        FinanceCategoryPicker(
            vm = vm,
            categories = categories,
            selectedId = id,
            onDismiss = { choosingCategory = false },
            onSelect = { category ->
                if (id != category.id) {
                    vm.categoryId.value = category.id
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            },
            onAdd = {
                choosingCategory = false
                onAddCategory(direction)
            },
        )
    }
    if (calendar) FinanceDatePicker(day, onSelect = { vm.day.value = it; calendar = false }, onDismiss = { calendar = false })
}

@Composable
private fun FinanceCategoryField(
    selected: FinanceCategory?,
    enabled: Boolean,
    showError: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = bubbleColors()
    val prompt = stringResource(R.string.you_must_select_category)
    val errorMessage = if (showError) stringResource(R.string.finance_category_not_selected) else null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BubbleGroup {
            BubbleFieldRow(
                Icons.Outlined.Category,
                stringResource(R.string.category),
                Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                    .semantics {
                        if (errorMessage != null) {
                            error(errorMessage)
                            liveRegion = LiveRegionMode.Polite
                        }
                    },
                trailing = {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.muted)
                },
            ) {
                Text(
                    selected?.localizedName() ?: prompt,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected == null) colors.muted else colors.ink,
                )
            }
        }
        if (errorMessage != null) {
            Text(
                errorMessage,
                Modifier.padding(horizontal = 12.dp),
                color = colors.danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun FinanceCategoryPicker(
    vm: CreateFinanceViewModel,
    categories: List<FinanceCategory>,
    selectedId: Int,
    onDismiss: () -> Unit,
    onSelect: (FinanceCategory) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = bubbleColors()
    val pendingId by vm.pendingCategoryDeletion.observeAsState()
    val deleting by vm.deleting.observeAsState(false)
    val deleteFailed by vm.deleteFailed.observeAsState(false)
    val pendingCategory = categories.find { it.id == pendingId }
    BubbleBottomSheet(
        onDismiss = {
            vm.cancelCategoryDeletion()
            onDismiss()
        },
        dismissEnabled = pendingCategory == null,
    ) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.you_must_select_category), close, enabled = enabled)
        BubbleOutlinedButton(onAdd, Modifier.fillMaxWidth(), enabled = enabled) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Text(stringResource(R.string.create_new_category), Modifier.padding(start = 8.dp))
        }
        if (categories.isNotEmpty()) {
            BubbleGroup(Modifier.selectableGroup()) {
                categories.forEachIndexed { index, category ->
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
                                    label = stringResource(R.string.delete_category),
                                    icon = Icons.Outlined.Delete,
                                    onClick = {
                                        dismiss()
                                        vm.requestCategoryDeletion(category.id)
                                    },
                                    destructive = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (pendingCategory != null) {
        AlertDialog(
            onDismissRequest = vm::cancelCategoryDeletion,
            properties = DialogProperties(dismissOnBackPress = !deleting, dismissOnClickOutside = !deleting),
            containerColor = colors.paper,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
            title = { Text(stringResource(R.string.delete_category)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.finance_delete_category_all, pendingCategory.localizedName()))
                    if (deleteFailed) {
                        Text(
                            stringResource(R.string.history_change_failed),
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = colors.danger,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(vm::confirmCategoryDeletion, enabled = !deleting) {
                    Text(stringResource(R.string.delete), color = if (deleting) colors.muted else colors.danger)
                }
            },
            dismissButton = {
                TextButton(vm::cancelCategoryDeletion, enabled = !deleting) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
