package com.breckneck.debtbook.debt.allocation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.Receivable
import com.breckneck.deptbook.domain.util.DecimalInput
import java.math.BigDecimal

@Composable
internal fun AllocationScreen(
    vm: AllocationViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    onDone: (Boolean) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val active = LocalRouteActive.current
    val book = state.book
    val draft = state.draft
    val preview = remember(book, draft) { book?.let(draft::preview) }
    val canSplit = book != null && book.loans.size >= 2 && !state.loadFailed
    val density = LocalDensity.current
    val height = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val ime = WindowInsets.ime.getBottom(density)
    val compact = height < 520.dp || density.fontScale >= 1.4f
    val scroll = rememberLazyListState()
    val result = state.result
    RouteBackHandler(state.saving || result != null) {}
    LaunchedEffect(active, result) {
        if (active && result != null) onDone(result == AllocationResult.SAVED)
    }
    LaunchedEffect(state.changed, state.saveFailed) {
        if (state.changed || state.saveFailed) scroll.animateScrollToItem(0)
    }
    BubbleScaffold(
        hostInsets = insets,
        topBar = {
            BubbleTopBar(stringResource(R.string.allocation_title), planClick(PlanAction.BACK, onBack), insets,
                Modifier.planExposure(PlanAction.BACK, !state.saving), backEnabled = !state.saving, subtitle = book?.name)
        },
        bottomAction = {
            if (canSplit && !compact && preview != null) {
                Column(Modifier.background(bubbleColors().background).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    AllocationFooter(state, preview, book.currency, showButton = ime == 0, vm::save)
                }
            }
        },
    ) { padding ->
        LazyColumn(
            state = scroll,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().testTag("allocationList"),
        ) {
            if (state.loadFailed) {
                item {
                    PlanHint(stringResource(R.string.debt_history_refresh_failed), error = true)
                    BubbleOutlinedButton(planClick(PlanAction.RETRY, vm::refresh), Modifier.planExposure(PlanAction.RETRY)) {
                        Text(stringResource(R.string.history_retry))
                    }
                }
            } else if (state.loading && book == null) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (!canSplit || preview == null) {
                item { PlanHint(stringResource(R.string.allocation_unavailable)) }
            } else {
                item(key = "received") {
                    if (state.changed || state.saveFailed) {
                        PlanHint(stringResource(if (state.changed) R.string.allocation_changed else R.string.repayment_save_failed),
                            Modifier.padding(bottom = 12.dp), error = true)
                    }
                    BubbleGroup {
                        AmountField(stringResource(R.string.allocation_total), draft.total, book.currency, state.enabled,
                            if (draft.total.isNotEmpty() && preview.total == null) stringResource(R.string.repayment_invalid) else null,
                            "allocationTotal", vm::total)
                    }
                    PlanHint(stringResource(R.string.allocation_tip), Modifier.padding(start = 4.dp, top = 10.dp))
                }
                items(book.loans, key = { it.id }) { loan ->
                    AllocationLine(loan, book.currency, draft.selected[loan.id], preview.parts[loan.id], state.enabled) {
                        vm.part(loan.id, it)
                    }
                }
                item(key = "outstanding") {
                    if (preview.withinBalances) {
                        AmountLine(stringResource(R.string.allocation_overall), preview.outstanding, book.currency)
                    }
                }
                if (compact) item(key = "confirm") {
                    AllocationFooter(state, preview, book.currency, showButton = true, vm::save)
                }
            }
        }
    }
}

@Composable
private fun AllocationLine(
    loan: Receivable,
    currency: String,
    text: String?,
    paid: BigDecimal?,
    enabled: Boolean,
    change: (String?) -> Unit,
) {
    val selected = text != null
    val action = if (selected) PlanAction.DESELECT_LOAN else PlanAction.SELECT_LOAN
    val full = DecimalInput.format(loan.remaining)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun select(amount: String?) {
        focus.clearFocus()
        keyboard?.hide()
        change(amount)
    }
    val toggle = planClick(action) { select(if (selected) null else full) }
    val colors = bubbleColors()
    BubbleGroup {
        Row(
            Modifier.fillMaxWidth().testTag("allocationLoan-" + loan.id).planExposure(action, enabled)
                .toggleable(selected, enabled, Role.Checkbox) { toggle() }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = selected, onCheckedChange = null, enabled = enabled,
                colors = CheckboxDefaults.colors(checkedColor = colors.action, checkmarkColor = colors.onAction))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                loan.note?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                PlanHint(regionalDate(loan.day))
                AmountLine(stringResource(R.string.allocation_before), loan.remaining, currency)
            }
        }
        AnimatedVisibility(selected, enter = fadeIn() + scaleIn(initialScale = .98f),
            exit = fadeOut() + scaleOut(targetScale = .98f)) {
            val over = paid != null && paid > loan.remaining
            Column {
                HorizontalDivider(color = colors.border)
                AmountField(stringResource(R.string.repayment_amount), text.orEmpty(), currency, enabled && selected,
                    when {
                        over -> stringResource(R.string.allocation_exceeds)
                        paid == null && !text.isNullOrEmpty() -> stringResource(R.string.repayment_invalid)
                        else -> null
                    }, "allocationPart-" + loan.id, change)
                Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp)) {
                    if (paid != null && !over) {
                        AmountLine(stringResource(R.string.allocation_after), loan.remaining - paid, currency,
                            Modifier.testTag("allocationAfter-" + loan.id))
                    }
                    if (paid == null || paid.compareTo(loan.remaining) != 0) {
                        BubbleOutlinedButton(planClick(PlanAction.FULL_PAYMENT) { select(full) },
                            Modifier.padding(top = 8.dp).testTag("allocationFull-" + loan.id)
                                .planExposure(PlanAction.FULL_PAYMENT, enabled && selected),
                            enabled = enabled && selected) { Text(stringResource(R.string.repayment_full)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AmountField(
    label: String,
    value: String,
    currency: String,
    enabled: Boolean,
    error: String?,
    tag: String,
    onChange: (String) -> Unit,
) {
    val field = remember { TextFieldState(value) }
    LaunchedEffect(value) {
        if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
    }
    BubbleTextFieldRow(Icons.Outlined.Payments, label, field, "0", enabled, error,
        accepts = { it.firstOrNull() !in listOf('+', '-') && DecimalInput.isEditable(it, currency, value) },
        onChange = onChange, modifier = Modifier.testTag(tag),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        trailing = { Text(currency) })
}

@Composable
private fun AmountLine(label: String, amount: BigDecimal, currency: String, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        AnimatedAmount(amount, amount.financeMoney(currency), style = MaterialTheme.typography.titleMedium.bubbleAmount())
    }
}

@Composable
private fun AllocationFooter(
    state: AllocationState,
    preview: AllocationPreview,
    currency: String,
    showButton: Boolean,
    onSave: () -> Unit,
) {
    val colors = bubbleColors()
    val difference = preview.difference
    val canSave = state.enabled && preview.matches
    Column(Modifier.fillMaxWidth().testTag("allocationProgress"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            !preview.withinBalances -> PlanHint(stringResource(R.string.allocation_check), error = true)
            difference == null -> PlanHint(stringResource(
                if (preview.parts.isEmpty()) R.string.allocation_total else R.string.repayment_invalid))
            difference.signum() > 0 -> AmountLine(stringResource(R.string.allocation_left), difference, currency)
            difference.signum() < 0 -> CompositionLocalProvider(LocalContentColor provides colors.danger) {
                AmountLine(stringResource(R.string.allocation_excess), difference.abs(), currency)
            }
            else -> AmountLine(stringResource(R.string.allocation_match), requireNotNull(preview.total), currency)
        }
        if (showButton) {
            BubbleButton(planClick(PlanAction.SAVE_ALLOCATION, onSave),
                Modifier.fillMaxWidth().testTag("saveAllocation").planExposure(PlanAction.SAVE_ALLOCATION, canSave),
                enabled = canSave) {
                Text(if (canSave && preview.parts.size > 1) {
                    stringResource(R.string.allocation_record_many, preview.parts.size)
                } else stringResource(R.string.allocation_confirm))
            }
        }
    }
}
