package com.breckneck.debtbook.finance.limits

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.navigation.KeepDraftOnShortcut
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodLabel
import com.breckneck.debtbook.finance.main.financeDays
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval

@Composable
internal fun MonthlyLimitsScreen(
    vm: MonthlyLimitsViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    active: Boolean,
    chooseCurrency: (String) -> Unit,
    open: (ExpenseLimit) -> Unit,
    add: (ExpenseLimit) -> Unit,
    edit: (Finance, FinanceEntryAction) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val data = state.data
    val details = vm.details
    val row = if (details) data?.rows?.singleOrNull() else null
    val list = rememberLazyListState()
    var editor by rememberSaveable { mutableStateOf<Int?>(null) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    KeepDraftOnShortcut(editor != null)
    val tracking = rememberFinanceTracking(
        vm.analytics, if (details) EntryScreen.LIMIT else EntryScreen.LIMITS,
        active && editor == null && !removing && selected == null,
    )
    val haptic = LocalHapticFeedback.current
    var revision by rememberSaveable { mutableIntStateOf(state.revision) }
    LaunchedEffect(state.revision) {
        if (state.revision > revision) {
            revision = state.revision
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            if (!details) list.animateScrollToItem(0)
        }
    }
    LaunchedEffect(active, data, removing) {
        if (active && data != null && details && row == null && !removing) onBack()
    }
    val title = row?.category?.localizedName() ?: stringResource(R.string.limits_title)
    BubbleScaffold(
        hostInsets = insets,
        topBar = {
            BubbleTopBar(title, {
                tracking.pressed(if (details) EntryAction.LIMIT_BACK else EntryAction.LIMITS_BACK)
                onBack()
            }, insets, modifier = tracking.visible(), backEnabled = !state.saving)
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().testTag("monthlyLimits"), state = list, contentPadding = padding) {
            when {
                state.failed -> item {
                    val retry = if (details) EntryAction.LIMIT_RETRY else EntryAction.LIMITS_RETRY
                    BubbleOutlinedButton({ tracking.pressed(retry); vm.refresh() }, tracking.visible(retry)) {
                        Text(stringResource(R.string.history_retry))
                    }
                }
                data == null -> item { BubbleListProgress() }
                !details -> limitList(data, tracking, chooseCurrency, open) {
                    vm.clearError()
                    editor = it.id
                }
                row != null -> limitDetails(data, row, tracking, add,
                    edit = { vm.clearError(); editor = row.category.id },
                    remove = { vm.clearError(); removing = true },
                    entry = { vm.clearError(); selected = it },
                )
            }
        }
    }
    if (data == null) return
    editor?.let { id ->
        val category = row?.category ?: data.available.firstOrNull { it.id == id }
            ?: data.rows.find { it.category.id == id && it.limit.currency == data.currency }?.category
        if (category != null) {
            LimitEditor(category, data.currency, row?.limit, state, active, vm) { editor = null }
        } else LaunchedEffect(id) { editor = null }
    }
    if (removing) {
        val initial = rememberSaveable { state.revision }
        val done = state.revision > initial
        val deletion = rememberFinanceTracking(vm.analytics, EntryScreen.LIMIT_DELETE, active && !done)
        ConfirmationBottomSheet(
            stringResource(R.string.limit_delete), stringResource(R.string.limit_delete_explanation),
            onConfirm = {
                if (row != null) {
                    deletion.pressed(EntryAction.CONFIRM_LIMIT_DELETE)
                    vm.remove(row.limit)
                }
            },
            onDismiss = {
                if (!done) deletion.pressed(EntryAction.CANCEL_LIMIT_DELETE)
                removing = false
            },
            modifier = deletion.visible(), enabled = !state.saving, hideRequested = done || row == null,
            confirmText = stringResource(R.string.delete), dismissText = stringResource(R.string.cancel),
            errorMessage = if (state.changeFailed) stringResource(R.string.history_change_failed) else null,
        )
    }
    selected?.let { id ->
        val entry = row?.purchases?.find { it.finance.id == id }
        if (entry == null) LaunchedEffect(id) { selected = null }
        else FinanceEntrySheet(
            entry.finance, entry.category.localizedName(), FinanceCategoryState.EXPENSE,
            state.saving, state.changeFailed,
            onOpenForm = { selected = null; edit(entry.finance, it) },
            onDelete = { vm.delete(entry.finance) },
            onDismiss = { selected = null },
        )
    }
}

private fun LazyListScope.limitList(
    data: MonthlyLimits,
    tracking: FinanceTracking,
    chooseCurrency: (String) -> Unit,
    open: (ExpenseLimit) -> Unit,
    newLimit: (FinanceCategory) -> Unit,
) {
    item("month") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { FinancePeriodLabel(FinancePeriod(FinanceInterval.MONTH, data.today)) }
            val colors = bubbleColors()
            BubbleBalanceCurrencyButton(data.currency, {
                tracking.pressed(EntryAction.LIMIT_CURRENCY)
                chooseCurrency(data.currency)
            }, BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border),
                tracking.visible(EntryAction.LIMIT_CURRENCY))
        }
        if (data.rows.isEmpty()) Text(stringResource(R.string.limits_start),
            Modifier.padding(top = 8.dp), color = bubbleColors().muted)
    }
    val currencies = data.rows.groupBy { it.limit.currency }
    for ((code, rows) in currencies.toList().sortedBy { it.first != data.currency }) {
        if (currencies.size > 1 || code != data.currency) item("currency-$code") {
            BubbleSectionTitle(code, Modifier.padding(vertical = 8.dp))
        }
        itemsIndexed(rows, key = { _, row -> "limit-$code-${row.category.id}" }) { index, row ->
            BubbleGroupedRow(index, rows.size, Modifier.animateItem()) {
                LimitRow(row, tracking.visible(EntryAction.VIEW_LIMIT)) {
                    tracking.pressed(EntryAction.VIEW_LIMIT)
                    open(row.limit)
                }
            }
        }
    }
    if (data.available.isNotEmpty()) {
        item("available") {
            BubbleSectionTitle(stringResource(R.string.limits_available) + " · " + data.currency,
                Modifier.padding(top = 16.dp, bottom = 8.dp))
        }
        itemsIndexed(data.available, key = { _, category -> "new-${category.id}" }) { index, category ->
            BubbleGroupedRow(index, data.available.size, Modifier.animateItem()) {
                BubbleListRow(
                    tracking.visible(EntryAction.NEW_LIMIT).clickable(role = Role.Button) {
                        tracking.pressed(EntryAction.NEW_LIMIT)
                        newLimit(category)
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                    leading = { CategoryBadge(category) },
                    trailing = { Icon(Icons.Outlined.Add, stringResource(R.string.limit_new), tint = bubbleColors().action) },
                ) { Text(category.localizedName()) }
            }
        }
    } else if (data.rows.isEmpty()) item {
        Text(stringResource(R.string.limit_no_categories), color = bubbleColors().muted)
    }
}

private fun LazyListScope.limitDetails(
    data: MonthlyLimits,
    row: LimitProgress,
    tracking: FinanceTracking,
    add: (ExpenseLimit) -> Unit,
    edit: () -> Unit,
    remove: () -> Unit,
    entry: (Int) -> Unit,
) {
    item("summary") {
        val colors = bubbleColors()
        val code = row.limit.currency
        val over = row.remaining.signum() < 0
        Box(Modifier.padding(bottom = 10.dp)) {
            FinancePeriodLabel(FinancePeriod(FinanceInterval.MONTH, data.today))
        }
        val palette = if (over) BubbleBalancePalette(colors.dangerContainer, colors.danger, colors.ink, colors.border)
            else bubbleBalancePalette()
        BubbleBalanceCard(
            title = stringResource(if (over) R.string.limit_excess else R.string.limit_remaining),
            balance = row.remaining.abs().moneyLabel(code), balanceValue = row.remaining.abs(),
            singleLineAmount = true, palette = palette,
        ) {
            Text(stringResource(R.string.limit_progress, row.spent.financeMoney(code), row.limit.amount.financeMoney(code)),
                color = palette.content)
        }
        if (!row.category.archived) {
            BubbleButton({
                tracking.pressed(EntryAction.LIMIT_EXPENSE)
                add(row.limit)
            }, Modifier.fillMaxWidth().padding(top = 12.dp).then(tracking.visible(EntryAction.LIMIT_EXPENSE))) {
                Text(stringResource(R.string.finance_add_expense))
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BubbleOutlinedButton({ tracking.pressed(EntryAction.EDIT_LIMIT); edit() },
                Modifier.weight(1f).then(tracking.visible(EntryAction.EDIT_LIMIT))) {
                Text(stringResource(R.string.edit))
            }
            BubbleOutlinedButton({ tracking.pressed(EntryAction.REMOVE_LIMIT); remove() },
                Modifier.weight(1f).then(tracking.visible(EntryAction.REMOVE_LIMIT))) {
                Text(stringResource(R.string.limit_delete), color = colors.danger)
            }
        }
        BubbleSectionTitle(stringResource(R.string.expenses), Modifier.padding(bottom = 8.dp))
        if (data.days.isEmpty()) Text(stringResource(R.string.limit_no_purchases), color = colors.muted)
    }
    financeDays(data.days, data.today, entryModifier = { tracking.visible(EntryAction.LIMIT_ENTRY) }) {
        tracking.pressed(EntryAction.LIMIT_ENTRY)
        entry(it.entry.id)
    }
}
