package com.breckneck.debtbook.finance.orders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.tools.BookEntrySheet
import com.breckneck.debtbook.finance.tools.bookEntries
import com.breckneck.deptbook.domain.model.BookEntry
import com.breckneck.deptbook.domain.model.OrderReport
import com.breckneck.deptbook.domain.model.WorkOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun WorkOrdersScreen(
    vm: WorkOrdersViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    chooseCurrency: (String) -> Unit,
    open: (Int, String) -> Unit,
    edit: (BookEntry, FinanceEntryAction) -> Unit,
) {
    val state by vm.state.collectAsState()
    val code by vm.currency.collectAsState()
    if (vm.orderId > 0) {
        OrderDetails(vm, state, insets, onBack, edit)
        return
    }
    var creating by rememberSaveable { mutableStateOf(false) }
    val active = LocalRouteActive.current
    LaunchedEffect(state.revision, active, creating) {
        if (active && !creating && state.revision > 0) vm.takeCreated()?.let { open(it, code) }
    }
    LedgerScreen(stringResource(R.string.orders_title), insets, onBack, state, vm::refresh) { data ->
        item {
            val trial = data.reports.isEmpty()
            if (trial || state.subscribed) {
                PlanCurrency(stringResource(R.string.orders_explain), code) { chooseCurrency(code) }
                BubbleButton(
                    { vm.clearError(); creating = true }, Modifier.fillMaxWidth(), enabled = !state.saving,
                ) { Text(stringResource(R.string.orders_new)) }
                if (trial && !state.subscribed) {
                    PlanHint(stringResource(R.string.orders_trial), Modifier.padding(top = 10.dp))
                }
            } else {
                SubscriptionNote(R.string.orders_more)
            }
            Spacer(Modifier.height(14.dp))
        }
        itemsIndexed(data.reports, key = { _, row -> row.order.id }) { index, report ->
            BubbleGroupedRow(index, data.reports.size, Modifier.animateItem()) { OrderRow(report) { open(report.order.id, report.order.currency) } }
        }
    }
    if (creating && state.data != null) {
        NameSheet(null, code, state, vm::saveName) { creating = false }
    }
}

@Composable
private fun OrderRow(report: OrderReport, open: () -> Unit) {
    val colors = bubbleColors()
    val code = report.order.currency
    BubbleListRow(
        Modifier.clickable(role = Role.Button, onClick = open).padding(14.dp),
        leading = { Icon(Icons.Outlined.WorkOutline, null, tint = colors.muted) },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
    ) {
        Text("${report.order.name} · $code", fontWeight = FontWeight.SemiBold)
        Text(
            report.difference.financeMoney(code),
            style = MaterialTheme.typography.titleLarge,
            color = if (report.difference.signum() < 0) colors.danger else colors.action,
        )
        PlanHint(stringResource(R.string.order_net))
    }
}

@Composable
private fun NameSheet(
    order: WorkOrder?,
    currency: String,
    state: LedgerState<OrderBook>,
    save: (String) -> Unit,
    dismiss: () -> Unit,
) {
    val name = rememberTextFieldState(order?.name.orEmpty())
    BubbleBottomSheet(dismiss, dismissEnabled = !state.saving, hideRequested = state.savedSinceOpen()) { enabled, close ->
        val focus = LocalFocusManager.current
        val title = stringResource(if (order == null) R.string.orders_new else R.string.order_rename)
        BubbleSheetHeader("$title · $currency", close, enabled = enabled)
        BubbleGroup {
            BubbleTextFieldRow(
                Icons.Outlined.WorkOutline, stringResource(R.string.order_name), name,
                stringResource(R.string.order_hint), enabled, null,
                accepts = { it.length <= WorkOrder.MAX_NAME }, onChange = {},
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }
        if (state.changeFailed) PlanHint(stringResource(R.string.history_change_failed), error = true)
        BubbleButton(
            { focus.clearFocus(); save(name.text.toString()) }, Modifier.fillMaxWidth(),
            enabled = enabled && name.text.isNotBlank(),
        ) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
private fun OrderDetails(
    vm: WorkOrdersViewModel,
    state: LedgerState<OrderBook>,
    insets: PaddingValues,
    onBack: () -> Unit,
    edit: (BookEntry, FinanceEntryAction) -> Unit,
) {
    val data = state.data
    val selected = data?.selected
    var linking by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable(state.revision) { mutableStateOf(false) }
    var entryId by rememberSaveable(state.revision) { mutableStateOf<Int?>(null) }
    if (data != null && selected == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    LedgerScreen(
        selected?.order?.name ?: stringResource(R.string.orders_title), insets, onBack, state, vm::refresh,
        action = { diameter ->
            BubbleActionsMenu(stringResource(R.string.orders_title), diameter, enabled = !state.saving) { close ->
                if (data?.editable == true) {
                    BubbleActionItem(stringResource(R.string.order_rename), Icons.Outlined.Edit, {
                        close()
                        vm.clearError()
                        renaming = true
                    })
                }
                BubbleActionItem(stringResource(R.string.order_delete), Icons.Outlined.DeleteOutline, {
                    close()
                    vm.clearError()
                    removing = true
                }, destructive = true)
            }
        },
    ) { book ->
        val report = book.selected ?: return@LedgerScreen
        val code = report.order.currency
        item {
            BubbleBalanceCard(
                title = stringResource(R.string.order_net) + " · $code",
                balance = report.difference.financeMoney(code), balanceValue = report.difference, size = BubbleBalanceCardSize.Regular,
            ) {
                BubbleValueRow(stringResource(R.string.order_received), report.received.financeMoney(code))
                BubbleValueRow(stringResource(R.string.order_spent), report.spent.financeMoney(code))
            }
            if (book.editable) {
                BubbleButton(
                    { vm.clearError(); linking = true }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    enabled = !state.saving,
                ) { Text(stringResource(R.string.order_attach)) }
            } else {
                SubscriptionNote(R.string.orders_more, Modifier.padding(top = 12.dp))
            }
            BubbleSectionTitle(stringResource(R.string.order_journal), Modifier.padding(top = 16.dp, bottom = 8.dp))
            if (report.entries.isEmpty()) PlanHint(stringResource(R.string.order_empty))
            if (state.changeFailed && !linking && !removing && !renaming && entryId == null) {
                PlanHint(stringResource(R.string.history_change_failed), error = true)
            }
        }
        bookEntries(
            report.entries,
            trailingAction = if (!book.editable) null else { entry ->
                IconButton({ vm.unlink(entry) }, enabled = !state.saving) {
                    Icon(Icons.Outlined.LinkOff, stringResource(R.string.order_detach), tint = bubbleColors().muted)
                }
            },
        ) {
            vm.clearError()
            entryId = it.finance.id
        }
    }
    if (data == null || selected == null) return
    val order = selected.order
    if (renaming && data.editable) NameSheet(order, order.currency, state, vm::saveName) { renaming = false }
    if (removing) {
        ConfirmationBottomSheet(
            stringResource(R.string.order_delete), stringResource(R.string.order_delete_explain),
            vm::remove, { removing = false }, enabled = !state.saving,
            confirmText = stringResource(R.string.delete), dismissText = stringResource(R.string.cancel),
            errorMessage = if (state.changeFailed) stringResource(R.string.history_change_failed) else null,
        )
    }
    if (linking && data.editable) {
        // Keep the chosen entry in view during the closing animation.
        val choices = remember(order.id) { data.available }
        LinkSheet(choices, order.currency, state, vm::link) { linking = false }
    }
    entryId?.let { id ->
        selected.entries.find { it.finance.id == id }?.let { entry ->
            BookEntrySheet(entry, state, edit, vm::delete) { entryId = null }
        }
    }
}

@Composable
private fun LinkSheet(
    available: List<BookEntry>,
    code: String,
    state: LedgerState<*>,
    link: (BookEntry) -> Unit,
    dismiss: () -> Unit,
) {
    val query = rememberTextFieldState()
    val term = query.text.toString().trim()
    val matches by produceState<List<BookEntry>?>(null, available, term) {
        value = null
        value = if (term.isBlank()) available else withContext(Dispatchers.Default) { available.filter { it.matches(term) } }
    }
    BubbleBottomSheet(dismiss, dismissEnabled = !state.saving, hideRequested = state.savedSinceOpen(), scrollState = null) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.order_attach), close, enabled = enabled)
        val focus = LocalFocusManager.current
        LazyColumn(Modifier.testTag("orderChoices")) {
            item {
                if (available.isEmpty()) {
                    PlanHint(stringResource(R.string.order_no_entries, code))
                } else {
                    PlanHint(stringResource(R.string.order_link_hint, code))
                    BubbleGroup(Modifier.padding(vertical = 10.dp)) {
                        BubbleTextFieldRow(
                            Icons.Outlined.Search, stringResource(R.string.operation_keyword), query, "",
                            enabled, null, accepts = { true }, onChange = {},
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        )
                    }
                    if (matches?.isEmpty() == true) PlanHint(stringResource(R.string.operation_no_match))
                }
                if (state.changeFailed) PlanHint(stringResource(R.string.history_change_failed), error = true)
            }
            bookEntries(matches.orEmpty()) {
                if (enabled) {
                    focus.clearFocus()
                    link(it)
                }
            }
        }
    }
}
