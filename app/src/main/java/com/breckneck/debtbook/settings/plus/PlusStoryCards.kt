package com.breckneck.debtbook.settings.plus

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.planning.PlanAction
import com.breckneck.debtbook.core.planning.PlanHint
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.checks.LoanCheckCard
import com.breckneck.debtbook.finance.comparison.*
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinanceEntryRow
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodLabel
import com.breckneck.debtbook.finance.main.FinanceRow
import com.breckneck.debtbook.finance.orders.OrderRow
import com.breckneck.debtbook.finance.orders.OrderSummary
import com.breckneck.debtbook.finance.tools.LimitRow
import com.breckneck.debtbook.finance.tools.LimitSummary
import com.breckneck.debtbook.finance.tools.PurchaseResult
import com.breckneck.debtbook.goal.split.GoalChoice
import com.breckneck.debtbook.goal.split.SplitAmounts
import com.breckneck.debtbook.overview.FinanceCard
import com.breckneck.deptbook.domain.model.LoanFollowUp
import com.breckneck.deptbook.domain.util.FinanceInterval

internal enum class StoryStep { Start, Middle, Result }

/** Only presentational components. Their real interactions are shielded by the pager. */
@Composable
internal fun PlusStoryData.StoryCard(item: PlusBenefit, step: StoryStep) {
    val result = step == StoryStep.Result
    when (item) {
        PlusBenefit.CHECKS -> CheckStory(step)
        PlusBenefit.COMPARISON -> ComparisonStory(monthly, step)
        PlusBenefit.WEEKLY -> ComparisonStory(weekly, step)
        PlusBenefit.PURCHASE -> {
            if (!result) {
                BubbleSectionTitle(stringResource(R.string.purchase_deductions))
                BubbleGroup {
                    BubbleValueRow("${supplier.person.name} · ${regionalDate(today)}", money(-4200))
                }
            }
            BubbleGroup {
                BubbleFieldRow(Icons.Outlined.Payments, stringResource(R.string.purchase_price),
                    modifier = if (!result) Modifier.storyTap(.24f) else Modifier,
                    trailing = { Text(currency) }) { Text("1000") }
            }
            if (result) BalanceResult { PurchaseResult(purchase, currency, hasPrice = true) }
        }
        PlusBenefit.LIMITS -> {
            FinancePeriodLabel(FinancePeriod(FinanceInterval.MONTH, today))
            if (result) BalanceResult { LimitSummary(cafeLimit) } else {
                Column {
                    BubbleGroupedRow(0, 2, Modifier.storyTap(.91f)) { LimitRow(cafeLimit) {} }
                    BubbleGroupedRow(1, 2) { LimitRow(foodLimit) {} }
                }
                BubbleButton({}, Modifier.fillMaxWidth()) { Text(stringResource(R.string.limit_add, currency)) }
            }
        }
        PlusBenefit.ORDERS -> if (result) {
            BubbleSectionTitle(installation.order.name)
            BalanceResult { OrderSummary(net) }
        } else {
            BubbleButton({}, Modifier.fillMaxWidth()) { Text(stringResource(R.string.orders_new)) }
            Column {
                BubbleGroupedRow(0, 2) { OrderRow(studio) {} }
                BubbleGroupedRow(1, 2, Modifier.storyTap(.83f)) { OrderRow(installation) {} }
            }
        }
        PlusBenefit.SPLIT -> {
            if (!result) BubbleGroup {
                GoalChoice(PlanAction.CHOOSE_FIRST, stringResource(R.string.split_first), trip, 70, true) {}
                GoalChoice(PlanAction.CHOOSE_SECOND, stringResource(R.string.split_second), headphones, 30, true) {}
                BubbleFieldRow(Icons.Outlined.Percent, stringResource(R.string.split_percent)) { Text("70") }
            }
            BubbleAmountField(rememberTextFieldState("10000"), currency, {},
                modifier = if (result) Modifier else Modifier.storyTap(.35f, .65f), acceptEdits = false,
                label = stringResource(R.string.split_payment), allowSign = false)
            if (result) {
                BubbleSectionTitle(stringResource(R.string.split_preview))
                Box(Modifier.storyHighlight(.62f, .05f, .36f, .24f).storyHighlight(.62f, .38f, .36f, .24f)) {
                    SplitAmounts(listOf(trip to split.firstAmount, headphones to split.secondAmount), split.unallocated)
                }
            }
        }
        PlusBenefit.ADS -> if (result) {
            FinanceCard(overview, {}, {})
        } else {
            BubbleSectionTitle(stringResource(R.string.finance_today))
            Column {
                listOf(groceries, coffee).forEachIndexed { index, entry ->
                    BubbleGroupedRow(index, 2) {
                        FinanceEntryRow(FinanceRow(entry.finance, entry.category, today), false, null) {}
                    }
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
                BubbleButton({}) { Text("+  " + stringResource(R.string.finance_add_expense)) }
            }
        }
        PlusBenefit.DEVICES -> DevicesStory(result)
        PlusBenefit.OFFLINE -> if (result) {
            BubbleSectionTitle(stringResource(R.string.checks_later))
            SampleLoan(postponed = true)
        } else {
            BubbleSectionTitle(stringResource(R.string.debts))
            BalanceSummaryCard(
                stringResource(R.string.debt_total), "+" + money(8200), 8200.toBigDecimal(), currency,
                BalanceFlow(stringResource(R.string.show_positive), 12400.toBigDecimal(), money(12400), BalanceDirection.Incoming),
                BalanceFlow(stringResource(R.string.show_negative), 4200.toBigDecimal(), money(4200), BalanceDirection.Outgoing),
                onCurrencyClick = {},
            )
            BubbleOutlinedButton({}, Modifier.fillMaxWidth().storyTap()) { Text(stringResource(R.string.loan_checks)) }
        }
    }
}

@Composable
private fun BalanceResult(content: @Composable () -> Unit) {
    Box(Modifier.storyHighlight(.017f, .213f, .53f, .22f, onHero = true)) { content() }
}

@Composable
private fun PlusStoryData.SampleLoan(postponed: Boolean) {
    LoanCheckCard(
        if (postponed) LoanFollowUp(original, "2026-12-19") else LoanFollowUp(repaid, null),
        busy = false, open = {}, schedule = {}, pay = {}, draft = {},
        today = if (postponed) ({ _ -> }) else null,
        modifier = if (postponed) Modifier.storyHighlight(.18f, .33f, .68f, .15f)
            else Modifier.storyTap(.21f, .83f, middle = true),
    )
}

@Composable
private fun PlusStoryData.CheckStory(step: StoryStep) {
    when (step) {
        StoryStep.Start -> {
            BubbleValueRow(stringResource(R.string.debt_record_remaining), money(12400))
            OutlinedTextField("2400", {}, Modifier.fillMaxWidth(), readOnly = true, singleLine = true,
                label = { Text(stringResource(R.string.repayment_amount)) }, suffix = { Text(currency) },
                supportingText = { Text(stringResource(R.string.repayment_partial_hint)) })
            PlanHint(stringResource(R.string.debt_after_repayment, money(10000)))
            BubbleButton({}, Modifier.fillMaxWidth().storyTap()) { Text(stringResource(R.string.debt_repay)) }
        }
        StoryStep.Middle -> SampleLoan(postponed = false)
        StoryStep.Result -> {
            BubbleSheetHeader(stringResource(R.string.checks_draft), {})
            BubbleGroup {
                val total = money(10000)
                val message = stringResource(R.string.checks_template, total, regionalDate(today))
                val ink = bubbleColors().action
                Text(buildAnnotatedString {
                    append(message)
                    val start = message.indexOf(total)
                    if (start >= 0) addStyle(
                        SpanStyle(background = ink.copy(.15f), color = ink, fontWeight = FontWeight.Bold),
                        start, start + total.length,
                    )
                }, Modifier.padding(16.dp))
            }
            PlanHint(stringResource(R.string.checks_copy_hint))
            BubbleButton({}, Modifier.fillMaxWidth()) { Text(stringResource(R.string.checks_copy)) }
        }
    }
}

@Composable
private fun ComparisonStory(report: ExpenseComparison, step: StoryStep) {
    val changes = requireNotNull(report.changes)
    val cafe = changes.first()
    if (step == StoryStep.Start && report.weekly) {
        ComparisonSummary(report)
    } else if (step != StoryStep.Result) {
        BubbleSectionTitle(stringResource(R.string.finance_comparison_categories))
        Column {
            changes.forEachIndexed { index, row ->
                val pointer = if (index == 0) Modifier.storyTap(.91f, middle = report.weekly) else Modifier
                BubbleGroupedRow(index, changes.size, pointer) { ChangeRow(row, report.currency) {} }
            }
        }
    } else {
        BubbleSheetHeader(cafe.category.name, {})
        for (current in listOf(true, false)) {
            val period = if (current) report.current else report.previous
            val entries = if (current) cafe.current else cafe.previous
            val total = if (current) cafe.currentTotal else cafe.previousTotal
            val mark = if (report.weekly) Modifier else Modifier.storyHighlight(.64f, .15f, .35f, .70f)
            BubbleValueRow(period.label(), total.financeMoney(report.currency), mark)
            Column {
                entries.forEachIndexed { index, entry ->
                    val highlight = if (report.weekly && current && index == 0) {
                        Modifier.storyHighlight(.64f, .18f, .35f, .64f)
                    } else Modifier
                    BubbleGroupedRow(index, entries.size, highlight) { ComparisonEntry(entry, cafe.category.name) }
                }
            }
        }
    }
}

@Composable
private fun PlusStoryData.DevicesStory(result: Boolean) {
    val colors = bubbleColors()
    if (!result) {
        BubbleSheetHeader(stringResource(R.string.remove_ads_transfer_title), {})
        Text(stringResource(R.string.plus_transfer_select))
    }
    BubbleGroup {
        for (model in listOf(R.string.plus_name_phone, R.string.plus_name_tablet)) {
            val pointer = when {
                model != R.string.plus_name_phone -> Modifier
                result -> Modifier.storyHighlight(.015f, .05f, .97f, .9f)
                else -> Modifier.storyTap(.93f)
            }
            BubbleListRow(pointer.padding(14.dp), trailing = {
                RadioButton(selected = result && model == R.string.plus_name_phone, onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = colors.action))
            }) {
                Text(stringResource(model), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.remove_ads_transfer_since, regionalDate(today)),
                    style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
    if (result) {
        PlanHint(stringResource(R.string.plus_transfer_warning))
        BubbleButton({}, Modifier.fillMaxWidth()) { Text(stringResource(R.string.remove_ads_transfer_action)) }
    }
}
