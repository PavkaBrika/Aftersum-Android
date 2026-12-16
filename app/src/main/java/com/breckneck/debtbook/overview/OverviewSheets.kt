package com.breckneck.debtbook.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceDatePicker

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
        BubbleBottomSheet(onDismiss = {
            if (!dismissed) events?.press(Action.CLOSE, Placement.DISMISS)
            change(null)
        }, scrollState = null) { enabled, close ->
            BubbleSheetLayout(header = {
                BubbleSheetHeader(stringResource(title), {
                    dismissed = true
                    events?.press(Action.CLOSE, Placement.CROSS)
                    close()
                }, enabled = enabled, floating = true)
            }) { padding ->
                CompositionLocalProvider(LocalClearance provides padding) {
                    LazyColumn(contentPadding = padding, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when (sheet) {
                            SurfaceName.OVERVIEW_FINANCES -> {
                                item { TableHeader(false) }
                                items(data.financeTotals, key = { it.code }) { row ->
                                    val current = row.code == data.currency
                                    FinanceAmounts(row, Modifier.semantics { selected = current }
                                        .background(if (current) bubbleColors().mint else bubbleColors().paper, RoundedCornerShape(16.dp))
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
                            SurfaceName.OVERVIEW_PERIOD -> item {
                                PeriodForm(data.today, draft, enabled, { draft = it }, { picker = it }) {
                                    if (draft.valid(data.today)) {
                                        change(null)
                                        selectRange(draft)
                                    }
                                }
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
    apply: () -> Unit,
) {
    val events = LocalEvents.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (choice in PeriodChoice.entries) {
                if (choice == PeriodChoice.MONTH && today.endsWith("-01")) continue
                val (label, action) = when (choice) {
                    PeriodChoice.MONTH -> R.string.overview_month to Action.MONTH
                    PeriodChoice.WEEK -> R.string.overview_week to Action.WEEK
                    PeriodChoice.THIRTY_DAYS -> R.string.overview_thirty to Action.THIRTY_DAYS
                    PeriodChoice.CUSTOM -> R.string.finance_date_range to Action.CUSTOM
                }
                BubbleFilterChip(stringResource(label), draft.choice == choice, {
                    events?.press(action)
                    change(OverviewRange.resolve(today, draft.copy(choice = choice)))
                }, Modifier.exposure(action, enabled = enabled), enabled)
            }
        }
        BubbleGroup {
            BubbleValueRow(stringResource(R.string.finance_range_start), regionalDate(draft.start),
                Modifier.action(Action.START_DATE, enabled = enabled) { pick(SurfaceName.OVERVIEW_START) })
            HorizontalDivider(color = bubbleColors().border)
            BubbleValueRow(stringResource(R.string.finance_range_end), regionalDate(draft.end),
                Modifier.action(Action.END_DATE, enabled = enabled) { pick(SurfaceName.OVERVIEW_END) })
        }
        if (!draft.valid(today)) Text(stringResource(R.string.overview_invalid), color = bubbleColors().danger)
        SheetButton(R.string.finance_apply_period, Action.APPLY, enabled && draft.valid(today), apply)
    }
}
