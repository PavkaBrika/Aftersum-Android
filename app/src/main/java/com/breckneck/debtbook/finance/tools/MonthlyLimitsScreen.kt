package com.breckneck.debtbook.finance.tools

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.main.dateRangeLabel
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.DecimalInput

@Composable
internal fun MonthlyLimitsScreen(
    vm: MonthlyLimitsViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    chooseCurrency: (String) -> Unit,
    open: (ExpenseLimit) -> Unit,
    checkPurchase: (ExpenseLimit) -> Unit,
    edit: (BookEntry, FinanceEntryAction) -> Unit,
) {
    val state by vm.state.collectAsState()
    val currency by vm.currency.collectAsState()
    if (vm.route.categoryId > 0) {
        LimitDetails(vm, state, insets, onBack, checkPurchase, edit)
        return
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    val data = state.data
    val canAdd = data != null && (state.subscribed || data.empty)
    LedgerScreen(stringResource(R.string.limits_title), insets, onBack, state, vm::refresh) { list ->
        item {
            PlanCurrency(monthToDate(list.today).dateRangeLabel(LocalContext.current), currency) {
                chooseCurrency(currency)
            }
        }
        val groups = list.active.groupBy { it.limit.currency }
        for ((code, rows) in groups.toList().sortedBy { if (it.first == currency) "" else it.first }) {
            if (groups.size > 1 || code != currency) item { BubbleSectionTitle(code, Modifier.padding(vertical = 8.dp)) }
            itemsIndexed(rows, key = { _, row -> "${row.category.id}-$code" }) { index, row ->
                BubbleGroupedRow(index, rows.size, Modifier.animateItem().planExposure(PlanAction.VIEW_LIMIT)) {
                    LimitRow(row, planClick(PlanAction.VIEW_LIMIT) { open(row.limit) })
                }
            }
        }
        if (list.empty) item { PlanHint(stringResource(R.string.limits_start)) }
        if (canAdd) {
            item {
                BubbleButton(
                    planClick(PlanAction.NEW_LIMIT) { vm.clearError(); adding = true },
                    Modifier.fillMaxWidth().padding(top = 16.dp).planExposure(PlanAction.NEW_LIMIT),
                ) { Text(stringResource(R.string.limit_add, currency)) }
            }
        } else {
            item { SubscriptionNote(R.string.limits_more, Modifier.padding(top = 14.dp)) }
        }
        if (list.paused.isNotEmpty()) {
            item { BubbleSectionTitle(stringResource(R.string.limit_choose), Modifier.padding(vertical = 12.dp)) }
            itemsIndexed(list.paused, key = { _, row -> "paused-${row.first.categoryId}-${row.first.currency}" }) { index, pair ->
                val (limit, category) = pair
                BubbleGroupedRow(index, list.paused.size, Modifier.animateItem()) {
                    BubbleListRow(
                        Modifier.planExposure(PlanAction.SELECT_LIMIT, !state.saving)
                            .clickable(enabled = !state.saving, role = Role.Button,
                                onClick = planClick(PlanAction.SELECT_LIMIT) { vm.select(limit) }).padding(14.dp),
                        leading = { CategoryBadge(category) },
                    ) {
                        Text("${category.localizedName()} · ${limit.currency}")
                        Text(stringResource(R.string.limit_activate), color = bubbleColors().action)
                    }
                }
            }
        }
        if (!adding && state.changeFailed) item { PlanHint(stringResource(R.string.history_change_failed), error = true) }
    }
    if (adding && data != null) {
        val available = remember(currency) {
            val used = data.active.filter { it.limit.currency == currency }.mapTo(mutableSetOf()) { it.category.id }
            data.categories.filterNot { it.id in used }
        }
        LimitEditor(available, currency, null, state, vm::save) { adding = false }
    }
}

@Composable
internal fun LimitRow(row: LimitProgress, onOpen: () -> Unit) {
    val colors = bubbleColors()
    val currency = row.limit.currency
    val over = row.remaining.signum() < 0
    BubbleListRow(
        Modifier.clickable(role = Role.Button, onClick = onOpen).padding(14.dp),
        leading = { CategoryBadge(row.category) },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
    ) {
        Text(row.category.localizedName(), fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(
                if (over) R.string.limit_over else R.string.limit_left,
                row.remaining.abs().financeMoney(currency),
            ),
            color = if (over) colors.danger else colors.action, style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.limit_progress, row.spent.financeMoney(currency), row.limit.amount.financeMoney(currency)),
            style = MaterialTheme.typography.bodySmall, color = colors.muted,
        )
    }
}

@Composable
private fun LimitDetails(
    vm: MonthlyLimitsViewModel,
    state: LedgerState<MonthlyLimits>,
    insets: PaddingValues,
    onBack: () -> Unit,
    checkPurchase: (ExpenseLimit) -> Unit,
    edit: (BookEntry, FinanceEntryAction) -> Unit,
) {
    val currency = vm.route.currency
    val progress = state.data?.active?.find { it.category.id == vm.route.categoryId && it.limit.currency == currency }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable(state.revision) { mutableStateOf(false) }
    var selected by rememberSaveable(state.revision) { mutableStateOf<Int?>(null) }
    if (state.data != null && progress == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    LedgerScreen(progress?.category?.localizedName() ?: stringResource(R.string.limits_title), insets, onBack, state, vm::refresh) { list ->
        if (progress == null) return@LedgerScreen
        item {
            PlanHint(monthToDate(list.today).dateRangeLabel(LocalContext.current), Modifier.padding(bottom = 10.dp))
            BubbleBalanceCard(
                title = stringResource(if (progress.remaining.signum() < 0) R.string.limit_excess else R.string.limit_remaining),
                balance = progress.remaining.abs().financeMoney(currency),
                balanceValue = progress.remaining.abs(),
                size = BubbleBalanceCardSize.Regular,
            ) {
                BubbleValueRow(stringResource(R.string.limit_plan), progress.limit.amount.financeMoney(currency))
                BubbleValueRow(stringResource(R.string.limit_spent), progress.spent.financeMoney(currency))
            }
            if (state.subscribed) {
                BubbleButton(planClick(PlanAction.OPEN_PURCHASE) { checkPurchase(progress.limit) },
                    Modifier.fillMaxWidth().padding(top = 12.dp).planExposure(PlanAction.OPEN_PURCHASE)) {
                    Text(stringResource(R.string.limit_try_purchase))
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BubbleOutlinedButton(planClick(PlanAction.EDIT_LIMIT) { vm.clearError(); editing = true },
                    Modifier.weight(1f).planExposure(PlanAction.EDIT_LIMIT)) {
                    Text(stringResource(R.string.limit_edit))
                }
                BubbleOutlinedButton(planClick(PlanAction.REMOVE_LIMIT) { vm.clearError(); deleting = true },
                    Modifier.weight(1f).planExposure(PlanAction.REMOVE_LIMIT)) {
                    Text(stringResource(R.string.limit_delete), color = bubbleColors().danger)
                }
            }
            BubbleSectionTitle(stringResource(R.string.expenses), Modifier.padding(bottom = 8.dp))
            if (progress.purchases.isEmpty()) PlanHint(stringResource(R.string.limit_no_purchases))
        }
        bookEntries(progress.purchases) { vm.clearError(); selected = it.finance.id }
    }
    if (progress == null) return
    if (editing) {
        LimitEditor(listOf(progress.category), currency, progress.limit, state, vm::save) { editing = false }
    }
    if (deleting) PlanTracking(PlanScreen.DELETE_LIMIT) {
        ConfirmationBottomSheet(
            stringResource(R.string.limit_delete), stringResource(R.string.limit_delete_explanation),
            onConfirm = planClick(PlanAction.CONFIRM_DELETE) { vm.remove(progress.limit) },
            onDismiss = { deleting = false },
            enabled = !state.saving,
            confirmText = stringResource(R.string.delete), dismissText = stringResource(R.string.cancel),
            errorMessage = if (state.changeFailed) stringResource(R.string.history_change_failed) else null,
        )
    }
    selected?.let { id ->
        progress.purchases.find { it.finance.id == id }?.let {
            BookEntrySheet(it, state, edit, vm::delete) { selected = null }
        }
    }
}

@Composable
private fun LimitEditor(
    categories: List<FinanceCategory>,
    currency: String,
    existing: ExpenseLimit?,
    state: LedgerState<*>,
    save: (ExpenseLimit) -> Unit,
    dismiss: () -> Unit,
) {
    var categoryId by rememberSaveable { mutableStateOf(existing?.categoryId) }
    val category = categories.find { it.id == categoryId }
    PlanTracking(PlanScreen.LIMIT_EDITOR) {
        BubbleBottomSheet(
            dismiss, dismissEnabled = !state.saving, hideRequested = state.savedSinceOpen(), scrollState = null,
        ) { enabled, close ->
            AnimatedContent(category, label = "Choose a limit category") { selected ->
                if (selected == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BubbleSheetHeader(stringResource(R.string.limit_add, currency), planClick(PlanAction.CLOSE, close), enabled = enabled)
                        if (categories.isEmpty()) PlanHint(stringResource(R.string.limit_no_categories))
                        LazyColumn {
                            itemsIndexed(categories, key = { _, item -> item.id }) { index, item ->
                                BubbleGroupedRow(index, categories.size) {
                                    BubbleListRow(
                                        Modifier.planExposure(PlanAction.SELECT_CATEGORY, enabled)
                                            .clickable(enabled = enabled, role = Role.Button,
                                                onClick = planClick(PlanAction.SELECT_CATEGORY) { categoryId = item.id }).padding(14.dp),
                                        leading = { CategoryBadge(item) },
                                    ) { Text(item.localizedName()) }
                                }
                            }
                        }
                    }
                } else {
                    val amount = rememberTextFieldState(existing?.amount?.let { DecimalInput.format(it) }.orEmpty())
                    val parsed = amount.amount(currency)?.takeIf { it.signum() > 0 }
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BubbleSheetHeader(selected.localizedName(), planClick(PlanAction.CLOSE, close), enabled = enabled)
                        BubbleAmountField(
                            amount, currency, {}, allowSign = false, label = stringResource(R.string.limit_plan),
                            acceptEdits = enabled,
                        )
                        PlanHint(stringResource(R.string.limit_renewal))
                        if (state.changeFailed) PlanHint(stringResource(R.string.history_change_failed), error = true)
                        BubbleButton(
                            planClick(PlanAction.SAVE_LIMIT) { parsed?.let { save(ExpenseLimit(selected.id, currency, it)) } },
                            Modifier.fillMaxWidth().planExposure(PlanAction.SAVE_LIMIT, enabled && parsed != null),
                            enabled = enabled && parsed != null,
                        ) { Text(stringResource(R.string.save)) }
                    }
                }
            }
        }
    }

}
