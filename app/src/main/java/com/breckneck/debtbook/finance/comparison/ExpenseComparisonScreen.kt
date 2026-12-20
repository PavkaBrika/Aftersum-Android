package com.breckneck.debtbook.finance.comparison

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.navigation.KeepDraftOnShortcut
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.debtbook.finance.main.*
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.math.BigDecimal

@Composable
internal fun ExpenseComparisonScreen(
    vm: ExpenseComparisonViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    active: Boolean,
    analytics: EntryAnalytics,
    onOpenForm: (Finance, FinanceEntryAction) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    ExpenseComparisonContent(
        state, hostInsets, active, analytics, onBack, vm::refresh, vm::select,
        vm::delete, vm::clearDeleteError, onOpenForm,
    )
}

@Composable
internal fun ExpenseComparisonContent(
    state: ComparisonState,
    hostInsets: PaddingValues,
    active: Boolean,
    analytics: EntryAnalytics,
    onBack: () -> Unit,
    retry: () -> Unit,
    select: (ComparisonChoice) -> Unit,
    delete: (Finance) -> Unit,
    clearError: () -> Unit,
    onOpenForm: (Finance, FinanceEntryAction) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Int?>(null) }
    var entryId by rememberSaveable { mutableStateOf<Int?>(null) }
    KeepDraftOnShortcut(editing || entryId != null)
    val tracking = rememberFinanceTracking(analytics, EntryScreen.COMPARISON, active && !editing && categoryId == null)
    val list = rememberLazyListState()
    val feedback = LocalHapticFeedback.current
    val choice = state.choice
    val report = state.report
    val today = LedgerDate.today()
    val selected = report?.changes?.find { it.category.id == categoryId }

    fun choose(next: ComparisonChoice) {
        if (choice == next) return
        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        if (categoryId == null) list.requestScrollToItem(0)
        select(next)
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = {
            BubbleTopBar(
                stringResource(R.string.finance_comparison_title),
                { tracking.pressed(EntryAction.COMPARISON_BACK); onBack() },
                hostInsets, tracking.visible(), subtitle = state.currency,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("expenseComparison"), state = list, contentPadding = padding,
        ) {
            item("period") {
                ComparisonControls(choice, today, tracking, onEdit = { editing = true }, select = ::choose)
            }
            if (state.loading) item("progress") { BubbleListProgress() }
            if (report != null) {
                item("comparison") { ComparisonSummary(report) }
                if (report.changes.isNotEmpty()) {
                    item("categories") {
                        BubbleSectionTitle(
                            stringResource(R.string.finance_categories),
                            Modifier.padding(top = 16.dp, bottom = 8.dp),
                        )
                    }
                    itemsIndexed(report.changes, key = { _, row -> row.category.id }) { index, row ->
                        BubbleGroupedRow(index, report.changes.size, Modifier.animateItem()
                            .then(tracking.visible(EntryAction.COMPARISON_CATEGORY, !state.loading))) {
                            CategoryRow(row, report, enabled = !state.loading) {
                                if (categoryId == null) {
                                    tracking.pressed(EntryAction.COMPARISON_CATEGORY)
                                    categoryId = row.category.id
                                }
                            }
                        }
                    }
                }
            } else if (!state.loading) item("retry") {
                BubbleOutlinedButton(
                    { tracking.pressed(EntryAction.COMPARISON_RETRY); retry() },
                    tracking.visible(EntryAction.COMPARISON_RETRY),
                ) { Text(stringResource(R.string.history_retry)) }
            }
        }
    }
    if (categoryId != null && report != null) {
        CategorySheet(
            selected, report, active && !editing && entryId == null, analytics, state.loading,
            onEntry = { entryId = it.entry.id }, onEdit = { editing = true }, onDismiss = { categoryId = null },
        )
    } else if (categoryId != null && !state.loading) {
        LaunchedEffect(Unit) { categoryId = null }
    }
    val entry = remember(selected, entryId) {
        if (selected == null || entryId == null) null else {
            sequenceOf(selected.first, selected.second).flatMap { it.days.values }
                .firstNotNullOfOrNull { rows -> rows.find { it.entry.id == entryId }?.entry }
        }
    }
    if (entry != null && selected != null) {
        FinanceEntrySheet(
            entry, selected.category.localizedName(), FinanceCategoryState.EXPENSE,
            state.deleting || state.loading, state.deleteFailed,
            onOpenForm = { action -> entryId = null; onOpenForm(entry, action) },
            onDelete = { delete(entry) }, onDismiss = { entryId = null; clearError() },
        )
    } else if (!state.loading && entryId != null) {
        LaunchedEffect(entryId) { entryId = null }
    }
    if (editing) {
        ComparisonPeriodSheet(choice, today, active, analytics,
            onApply = { editing = false; choose(it) }, onDismiss = { editing = false })
    }
}

@Composable
private fun ComparisonControls(
    choice: ComparisonChoice,
    today: String,
    tracking: FinanceTracking,
    onEdit: () -> Unit,
    select: (ComparisonChoice) -> Unit,
) {
    val period = choice.period
    Box(tracking.visible(EntryAction.COMPARISON_TODAY, !period.isCurrent(today))) {
        FinancePeriodControls(
            period,
            onStep = { count ->
                tracking.pressed(if (count < 0) EntryAction.COMPARISON_PREVIOUS else EntryAction.COMPARISON_NEXT)
                select(choice.moveTo(period.shifted(count)))
            },
            onSelectPeriod = { tracking.pressed(EntryAction.COMPARISON_PERIOD); onEdit() },
            onReset = { tracking.pressed(EntryAction.COMPARISON_TODAY); select(choice.moveTo(it)) },
        )
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        for ((unit, action) in listOf(
            FinanceInterval.WEEK to EntryAction.COMPARE_WEEK,
            FinanceInterval.MONTH to EntryAction.COMPARE_MONTH,
            FinanceInterval.YEAR to EntryAction.COMPARE_YEAR,
        )) {
            BubbleFilterChip(
                label = stringResource(unit.labelResource),
                selected = period.interval == unit,
                modifier = tracking.visible(action),
                onClick = {
                    tracking.pressed(action)
                    if (period.interval != unit) select(ComparisonChoice.forPeriod(FinancePeriod(unit, today), today))
                },
            )
        }
        BubbleFilterChip(
            label = stringResource(R.string.comparison_dates),
            selected = period.interval == FinanceInterval.DATE_RANGE,
            modifier = tracking.visible(EntryAction.COMPARISON_DATES),
            onClick = { tracking.pressed(EntryAction.COMPARISON_DATES); onEdit() },
        )
    }
}

@Composable
private fun ComparisonSummary(report: ExpenseComparison) {
    val ranges = report.ranges
    val currency = report.currency
    val totals: @Composable () -> Unit = {
        ReportLine(ranges, true, report.first, currency)
        ReportLine(ranges, false, report.second, currency)
    }
    val delta = report.difference
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (delta != null) {
            BubbleBalanceCard(
                title = stringResource(delta.changeDescription()),
                balance = delta.signed(currency), balanceValue = delta,
                size = BubbleBalanceCardSize.Regular,
            ) { totals() }
        } else {
            BubbleGroup { Column(Modifier.padding(horizontal = 12.dp)) { totals() } }
            Explanation(R.string.comparison_missing)
        }
        if (ranges.shortened) Explanation(R.string.finance_comparison_shortened)
        if (ranges.overlap) Explanation(R.string.comparison_overlap)
        if (ranges.unequal) Explanation(R.string.comparison_unequal)
    }
}

@Composable
internal fun Explanation(label: Int) {
    Text(stringResource(label), color = bubbleColors().muted, style = MaterialTheme.typography.bodyMedium)
}

private fun BigDecimal.changeDescription() = when (signum()) {
    1 -> R.string.comparison_more
    -1 -> R.string.comparison_less
    else -> R.string.comparison_same
}

private fun BigDecimal.signed(currency: String) = (if (signum() > 0) "+" else "") + financeMoney(currency)

@Composable
private fun ReportLine(ranges: ComparisonRanges, first: Boolean, amount: BigDecimal?, currency: String) {
    val days = if (first) ranges.first else ranges.second
    val title = when {
        ranges.payday -> if (first) R.string.comparison_before else R.string.comparison_after
        first -> R.string.comparison_first
        else -> R.string.comparison_second
    }
    BubbleListRow(
        modifier = Modifier.padding(vertical = 7.dp),
        trailing = {
            if (amount != null) {
                AnimatedAmount(
                    amount, amount.financeMoney(currency), Modifier.widthIn(max = 145.dp),
                    style = MaterialTheme.typography.titleMedium.bubbleAmount(),
                )
            } else {
                Text(stringResource(R.string.comparison_no_entries), Modifier.widthIn(max = 122.dp))
            }
        },
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
        FinancePeriodLabel(FinancePeriod(FinanceInterval.DATE_RANGE, days.start, days.endInclusive), inline = true)
    }
}

@Composable
private fun CategoryRow(change: CategoryChange, report: ExpenseComparison, enabled: Boolean, onClick: () -> Unit) {
    val colors = bubbleColors()
    val category = change.category
    val delta = change.difference
    BubbleListRow(
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(12.dp),
        leading = { CategoryBadge(category) },
        trailing = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
        },
    ) {
        val name = category.localizedName()
        Text(if (category.archived) "$name · ${stringResource(R.string.csv_archived_category)}" else name,
            fontWeight = FontWeight.Medium)
        if (report.difference != null) {
            AnimatedAmount(
                delta, delta.signed(report.currency),
                style = MaterialTheme.typography.titleMedium.bubbleAmount().copy(color = when (delta.signum()) {
                    1 -> colors.outgoingOnPaper
                    -1 -> colors.incomingOnPaper
                    else -> colors.muted
                }),
            )
        }
        fun CategoryExpenses.label(empty: String) = if (days.isEmpty()) empty else total.financeMoney(report.currency)
        val empty = stringResource(R.string.comparison_no_entries)
        Text(
            stringResource(R.string.finance_comparison_amounts, change.first.label(empty), change.second.label(empty)),
            style = MaterialTheme.typography.bodySmall, color = colors.muted,
        )
    }
}

@Composable
private fun CategorySheet(
    change: CategoryChange?,
    report: ExpenseComparison,
    active: Boolean,
    analytics: EntryAnalytics,
    loading: Boolean,
    onEntry: (FinanceRow) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tracking = rememberFinanceTracking(analytics, EntryScreen.COMPARISON_CATEGORY, active)
    BubbleBottomSheet(
        onDismiss = { tracking.pressed(EntryAction.CLOSE_COMPARISON_CATEGORY); onDismiss() },
        scrollState = null,
    ) { enabled, close ->
        BubbleSheetLayout(
            header = {
                BubbleSheetHeader(
                    change?.category?.localizedName() ?: stringResource(R.string.finance_categories),
                    close, tracking.visible(), enabled, floating = LocalFullHeightSheet.current,
                )
            },
        ) { padding ->
            val ranges = report.ranges
            val today = LedgerDate.today()
            LazyColumn(
                contentPadding = padding,
                state = key(ranges) { rememberLazyListState() },
                userScrollEnabled = LocalFullHeightSheet.current,
                modifier = Modifier.testTag("comparisonCategory"),
            ) {
                item {
                    if (change != null && report.difference != null) {
                        val delta = change.difference
                        Text(stringResource(delta.changeDescription()), color = bubbleColors().muted)
                        AnimatedAmount(
                            delta, delta.signed(report.currency), Modifier.padding(bottom = 8.dp),
                            style = MaterialTheme.typography.headlineSmall.bubbleAmount(),
                        )
                    }
                    BubbleOutlinedButton(
                        { tracking.pressed(EntryAction.CATEGORY_PERIOD); onEdit() },
                        tracking.visible(EntryAction.CATEGORY_PERIOD, enabled).fillMaxWidth(), enabled = enabled,
                    ) { Text(stringResource(R.string.comparison_change_dates)) }
                    if (loading) BubbleListProgress()
                    if (change == null) Explanation(R.string.comparison_no_entries)
                }
                if (change != null) {
                    listOf(change.first, change.second).forEachIndexed { index, period ->
                        item {
                            Column(Modifier.padding(top = 16.dp)) {
                                ReportLine(ranges, index == 0, period.total.takeIf { period.days.isNotEmpty() }, report.currency)
                                HorizontalDivider(color = bubbleColors().border)
                            }
                        }
                        financeDays(
                            period.days, today, keyPrefix = "$index:",
                            entryModifier = { tracking.visible(EntryAction.COMPARISON_ENTRY, enabled && !loading) },
                        ) { row ->
                            if (enabled && !loading) {
                                tracking.pressed(EntryAction.COMPARISON_ENTRY)
                                onEntry(row)
                            }
                        }
                    }
                }
            }
        }
    }
}
