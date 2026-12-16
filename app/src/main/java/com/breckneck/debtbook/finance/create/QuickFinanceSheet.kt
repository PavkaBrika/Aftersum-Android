package com.breckneck.debtbook.finance.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.finance.QuickEntryTracking
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeActionColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.financeRecordLabel
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.math.BigDecimal

@Composable
internal fun QuickFinanceSheet(
    vm: CreateFinanceViewModel,
    amounts: List<BigDecimal>,
    tracking: QuickEntryTracking,
    onDismiss: () -> Unit,
) {
    val status by vm.saveState.observeAsState()
    val options by vm.categories.observeAsState(emptyList())
    val category = options.find { it.category.id == vm.categoryId.value && !it.category.archived }?.category
    val failed by vm.loadFailed.observeAsState(false)
    val direction = requireNotNull(vm.direction.value)
    val expense = direction == FinanceCategoryState.EXPENSE
    val saving = status == CreateFinanceViewModel.SaveState.SAVING
    val saved = status == CreateFinanceViewModel.SaveState.SAVED
    var details by rememberSaveable { mutableStateOf(false) }
    val amount = rememberTextFieldState(vm.amount)
    val comment = rememberTextFieldState(vm.comment)
    val colors = bubbleColors()
    val parsed = DecimalInput.parse(amount.text.toString(), vm.currency)?.takeIf { it.signum() > 0 }
    LaunchedEffect(vm) {
        if (options.isEmpty() && !saved) vm.reload()
    }
    BubbleBottomSheet(
        onDismiss = onDismiss,
        dismissEnabled = !saving,
        hideRequested = saved,
        scrollState = null,
    ) { enabled, close ->
        val manager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val size = LocalWindowInfo.current.containerSize
        val wide = with(LocalDensity.current) { size.width.toDp() >= 560.dp && size.height.toDp() < 480.dp }
        QuickFinanceLayout(
            wide = wide,
            header = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (category != null) CategoryBadge(category)
                    BubbleSheetHeader(
                        category?.localizedName().orEmpty(),
                        onClose = { tracking.pressed(EntryAction.CLOSE); close() },
                        modifier = Modifier.weight(1f).then(tracking.visible(enabled = enabled)),
                        enabled = enabled,
                    )
                }
            },
            footer = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val canSave = enabled && category != null && parsed != null
                    TextButton(
                        modifier = if (details) tracking.visible(EntryAction.HIDE_DETAILS, enabled) else Modifier,
                        onClick = {
                            tracking.pressed(if (details) EntryAction.HIDE_DETAILS else EntryAction.SHOW_DETAILS)
                            manager.clearFocus()
                            keyboard?.hide()
                            details = !details
                        },
                        enabled = enabled,
                    ) {
                        Text(stringResource(if (details) R.string.finance_quick_collapse else R.string.finance_quick_details),
                            color = colors.action)
                    }
                    BubbleButton(
                        onClick = vm::save,
                        modifier = Modifier.weight(1f).then(tracking.visible(EntryAction.SAVE, canSave)),
                        enabled = canSave,
                        colors = financeActionColors(direction),
                    ) { Text(stringResource(financeRecordLabel(direction))) }
                }
            },
        ) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(focus) {
                if (enabled && !details) {
                    focus.requestFocus()
                    keyboard?.show()
                }
            }
            BubbleAmountField(
                amount, vm.currency, vm::changeAmount, Modifier.focusRequester(focus),
                acceptEdits = enabled, allowSign = false,
                verticalPadding = if (wide) 4.dp else 14.dp,
                containerColor = if (expense) colors.dangerContainer else colors.mint,
                contentColor = if (expense) colors.danger else colors.onMint,
                errorMessage = if (amount.text.isNotEmpty() && parsed == null)
                    stringResource(R.string.repayment_invalid) else null,
            )
            if (amounts.isNotEmpty()) {
                Row(
                    tracking.visible(EntryAction.SELECT_AMOUNT, enabled).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    amounts.forEach { sum ->
                        BubbleFilterChip(
                            label = sum.financeMoney(vm.currency),
                            selected = parsed?.compareTo(sum) == 0,
                            enabled = enabled,
                            onClick = {
                                tracking.pressed(EntryAction.SELECT_AMOUNT)
                                val text = DecimalInput.format(sum, currency = vm.currency)
                                amount.setTextAndPlaceCursorAtEnd(text)
                                vm.changeAmount(text)
                            },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = details,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) { FinanceEntryDetails(vm, comment, enabled && details, tracking) }
            if (status == CreateFinanceViewModel.SaveState.ERROR || failed) {
                Text(stringResource(R.string.save_failed_retry), color = colors.danger)
            }
        }
    }
}

@Composable
private fun QuickFinanceLayout(
    wide: Boolean,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    fields: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val fullHeight = LocalFullHeightSheet.current
    if (wide) {
        // Keep actions beside the focused field when the keyboard leaves only a few lines.
        Row(
            Modifier.fillMaxWidth().sheetVerticalInsets().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(scroll, enabled = fullHeight), content = fields)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState(), enabled = fullHeight),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                header()
                footer()
            }
        }
    } else {
        BubbleSheetLayout(header, footer, verticalPadding = 12.dp, gap = 8.dp) { padding ->
            WithScrollClearance(padding) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(scroll, enabled = fullHeight).padding(padding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = fields,
                )
            }
        }
    }
}
