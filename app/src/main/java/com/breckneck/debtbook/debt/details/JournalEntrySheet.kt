package com.breckneck.debtbook.debt.details

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleAmountField
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleDirectionTabs
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.components.LocalFullHeightSheet
import com.breckneck.debtbook.core.ui.components.ConfirmationBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleTextFieldRow
import com.breckneck.debtbook.core.ui.components.DebtBookBottomSheet
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.DebtDateSheet
import com.breckneck.deptbook.domain.util.LedgerDate

@Composable
internal fun JournalEntrySheet(vm: DebtDetailsViewModel) {
    val draft by vm.journalDraft.observeAsState()
    val journal by vm.journal.observeAsState()
    val current = draft ?: return
    if (journal == null) return
    key(current.requestId) { JournalEntryForm(vm, current) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalEntryForm(vm: DebtDetailsViewModel, draft: JournalDraft) {
    val colors = bubbleColors()
    val busy by vm.isDeleting.observeAsState(false)
    val error by vm.journalError.observeAsState()
    val amount = rememberTextFieldState(draft.amount)
    val comment = rememberTextFieldState(draft.comment)
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val amountError = if (error == JournalSaveError.AMOUNT) stringResource(R.string.repayment_invalid) else null
    val title = stringResource(if (draft.id == 0) R.string.journal_new_entry else R.string.journal_edit_entry)
    val amountFill by animateColorAsState(
        if (draft.positive) colors.mint else colors.outgoingContainer, tween(200), label = "Journal amount background",
    )
    val amountInk by animateColorAsState(
        if (draft.positive) colors.onMint else colors.outgoingOnPaper, tween(200), label = "Journal amount color",
    )
    DebtBookBottomSheet(
        onDismiss = vm::closeJournalDraft,
        modifier = Modifier.testTag("journalEntrySheet"),
        gesturesEnabled = !busy, containerColor = colors.background, contentColor = colors.ink,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !busy, shouldDismissOnClickOutside = !busy),
    ) {
        val focus = LocalFocusManager.current
        val doubleTapTimeout = LocalViewConfiguration.current.doubleTapTimeoutMillis
        Column(
            Modifier.fillMaxWidth().padding(16.dp).semantics { testTagsAsResourceId = true },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BubbleSheetHeader(title, vm::closeJournalDraft, enabled = !busy)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState(), enabled = LocalFullHeightSheet.current),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BubbleDirectionTabs(
                    listOf(true, false), draft.positive,
                    if (draft.positive) colors.action else colors.outgoingContainer,
                    !busy, { positive -> vm.updateJournalDraft { it.copy(positive = positive) } },
                    tabModifier = { positive -> Modifier.testTag(if (positive) "journalPlus" else "journalMinus") },
                ) { positive, active ->
                    val ink by animateColorAsState(
                        when {
                            !active -> colors.ink
                            positive -> colors.onAction
                            else -> colors.outgoingOnPaper
                        },
                        tween(200), label = "Journal tab color",
                    )
                    Text(stringResource(if (positive) R.string.journal_plus else R.string.journal_minus),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, color = ink)
                }
                BubbleAmountField(
                    amount, vm.humanCurrency.orEmpty(), { text -> vm.updateJournalDraft { it.copy(amount = text) } },
                    Modifier.testTag("journalAmount"), acceptEdits = !busy, errorMessage = amountError,
                    containerColor = amountFill, contentColor = amountInk,
                    allowSign = false,
                )
                if (amountError != null) Text(amountError, color = colors.danger, style = MaterialTheme.typography.bodySmall)
                BubbleGroup {
                    BubbleTextFieldRow(
                        Icons.AutoMirrored.Outlined.Notes, stringResource(R.string.comment), comment,
                        stringResource(R.string.journal_optional_comment), !busy, null,
                        accepts = { !busy }, onChange = { text -> vm.updateJournalDraft { it.copy(comment = text) } },
                        modifier = Modifier.testTag("journalComment"),
                    )
                    HorizontalDivider(color = colors.border)
                    BubbleFieldRow(
                        Icons.Outlined.DateRange, stringResource(R.string.journal_entry_date),
                        Modifier.clickable(enabled = !busy, role = Role.Button) {
                            focus.clearFocus()
                            pickingDay = true
                        }.testTag("journalDate"),
                    ) { Text(regionalDate(draft.day)) }
                }
                if (draft.id != 0) {
                    BubbleOutlinedButton(
                        onClick = {
                            focus.clearFocus()
                            confirmingDelete = true
                        },
                        modifier = Modifier.fillMaxWidth().testTag("journalDelete"),
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.delete), color = colors.danger)
                    }
                }
            }
            if (error == JournalSaveError.FAILED) {
                Text(stringResource(R.string.history_change_failed), color = colors.danger, style = MaterialTheme.typography.bodySmall)
            }
            BubbleButton(
                { vm.saveJournalDraft(amount.text.toString(), comment.text.toString(), doubleTapTimeout) },
                Modifier.fillMaxWidth().testTag("journalSave"), enabled = !busy,
            ) {
                Text(stringResource(R.string.journal_save_entry))
            }
        }
    }
    if (confirmingDelete) {
        ConfirmationBottomSheet(
            modifier = Modifier.testTag("journalDeleteConfirmation"),
            title = stringResource(R.string.journal_entry),
            message = stringResource(R.string.journal_entry_delete_question),
            confirmText = stringResource(R.string.delete),
            dismissText = stringResource(R.string.cancel),
            enabled = !busy,
            onConfirm = {
                confirmingDelete = false
                vm.deleteJournalEntry()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
    if (pickingDay) {
        DebtDateSheet(
            title = stringResource(R.string.journal_entry_date), initialDay = LedgerDate.canonical(draft.day),
            confirmText = stringResource(R.string.due_apply), onDismiss = { pickingDay = false },
        ) { day, _ -> day?.let { selected -> vm.updateJournalDraft { it.copy(day = selected) } } }
    }
}
