package com.breckneck.debtbook.debt.checks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.copySensitiveText
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.PersonAvatar
import com.breckneck.debtbook.debt.details.RepaymentEntrySheet
import com.breckneck.debtbook.debt.details.RepaymentError
import com.breckneck.debtbook.debt.details.originalDebtLabel
import com.breckneck.debtbook.debt.details.repaymentValidationError
import com.breckneck.debtbook.finance.FinanceDatePicker
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.model.DatedLoan
import com.breckneck.deptbook.domain.model.LoanFollowUp
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.UUID

@Composable
internal fun LoanChecksScreen(
    vm: LoanChecksViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    changeCurrency: (String, List<String>) -> Unit,
    openLoan: (DatedLoan) -> Unit,
    onRecordSaved: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val code by vm.currency.collectAsState()
    var scheduling by rememberSaveable(state.revision) { mutableStateOf<Int?>(null) }
    var payment by rememberSaveable { mutableStateOf<Int?>(null) }
    var drafting by rememberSaveable { mutableStateOf<Int?>(null) }
    val data = state.data
    val visible = remember(data, code) { data?.loans.orEmpty().filter { it.debt.person.currency == code } }
    val schedule: (Int) -> Unit = { vm.clearError(); scheduling = it }
    val draft: (Int) -> Unit = { drafting = it }
    val pay: (Int) -> Unit = { vm.clearError(); payment = it }

    LedgerScreen(stringResource(R.string.loan_checks), insets, onBack, state, vm::refresh) { list ->
        if (!state.unrestricted) {
            item {
                SubscriptionNote(R.string.checks_locked,
                    source = if (vm.fromOverview) PlusPlace.OVERVIEW else PlusPlace.CHECKS)
            }
            return@LedgerScreen
        }
        val (later, now) = visible.partition { row -> row.checkDay?.let { it > list.today } == true }
        item {
            val codes = (listOf(code) + list.loans.map { it.debt.person.currency }).distinct()
            PlanCurrency(regionalDate(list.today), code) { changeCurrency(code, codes) }
            if (state.changeFailed && payment == null) {
                PlanHint(stringResource(R.string.history_change_failed), error = true)
            }
            BubbleSectionTitle(stringResource(R.string.checks_today), Modifier.padding(bottom = 8.dp))
            if (now.size > 1) {
                val total = now.sumOf { it.debt.loan.remaining }
                PlanHint(stringResource(R.string.checks_total, now.size, total.financeMoney(code)),
                    Modifier.padding(bottom = 10.dp))
            }
            if (now.isEmpty()) {
                PlanHint(stringResource(if (later.isEmpty()) R.string.checks_empty else R.string.checks_none_now))
            }
        }
        checkRows(now, state.saving, openLoan, schedule, pay, draft)
        if (later.isNotEmpty()) {
            item { BubbleSectionTitle(stringResource(R.string.checks_later), Modifier.padding(vertical = 8.dp)) }
            checkRows(later, state.saving, openLoan, schedule, pay, draft) { vm.schedule(it, null) }
        }
        item { PlanHint(stringResource(R.string.checks_explain), Modifier.padding(top = 10.dp)) }
    }
    if (data == null || !state.unrestricted) return
    val draftLoan = visible.find { it.debt.id == drafting }?.debt
    if (draftLoan != null) PlanTracking(PlanScreen.CHECK_MESSAGE) {
        CheckMessage(draftLoan) { drafting = null }
    }
    scheduling?.let { id ->
        val tomorrow = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(data.today) + 86_400_000L)
        val initial = visible.find { it.debt.id == id }?.checkDay?.takeIf { it > data.today } ?: tomorrow
        PlanTracking(PlanScreen.CALENDAR, PlusPlace.CHECKS) {
            val events = LocalPlanEvents.current
            FinanceDatePicker(
                initial, allowed = tomorrow.."2100-12-31", onSelect = { day ->
                    events?.press(PlanAction.CONFIRM_DATE)
                    scheduling = null
                    vm.schedule(id, day)
                },
                onDismiss = { scheduling = null },
            )
        }

    }
    payment?.let { id ->
        // Keep the original amount visible until the sheet has slid out, even after full repayment.
        val debt = remember(id) { visible.find { it.debt.id == id }?.debt }
        if (debt != null) PlanTracking(PlanScreen.CHECK_PAYMENT) {
            PaymentSheet(vm, state, debt) { recorded ->
                payment = null
                if (recorded) onRecordSaved()
            }
        }
    }
}

private fun LazyListScope.checkRows(
    rows: List<LoanFollowUp>,
    busy: Boolean,
    open: (DatedLoan) -> Unit,
    schedule: (Int) -> Unit,
    pay: (Int) -> Unit,
    draft: (Int) -> Unit,
    today: ((Int) -> Unit)? = null,
) {
    items(rows, key = { it.debt.id }) { row ->
        LoanCheckCard(row, busy, open, schedule, pay, draft, today, Modifier.animateItem().padding(bottom = 10.dp))
    }
}

@Composable
internal fun LoanCheckCard(
    row: LoanFollowUp,
    busy: Boolean,
    open: (DatedLoan) -> Unit,
    schedule: (Int) -> Unit,
    pay: (Int) -> Unit,
    draft: (Int) -> Unit,
    today: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val debt = row.debt
    val person = debt.person
    val colors = bubbleColors()
    BubbleGroup(modifier) {
        BubbleListRow(
            Modifier.planExposure(PlanAction.OPEN_LOAN, !busy).clickable(enabled = !busy, role = Role.Button,
                onClick = planClick(PlanAction.OPEN_LOAN) { open(debt) }).padding(14.dp),
            leading = { PersonAvatar(person.id, person.name, person.photo) },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
        ) {
            Text(person.name, style = MaterialTheme.typography.titleMedium)
            Text(debt.loan.remaining.financeMoney(person.currency), style = MaterialTheme.typography.titleLarge.bubbleAmount())
            debt.loan.original.info?.takeIf(String::isNotBlank)?.let { Text(it) }
            PlanHint(stringResource(R.string.due_date, regionalDate(debt.dueDay)))
            row.checkDay?.let { Text(stringResource(R.string.checks_date, regionalDate(it)), color = colors.action) }
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BubbleButton(planClick(PlanAction.RECORD_PAYMENT) { pay(debt.id) },
                Modifier.planExposure(PlanAction.RECORD_PAYMENT, !busy), enabled = !busy) {
                Text(stringResource(R.string.debt_repay))
            }
            BubbleOutlinedButton(planClick(PlanAction.POSTPONE) { schedule(debt.id) },
                Modifier.planExposure(PlanAction.POSTPONE, !busy), enabled = !busy) {
                Text(stringResource(R.string.checks_schedule))
            }
            TextButton(planClick(PlanAction.DRAFT) { draft(debt.id) },
                Modifier.planExposure(PlanAction.DRAFT, !busy), enabled = !busy) {
                Text(stringResource(R.string.checks_draft), color = colors.action)
            }
            if (today != null) {
                TextButton(planClick(PlanAction.RETURN_TODAY) { today(debt.id) },
                    Modifier.planExposure(PlanAction.RETURN_TODAY, !busy), enabled = !busy) {
                    Text(stringResource(R.string.checks_now))
                }
            }
        }
    }
}

@Composable
private fun PaymentSheet(
    vm: LoanChecksViewModel,
    state: LedgerState<FollowUps>,
    debt: DatedLoan,
    dismiss: (Boolean) -> Unit,
) {
    val code = debt.person.currency
    val request = rememberSaveable { UUID.randomUUID().toString() }
    val recorded = state.data?.recordedRequest == request
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<RepaymentError?>(null) }
    val remaining = debt.loan.remaining
    val context = LocalContext.current
    RepaymentEntrySheet(
        currency = code,
        amount = text,
        remaining = remaining,
        originalDebtLabel = "${debt.person.name} · ${context.originalDebtLabel(debt.loan.original, code)}",
        error = if (state.changeFailed) RepaymentError.SAVE_FAILED else error,
        busy = state.saving,
        saved = recorded,
        onAmountChange = { vm.clearError(); error = null; text = it },
        onSave = planClick(PlanAction.SAVE_PAYMENT) {
            val amount = DecimalInput.parse(text, code, previous = remaining)
            error = repaymentValidationError(amount, remaining)
            if (error == null && amount != null) vm.record(debt, amount, request)
        },
        onDismiss = { dismiss(recorded) },
    )
}

@Composable
private fun CheckMessage(debt: DatedLoan, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Keep private names, notes, phone numbers and internal follow-up dates off the clipboard.
    val draft = stringResource(R.string.checks_template,
        debt.loan.remaining.financeMoney(debt.person.currency), regionalDate(debt.dueDay))
    BubbleBottomSheet(onDismiss) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.checks_draft), planClick(PlanAction.CLOSE, close), enabled = enabled)
        BubbleGroup { Text(draft, Modifier.fillMaxWidth().padding(16.dp)) }
        PlanHint(stringResource(R.string.checks_copy_hint))
        BubbleButton(
            planClick(PlanAction.COPY_DRAFT) {
                context.copySensitiveText(R.string.checks_draft, draft, R.string.checks_copied)
                close()
            },
            Modifier.fillMaxWidth().planExposure(PlanAction.COPY_DRAFT, enabled), enabled = enabled,
        ) { Text(stringResource(R.string.checks_copy)) }
    }
}
