package com.breckneck.debtbook.finance.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.flow.first

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateFinanceScreen(vm: CreateFinanceViewModel, hostInsets: PaddingValues, onBack: () -> Unit, onAddCategory: (FinanceCategoryState) -> Unit) {
    val colors = bubbleColors()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val direction by vm.direction.observeAsState(FinanceCategoryState.EXPENSE)
    val day by vm.day.observeAsState(requireNotNull(vm.day.value))
    val id by vm.categoryId.observeAsState(0)
    val categories by vm.categories.observeAsState(emptyList())
    val selected = categories.find { it.id == id }
    val saveState by vm.saveState.observeAsState()
    val deleting by vm.deleting.observeAsState(false)
    val enabled = saveState != CreateFinanceViewModel.SaveState.SAVING && saveState != CreateFinanceViewModel.SaveState.SAVED && !deleting
    com.breckneck.debtbook.core.navigation.RouteBackHandler(enabled = !enabled) {}
    val failed by vm.loadFailed.observeAsState(false)
    val deleteFailed by vm.deleteFailed.observeAsState(false)
    var attempted by rememberSaveable { mutableStateOf(false) }
    var categoryScrollRequest by remember { mutableIntStateOf(0) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val amount = rememberTextFieldState(vm.amount)
    val comment = rememberTextFieldState(vm.comment)
    val expense = direction == FinanceCategoryState.EXPENSE
    val accentContainer = if (expense) colors.dangerContainer else colors.mint
    val accentContent = if (expense) colors.danger else colors.onMint
    val title = if (vm.editing) R.string.finance_edit_entry else if (expense)
        R.string.finance_new_expense else R.string.finance_new_income
    val missingCategory = !vm.editing && selected == null
    val showCategoryError = attempted && missingCategory
    val categoryErrorVisibility = remember { MutableTransitionState(false) }
    categoryErrorVisibility.targetState = showCategoryError
    val firstCategoryRequester = remember { BringIntoViewRequester() }
    val firstCategoryAnchor = Modifier.bringIntoViewRequester(firstCategoryRequester)

    LaunchedEffect(categoryScrollRequest) {
        if (categoryScrollRequest == 0) return@LaunchedEffect
        // The message changes the space available above the save button.
        snapshotFlow { categoryErrorVisibility.isIdle }.first { it }
        if (categoryErrorVisibility.currentState) firstCategoryRequester.bringIntoView()
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        scrollBehindBarsWithIme = true,
        bottomBarScrim = false,
        topBar = {
            BubbleTopBar(stringResource(title), onBack, hostInsets, backEnabled = enabled)
        },
        bottomAction = {
            if (saveState == CreateFinanceViewModel.SaveState.ERROR) {
                BubbleGroup(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.save_failed_retry), Modifier.padding(12.dp), color = colors.danger)
                }
            }
            AnimatedVisibility(visibleState = categoryErrorVisibility) {
                BubbleGroup(Modifier.padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(R.string.you_must_select_category),
                        Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.danger,
                    )
                }
            }
            BubbleButton(
                {
                    attempted = true
                    if (missingCategory) categoryScrollRequest++
                    focus.clearFocus()
                    vm.save()
                },
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                enabled = enabled,
                colors = financeActionColors(direction),
            ) {
                Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
                Text(stringResource(R.string.finance_save_entry), Modifier.padding(start = 8.dp))
            }
        },
    ) { padding ->
        BubbleFormScroll(padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!vm.editing) FinanceDirection(direction, enabled = enabled, select = vm::changeDirection)
            val amountError = if (attempted && (amount.text.isEmpty() || vm.parsedAmount() == null))
                stringResource(R.string.repayment_invalid) else null
            BubbleAmountField(
                amount,
                vm.currency,
                vm::changeAmount,
                acceptEdits = enabled,
                errorMessage = amountError,
                containerColor = accentContainer,
                contentColor = accentContent,
            )
            if (amountError != null) Text(amountError, color = colors.danger)

            BubbleGroup {
                BubbleFieldRow(Icons.Outlined.DateRange, stringResource(R.string.finance_entry_date),
                    Modifier.clickable(enabled = enabled, role = Role.Button) { focus.clearFocus(); calendar = true }) {
                    Text(LedgerDate.display(day))
                }
                HorizontalDivider()
                BubbleTextFieldRow(Icons.Outlined.Edit, stringResource(R.string.comment), comment,
                    stringResource(R.string.due_optional), enabled, null, { true }, vm::changeComment)
            }
            if (vm.editing) {
                selected?.let { BubbleGroup { BubbleValueRow(stringResource(R.string.category), it.localizedName()) } }
            } else {
                BubbleSectionTitle(stringResource(R.string.category))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEachIndexed { index, category ->
                        FilterChip(id == category.id, { if (id != category.id) {
                                vm.categoryId.value = category.id
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                            } },
                            { Text(category.localizedName()) }, modifier = if (index == 0) firstCategoryAnchor else Modifier,
                            enabled = enabled, shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.paper,
                                selectedContainerColor = accentContainer,
                                selectedLabelColor = accentContent,
                            ),
                            leadingIcon = { CategoryBadge(category, Modifier.size(23.dp)) })
                    }
                    AssistChip({ focus.clearFocus(); onAddCategory(direction) },
                        { Text(stringResource(R.string.create_new_category)) },
                        modifier = if (categories.isEmpty()) firstCategoryAnchor else Modifier,
                        enabled = enabled, shape = CircleShape,
                        leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) })
                }
                if (selected != null) TextButton({ confirmDelete = true }, enabled = enabled) {
                    Text(stringResource(R.string.delete_category), color = colors.danger)
                }
            }
            if (failed) BubbleOutlinedButton(vm::reload) { Text(stringResource(R.string.history_retry)) }
        }
    }
    if (calendar) FinanceDatePicker(day, onSelect = { vm.day.value = it; calendar = false }, onDismiss = { calendar = false })
    if (confirmDelete && selected != null) {
        ConfirmationBottomSheet(stringResource(R.string.delete_category),
            stringResource(R.string.finance_delete_category_all, selected.localizedName()), vm::deleteSelected,
            { confirmDelete = false }, confirmText = stringResource(R.string.delete), dismissText = stringResource(R.string.cancel),
            enabled = !deleting, errorMessage = if (deleteFailed) stringResource(R.string.history_change_failed) else null)
    }
    LaunchedEffect(id) { if (id == 0) confirmDelete = false }
}
