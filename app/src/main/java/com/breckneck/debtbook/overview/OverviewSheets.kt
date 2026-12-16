package com.breckneck.debtbook.overview

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceDatePicker
import com.breckneck.debtbook.finance.main.IntervalOption
import com.breckneck.debtbook.finance.main.IntervalOptions
import com.breckneck.debtbook.finance.main.PeriodField
import com.breckneck.debtbook.finance.main.PeriodSheet

@Composable
internal fun OverviewSheets(
    sheet: SurfaceName,
    data: OverviewData,
    active: Boolean,
    change: (SurfaceName?) -> Unit,
    selectCurrency: (String) -> Unit,
    selectRange: (OverviewRange) -> Unit,
    navigate: (OverviewTarget) -> Unit,
) {
    var picker by rememberSaveable { mutableStateOf<SurfaceName?>(null) }
    var draft by rememberSaveable { mutableStateOf(data.range) }
    var dismissed by remember { mutableStateOf(false) }
    val title = when (sheet) {
        SurfaceName.OVERVIEW_FINANCES -> R.string.overview_finance_currencies
        SurfaceName.OVERVIEW_DEBTS -> R.string.overview_debt_currencies
        SurfaceName.OVERVIEW_DEADLINES -> R.string.overview_deadlines
        else -> R.string.finance_period
    }
    val open: (OverviewTarget) -> Unit = { target -> change(null); navigate(target) }
    TrackOverview(sheet, active && picker == null) {
        val events = LocalEvents.current
        val dismiss = {
            if (!dismissed) events?.press(Action.CLOSE, Placement.DISMISS)
            change(null)
        }
        val cross: () -> Unit = {
            dismissed = true
            events?.press(Action.CLOSE, Placement.CROSS)
        }
        if (sheet == SurfaceName.OVERVIEW_PERIOD) {
            PeriodSheet(
                onDismiss = dismiss, onClose = cross, valid = draft.valid(data.today),
                applyModifier = { Modifier.exposure(Action.APPLY, enabled = it) },
                apply = {
                    if (draft.valid(data.today)) {
                        events?.press(Action.APPLY)
                        change(null)
                        selectRange(draft)
                    }
                },
            ) { enabled ->
                PeriodForm(data.today, draft, enabled, { draft = it }, { picker = it })
            }
        } else BubbleBottomSheet(onDismiss = dismiss, scrollState = null) { enabled, close ->
            BubbleSheetLayout(header = {
                BubbleSheetHeader(stringResource(title), { cross(); close() }, enabled = enabled, floating = LocalFullHeightSheet.current)
            }) { padding ->
                CompositionLocalProvider(LocalClearance provides padding) {
                    LazyColumn(
                        contentPadding = padding,
                        userScrollEnabled = LocalFullHeightSheet.current,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        when (sheet) {
                            SurfaceName.OVERVIEW_FINANCES -> {
                                item { TableHeader(false) }
                                items(data.financeTotals, key = { it.code }) { row ->
                                    val current = row.code == data.currency
                                    FinanceAmounts(row, Modifier.semantics { selected = current }
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (current) bubbleColors().mint else bubbleColors().paper)
                                        .action(Action.SELECT_CURRENCY, enabled = enabled) {
                                            change(null)
                                            selectCurrency(row.code)
                                        }.padding(horizontal = 8.dp))
                                }
                            }
                            SurfaceName.OVERVIEW_DEBTS -> {
                                item { TableHeader(true) }
                                items(data.debtTotals, key = { it.currency }) {
                                    BubbleGroup { Box(Modifier.padding(horizontal = 10.dp)) { DebtAmounts(it, open, enabled) } }
                                }
                                item {
                                    SheetButton(R.string.overview_all_loans, Action.ALL_LOANS, enabled) {
                                        open(OverviewTarget.Debts())
                                    }
                                }
                                if (data.loans.isNotEmpty()) item {
                                    SheetButton(R.string.overview_deadlines, Action.DEADLINES, enabled) {
                                        change(SurfaceName.OVERVIEW_DEADLINES)
                                    }
                                }
                            }
                            SurfaceName.OVERVIEW_DEADLINES -> items(data.loans, key = { it.id }) { loan ->
                                BubbleGroup { LoanRow(loan, data.today, open, sheet = true, enabled = enabled) }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
    picker?.let { field ->
        TrackOverview(field, active) {
            val events = LocalEvents.current
            val start = field == SurfaceName.OVERVIEW_START
            val allowed = if (start) "1900-01-01"..data.today.shiftDays(-1) else draft.start.shiftDays(1)..data.today
            FinanceDatePicker(
                day = if (start) draft.start else maxOf(draft.end, allowed.start),
                allowed = allowed,
                confirmModifier = { Modifier.exposure(Action.APPLY, enabled = it) },
                onSelect = { day ->
                    events?.press(Action.APPLY)
                    draft = if (start) draft.copy(start = day, choice = PeriodChoice.CUSTOM)
                        else draft.copy(end = day, choice = PeriodChoice.CUSTOM)
                    picker = null
                },
                onDismiss = { events?.press(Action.CANCEL); picker = null },
            )
        }
    }
}

@Composable
private fun SheetButton(label: Int, action: Action, enabled: Boolean, onClick: () -> Unit) {
    val events = LocalEvents.current
    BubbleButton({ events?.press(action); onClick() },
        Modifier.fillMaxWidth().exposure(action, enabled = enabled), enabled = enabled) {
        Text(stringResource(label))
    }
}

@Composable
private fun PeriodForm(
    today: String,
    draft: OverviewRange,
    enabled: Boolean,
    change: (OverviewRange) -> Unit,
    pick: (SurfaceName) -> Unit,
) {
    val events = LocalEvents.current
    val rows = buildList {
        if (!today.endsWith("-01")) add(listOf(PeriodChoice.MONTH))
        add(listOf(PeriodChoice.WEEK, PeriodChoice.THIRTY_DAYS))
        add(listOf(PeriodChoice.CUSTOM))
    }
    var custom by rememberSaveable { mutableStateOf(draft.copy(choice = PeriodChoice.CUSTOM)) }
    IntervalOptions(rows) { choice, modifier ->
        val (label, action) = when (choice) {
            PeriodChoice.MONTH -> R.string.overview_month to Action.MONTH
            PeriodChoice.WEEK -> R.string.overview_week to Action.WEEK
            PeriodChoice.THIRTY_DAYS -> R.string.overview_thirty to Action.THIRTY_DAYS
            PeriodChoice.CUSTOM -> R.string.finance_date_range to Action.CUSTOM
        }
        IntervalOption(label, choice == draft.choice, enabled, modifier.exposure(action, enabled = enabled)) {
            events?.press(action)
            if (draft.choice == PeriodChoice.CUSTOM) custom = draft
            change(if (choice == PeriodChoice.CUSTOM) custom else OverviewRange.resolve(today, draft.copy(choice = choice)))
        }
    }
    Column(Modifier.fillMaxWidth().animateContentSize(tween(180))) {
        if (draft.choice == PeriodChoice.CUSTOM) {
            BubbleGroup {
                PeriodField(R.string.finance_range_start, regionalDate(draft.start), enabled,
                    Modifier.exposure(Action.START_DATE, enabled = enabled)) {
                    events?.press(Action.START_DATE)
                    pick(SurfaceName.OVERVIEW_START)
                }
                HorizontalDivider(color = bubbleColors().border)
                PeriodField(R.string.finance_range_end, regionalDate(draft.end), enabled,
                    Modifier.exposure(Action.END_DATE, enabled = enabled)) {
                    events?.press(Action.END_DATE)
                    pick(SurfaceName.OVERVIEW_END)
                }
            }
        } else {
            val range = "${regionalDate(draft.start)} – ${regionalDate(draft.end)}"
            Text(stringResource(R.string.finance_period_preview, range),
                color = bubbleColors().muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (!draft.valid(today)) Text(stringResource(R.string.overview_invalid), color = bubbleColors().danger)
}
