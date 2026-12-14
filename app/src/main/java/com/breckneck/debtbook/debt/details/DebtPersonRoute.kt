package com.breckneck.debtbook.debt.details

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.Intent.*
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.toRoute
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.DEBT_PERSON_RESULT
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.Destination
import com.breckneck.debtbook.core.navigation.EditDebtPerson
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.ConfirmationBottomSheet
import com.breckneck.debtbook.debt.reminders.DebtDateSheet
import com.breckneck.debtbook.debt.statement.balanceLabel
import com.breckneck.debtbook.debt.statement.openingAdjustmentLabel
import com.breckneck.debtbook.debt.statement.statementDescription
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.CardStatement
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.usecase.Debt.DebtWorkbookRow
import com.breckneck.deptbook.domain.usecase.Debt.ExportDebtDataInExcelUseCase
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DebtSheet { ACTIONS, DUE, REMOVE }
private enum class PersonSheet { DELETE, SHARE, STATEMENT }

internal const val CREATED_DEBT_ID = "createdDebtId"

@Composable
internal fun Destination.DebtPersonRoute(insets: PaddingValues, activity: MainActivity) {
    val vm = hiltViewModel<DebtDetailsViewModel, DebtDetailsViewModel.Factory>(entry) {
        it.create(entry.toRoute(), entry.savedStateHandle.get<Int>(CREATED_DEBT_ID) ?: -1)
    }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val deleted by vm.humanDeleted.observeAsState(false)
    val failed by vm.operationFailed.observeAsState(false)
    val journalDraft by vm.journalDraft.observeAsState()
    val repaymentDebtId by vm.repaymentDebtId.observeAsState()
    val snackbar = remember { SnackbarHostState() }
    val toRestore by vm.repaymentToRestore.observeAsState()
    val removedMessage = stringResource(R.string.repayment_deleted)
    val restoreLabel = stringResource(R.string.repayment_undo)
    val active = LocalRouteActive.current
    LaunchedEffect(active, toRestore) {
        val debtId = toRestore ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        val result = snackbar.showSnackbar(removedMessage, restoreLabel, duration = SnackbarDuration.Short)
        vm.finishRepaymentUndo(debtId, restore = result == SnackbarResult.ActionPerformed)
    }
    val settledRequest by vm.settledRepaymentRequest.observeAsState()
    val history by vm.history.observeAsState()
    val settledRepayment = settledRequest?.let { request -> history?.firstOrNull { it.operationId == request } }
    val settledMessage = stringResource(R.string.repayment_settled_confirmation)
    val revealLabel = stringResource(R.string.repayment_reveal)
    LaunchedEffect(active, settledRepayment?.id) {
        if (settledRepayment == null) return@LaunchedEffect
        if (!active) {
            vm.finishSettledRepayment(settledRepayment, reveal = false)
            return@LaunchedEffect
        }
        snapshotFlow { repaymentDebtId }.first { it == null }
        val result = snackbar.showSnackbar(settledMessage, revealLabel, duration = SnackbarDuration.Long)
        vm.finishSettledRepayment(settledRepayment, reveal = result == SnackbarResult.ActionPerformed)
    }
    LaunchedEffect(active, deleted) {
        if (active && deleted) {
            activity.startClickVibration()
            back()
        }
    }
    LaunchedEffect(failed) {
        if (failed) {
            Toast.makeText(activity, R.string.history_change_failed, Toast.LENGTH_LONG).show()
            vm.dismissOperationError()
        }
    }
    WhileResumed {
        val changed = entry.savedStateHandle.remove<Int>(DEBT_PERSON_RESULT)
        if (changed == null) vm.onResume()
        else {
            if (changed != 0) vm.showAddedDebt(changed > 0)
            vm.retry()
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = vm.retry()
        }
        ContextCompat.registerReceiver(activity, receiver, IntentFilter().apply {
            addAction(ACTION_DATE_CHANGED)
            addAction(ACTION_TIMEZONE_CHANGED)
            addAction(ACTION_TIME_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            vm.repaymentFeedback.collect { event ->
                val feedback = when (event) {
                    RepaymentFeedback.SETTLED -> HapticFeedbackConstantsCompat.CONFIRM
                    RepaymentFeedback.OVER_LIMIT -> HapticFeedbackConstantsCompat.REJECT
                }
                ViewCompat.performHapticFeedback(view, feedback)
            }
        } finally {
            activity.unregisterReceiver(receiver)
        }
    }

    WhileResumed {
        vm.usefulActionSaved.collect { save ->
            if (save == DebtSave.FINAL_REPAYMENT) {
                // Give the repayment shortcut time on the person's card before showing an interstitial.
                activity.onRecordSaved(entry)
            } else {
                activity.onRecordSaved(entry) {
                    snapshotFlow { journalDraft == null && repaymentDebtId == null }.first { it }
                }
            }
        }
    }

    var initialSheet by rememberSaveable { mutableStateOf(DebtSheet.ACTIONS) }
    var personSheet by rememberSaveable { mutableStateOf<PersonSheet?>(null) }
    var includeSettled by rememberSaveable { mutableStateOf(false) }
    var includeJournal by rememberSaveable { mutableStateOf(false) }
    DebtDetailsScreen(
        vm, insets, onBack = ::back, reportPlacement = reportPlacement,
        onAdd = { id, currency, name ->
            openFromUser(DebtForm(idHuman = id, currency = currency, name = name), activity)
        },
        editPerson = { vm.humanId?.let { openFromUser(EditDebtPerson(it), activity) } },
        delete = { personSheet = PersonSheet.DELETE },
        share = {
            includeSettled = false
            includeJournal = vm.journal.value?.entries?.isNotEmpty() == true
            personSheet = PersonSheet.SHARE
        },
        onRecord = { id -> initialSheet = DebtSheet.ACTIONS; vm.selectDebtAction(id) },
        onDue = { id -> initialSheet = DebtSheet.DUE; vm.selectDebtAction(id) },
        snackbar = snackbar,
    )
    JournalEntrySheet(vm)
    DebtSheets(vm, initialSheet, resetSheet = { initialSheet = DebtSheet.ACTIONS }) { debt, currency, name, hasRepayments, canRemind ->
        val pending = canRemind && debt.reminderMinute != null && !debt.reminderDelivered &&
            debt.dueDay?.let(DebtReminderPolicy::canSchedule) == true
        openFromUser(DebtForm(
            idHuman = debt.idHuman, idDebt = debt.id, currency = currency, name = name,
            date = debt.date, sum = debt.sum.toPlainString(), info = debt.info,
            dueDayOnEdit = debt.dueDay, remindOnEdit = pending,
            minuteOnEdit = debt.reminderMinute ?: -1, hasRepayments = hasRepayments, canRemind = canRemind,
        ), activity)
    }
    val closePersonSheet = { personSheet = null }
    val statement = if (personSheet == PersonSheet.SHARE || personSheet == PersonSheet.STATEMENT) {
        val journal by vm.journal.observeAsState()
        val mode by vm.cardMode.observeAsState()
        val order by vm.debtOrder.observeAsState()
        remember(journal, mode, order, includeSettled, includeJournal) {
            if (mode == CardMode.JOURNAL) journal?.statement(includeSettled = true, includeJournal = true)
            else journal?.statement(includeSettled, includeJournal, order)
        }
    } else null
    when (personSheet) {
        PersonSheet.DELETE -> {
            val name by vm.humanName.observeAsState()
            ConfirmationBottomSheet(
                title = name?.takeIf(String::isNotBlank)?.let { stringResource(R.string.person_delete_title, it) }
                    ?: stringResource(R.string.person_delete_action),
                message = stringResource(R.string.person_delete_message),
                confirmText = stringResource(R.string.delete),
                dismissText = stringResource(R.string.cancel),
                onConfirm = { closePersonSheet(); vm.deleteHuman() },
                onDismiss = closePersonSheet,
                modifier = Modifier.testTag("personDeleteSheet"),
            )
        }
        PersonSheet.SHARE -> DebtShareSheet(
            vm, includeSettled, includeJournal, { includeSettled = it }, { includeJournal = it },
            closePersonSheet, { personSheet = PersonSheet.STATEMENT },
        ) {
            if (statement != null) {
                closePersonSheet()
                scope.shareExcel(activity, statement, vm.humanName.value.orEmpty(), vm.humanCurrency.orEmpty())
            }
        }
        PersonSheet.STATEMENT -> DebtStatementSheet(
            vm, statement, includeSettled, includeJournal, { includeSettled = it }, { includeJournal = it }, closePersonSheet,
        ) { name, text ->
            val send = Intent(ACTION_SEND).setType("text/plain")
                .putExtra(EXTRA_SUBJECT, name)
                .putExtra(EXTRA_TEXT, text)
            closePersonSheet()
            activity.startActivity(createChooser(send, name))
        }
        null -> Unit
    }
}

@Composable
private fun DebtSheets(
    vm: DebtDetailsViewModel,
    initialSheet: DebtSheet,
    resetSheet: () -> Unit,
    onEdit: (DebtDomain, String, String, Boolean, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val repaymentId by vm.repaymentDebtId.observeAsState()
    val debtId by vm.debtActionId.observeAsState()
    val history by vm.history.observeAsState()
    val selected = repaymentId ?: debtId
    val debt = history?.firstOrNull { it.id == selected }
    if (debt != null && repaymentId != null) {
        val original = debt.repaymentOfId?.let(vm::originalDebt) ?: debt
        RepaymentSheet(vm, debt, original)
    } else if (debt != null) key(debt.id) {
        var sheet by rememberSaveable { mutableStateOf(initialSheet) }
        val rest = vm.remaining(debt)
        val currency = vm.humanCurrency.orEmpty()
        val hasRepayments = vm.hasRepayments(debt.id)
        val original = debt.repaymentOfId?.let(vm::originalDebt)
        val earlyEntry = debt.repaymentOfId == null && vm.originalDebt(debt.id) == null
        val close = { resetSheet(); vm.selectDebtAction(null) }
        val dueEditable = earlyEntry || rest.signum() > 0
        when (if (sheet == DebtSheet.DUE && !dueEditable) DebtSheet.ACTIONS else sheet) {
            DebtSheet.ACTIONS -> DebtActionsSheet(
                debt, original, currency, rest, hasRepayments, earlyEntry,
                onDismiss = close,
                onRepay = { close(); vm.openRepayment(debt) },
                onDue = { sheet = DebtSheet.DUE },
                onEdit = {
                    close()
                    if (debt.repaymentOfId != null) vm.editRepayment(debt)
                    else onEdit(debt, currency, vm.humanName.value.orEmpty(), hasRepayments, dueEditable)
                },
                onRemove = { sheet = DebtSheet.REMOVE }
            )
            DebtSheet.DUE -> DebtDateSheet(
                title = stringResource(R.string.due_settings), debtId = debt.id, initialDay = debt.dueDay,
                minDay = LedgerDate.canonical(debt.date), clearable = true,
                initialMinute = debt.reminderMinute ?: DebtReminderPolicy.DEFAULT_MINUTE,
                initialReminder = (debt.reminderMinute != null && !debt.reminderDelivered).takeIf { rest.signum() > 0 },
                onDismiss = close
            ) { day, minute ->
                val pendingMinute = debt.reminderMinute.takeUnless { debt.reminderDelivered || rest.signum() <= 0 ||
                    debt.dueDay.orEmpty() < LedgerDate.today() }
                if (day != debt.dueDay || minute != pendingMinute) vm.saveDue(debt.id, day, minute)
            }
            DebtSheet.REMOVE -> {
                val repayment = debt.repaymentOfId != null
                val action = stringResource(if (repayment) R.string.repayment_delete else R.string.delete)
                ConfirmationBottomSheet(
                    title = action,
                    message = if (repayment) listOfNotNull(
                        "${MoneyDisplay.formatExact(debt.sum.abs(), currency)} $currency · ${regionalDate(debt.date)}",
                        original?.let { context.originalDebtLabel(it, currency) },
                        original?.info?.trim()?.takeIf(String::isNotEmpty),
                        stringResource(R.string.repayment_delete_confirm),
                    ).joinToString("\n")
                    else stringResource(when {
                        earlyEntry -> R.string.journal_entry_delete_question
                        hasRepayments -> R.string.debt_delete_with_repayments_question
                        else -> R.string.debt_delete_question
                    }),
                    confirmText = action,
                    dismissText = stringResource(R.string.cancel),
                    onConfirm = { close(); vm.deleteDebt(debt) },
                    onDismiss = { sheet = DebtSheet.ACTIONS }
                )
            }
        }
    }
}


private fun CoroutineScope.shareExcel(
    context: Context,
    statement: CardStatement,
    humanName: String,
    currency: String,
) {
    val dateLocale = context.regionalDateLocale()
    val resources = context.resources
    val rows = buildList {
        val adjustment = statement.openingAdjustment
        if (adjustment.signum() != 0) {
            add(DebtWorkbookRow(null, adjustment, resources.openingAdjustmentLabel(adjustment, currency)))
        }
        for (row in statement.movements) {
            val description = row.statementDescription(resources, currency, dateLocale).joinToString(" · ")
            add(DebtWorkbookRow(row.day, row.effectiveAmount, description))
        }
    }
    val summary = statement.balanceLabel(resources, currency)
    val titles = listOf(context.getString(R.string.date), "${context.getString(R.string.sum)} ($currency)", context.getString(R.string.comment))
    launch(Dispatchers.Main.immediate) {
        try {
            val uri = withContext(Dispatchers.IO) {
                context.writeDebtWorkbook(humanName) { output ->
                    ExportDebtDataInExcelUseCase().write(
                        rows, humanName, currency, titles, context.debtWorkbookDateFormat(), output, summary,
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= 29) Toast.makeText(context, R.string.excel_folder_toast_hint, Toast.LENGTH_SHORT).show()
            val send = Intent(ACTION_SEND).setType(EXCEL_MIME).putExtra(EXTRA_STREAM, uri)
                .addFlags(FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(createChooser(send, humanName))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.e("DebtPersonRoute", "Could not export debt history", failure)
            Toast.makeText(context, R.string.error, Toast.LENGTH_LONG).show()
        }
    }
}
