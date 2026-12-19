package com.breckneck.debtbook.finance.comparison

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.main.dateRangeLabel
import com.breckneck.deptbook.domain.model.Finance
import java.math.BigDecimal

@Composable
internal fun ExpenseComparisonScreen(
    state: ComparisonState,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    retry: () -> Unit,
) {
    var selectedId by rememberSaveable { mutableStateOf<Int?>(null) }
    val report = (state as? ComparisonState.Ready)?.report
    val selected = report?.changes?.find { it.category.id == selectedId }

    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = {
            val title = if (report?.weekly == true) R.string.weekly_title else R.string.finance_comparison_title
            BubbleTopBar(stringResource(title), planClick(PlanAction.BACK, onBack), hostInsets)
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            when (state) {
                ComparisonState.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                ComparisonState.Failed -> item {
                    BubbleOutlinedButton(planClick(PlanAction.RETRY, retry), Modifier.planExposure(PlanAction.RETRY)) { Text(stringResource(R.string.history_retry)) }
                }
                is ComparisonState.Ready -> comparisonItems(state.report) { selectedId = it }
            }
        }
    }
    if (selected != null) {
        PlanTracking(PlanScreen.COMPARISON_DETAILS, LocalPlanEvents.current?.screen?.place) {
            ChangeSheet(selected, report) { selectedId = null }
        }
    } else if (report != null && selectedId != null) {
        // Do not reopen a previous selection if access is later restored.
        LaunchedEffect(report) { selectedId = null }
    }
}

private fun LazyListScope.comparisonItems(report: ExpenseComparison, onSelect: (Int) -> Unit) {
    item { ComparisonSummary(report) }
    if (report.difference == null) return
    item {
        BubbleSectionTitle(
            stringResource(R.string.finance_comparison_categories),
            Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
    }
    val changes = report.changes
    when {
        changes == null -> item { SubscriptionNote(R.string.finance_comparison_locked) }
        changes.isEmpty() -> item {
            Text(stringResource(R.string.finance_comparison_unchanged), color = bubbleColors().muted)
        }
        else -> itemsIndexed(changes, key = { _, row -> row.category.id }) { index, row ->
            BubbleGroupedRow(index, changes.size, Modifier.planExposure(PlanAction.VIEW_CATEGORY)) {
                ChangeRow(row, report.currency, planClick(PlanAction.VIEW_CATEGORY) { onSelect(row.category.id) })
            }
        }
    }
}

@Composable
internal fun ComparisonSummary(report: ExpenseComparison) {
    val currency = report.currency
    val empty = stringResource(R.string.finance_comparison_empty, currency)
    val totals: @Composable () -> Unit = {
        for (period in listOf(report.current, report.previous)) {
            val dates = period.label()
            val label = if (report.weekly) {
                dates + "\n" + stringResource(R.string.weekly_days, period.daysWithExpenses)
            } else dates
            BubbleValueRow(label, period.total?.financeMoney(currency) ?: empty)
        }
    }
    if (report.difference == null) {
        BubbleGroup { totals() }
    } else {
        BubbleBalanceCard(
            title = stringResource(R.string.finance_comparison_difference, currency),
            balance = report.difference.signedMoney(currency),
            size = BubbleBalanceCardSize.Regular,
        ) { totals() }
    }
    if (report.weekly && report.difference == null) {
        PlanHint(stringResource(R.string.weekly_sparse), Modifier.padding(top = 12.dp))
    }
    if (report.shortened) {
        Text(
            stringResource(R.string.finance_comparison_shortened),
            Modifier.padding(top = 8.dp),
            color = bubbleColors().muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun ChangeRow(row: CategoryChange, currency: String, onClick: () -> Unit) {
    val colors = bubbleColors()
    BubbleListRow(
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        leading = { CategoryBadge(row.category) },
        trailing = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
        },
    ) {
        Text(row.category.localizedName(), fontWeight = FontWeight.Medium)
        Text(
            row.difference.signedMoney(currency),
            style = MaterialTheme.typography.titleLarge.bubbleAmount(),
            color = if (row.difference.signum() > 0) colors.danger else colors.action,
        )
        Text(
            stringResource(
                R.string.finance_comparison_amounts,
                if (row.previous.isEmpty()) stringResource(R.string.comparison_no_entries) else row.previousTotal.financeMoney(currency),
                if (row.current.isEmpty()) stringResource(R.string.comparison_no_entries) else row.currentTotal.financeMoney(currency),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
        )
    }
}

@Composable
private fun ChangeSheet(row: CategoryChange, report: ExpenseComparison, onDismiss: () -> Unit) {
    val title = row.category.localizedName()
    BubbleBottomSheet(onDismiss, scrollState = null) { enabled, close ->
        PlanSheetList(title, enabled, close) {
            periodEntries(title, report.current, row.currentTotal.financeMoney(report.currency), row.current)
            periodEntries(title, report.previous, row.previousTotal.financeMoney(report.currency), row.previous)
        }
    }
}

private fun LazyListScope.periodEntries(
    title: String,
    period: ExpensePeriod,
    amount: String,
    entries: List<Finance>,
) {
    item { BubbleValueRow(period.label(), if (entries.isEmpty()) stringResource(R.string.comparison_no_entries) else amount) }
    itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
        BubbleGroupedRow(index, entries.size) {
            ComparisonEntry(entry, title)
        }
    }
}

@Composable
internal fun ExpensePeriod.label(): String {
    val context = LocalContext.current
    val locale = regionalDateLocale()
    return remember(days, locale) { days.dateRangeLabel(context, locale) }
}

private fun BigDecimal.signedMoney(currency: String): String =
    if (signum() > 0) "+" + financeMoney(currency) else financeMoney(currency)

@Composable
internal fun ComparisonEntry(entry: Finance, title: String) {
    BubbleListRow(Modifier.padding(12.dp), trailing = {
        Text(entry.sum.financeMoney(entry.currency), fontWeight = FontWeight.SemiBold)
    }) {
        Text(entry.info?.takeIf { it.isNotBlank() } ?: title, fontWeight = FontWeight.Medium)
        Text(regionalDate(entry.calendarDay ?: LedgerDate.fromDate(entry.date)),
            style = MaterialTheme.typography.bodySmall, color = bubbleColors().muted)
    }
}
