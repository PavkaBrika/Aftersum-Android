package com.breckneck.debtbook.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BalanceDirection
import com.breckneck.debtbook.core.ui.components.BalanceSplitTrack
import com.breckneck.debtbook.core.ui.components.BubbleBalanceCurrencyButton
import com.breckneck.debtbook.core.ui.components.BubbleBalancePalette
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.components.bubbleBalancePalette
import com.breckneck.debtbook.core.ui.components.buttonPressScale
import com.breckneck.debtbook.core.ui.components.rememberButtonInteractions
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.main.DebtListBalance
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodLabel
import com.breckneck.debtbook.finance.main.label
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.FinanceInterval
import java.math.BigDecimal

@Composable
private fun CurrencySelector(label: String, finance: Boolean, show: (SurfaceName) -> Unit) {
    val colors = bubbleColors()
    val palette = if (finance) bubbleBalancePalette()
        else BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border)
    val action = if (finance) Action.FINANCE_CURRENCIES else Action.DEBT_CURRENCIES
    val events = LocalEvents.current
    BubbleBalanceCurrencyButton(label, {
        events?.press(action)
        show(if (finance) SurfaceName.OVERVIEW_FINANCES else SurfaceName.OVERVIEW_DEBTS)
    }, palette, Modifier.exposure(action))
}

@Composable
internal fun FinanceCard(data: OverviewData, show: (SurfaceName) -> Unit, navigate: (OverviewTarget) -> Unit) {
    val colors = bubbleColors()
    val range = data.range
    val period = remember(range, data.today) { range.labelPeriod(data.today) }
    var selected by remember(range, data.currency) { mutableStateOf<Int?>(null) }
    BubbleGroup {
        Column(Modifier.background(colors.hero, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 12.dp)) {
            SectionHeader(Section.FINANCES, navigate, color = colors.onHero) {
                if (data.financeTotals.size > 1) CurrencySelector(data.currency, true, show)
                else Text(data.currency, color = colors.heroMuted, style = MaterialTheme.typography.labelMedium)
            }
            val index = selected
            // Reserve the same space for both modes. Scrubbing must not move the plot under the finger.
            val openPeriod = {
                selected = null
                show(SurfaceName.OVERVIEW_PERIOD)
            }
            val amountStyle = MaterialTheme.typography.headlineLarge.bubbleAmount().copy(color = colors.onHero)
            val total = data.spending.total
            val label = total.moneyLabel(data.currency)
            val line = rememberTextMeasurer().measure(label.text, style = amountStyle, maxLines = 1)
            val height = with(LocalDensity.current) { 48.dp + line.size.height.toDp() }
            Row(Modifier.fillMaxWidth().heightIn(min = height),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (index == null) {
                    Column(Modifier.fillMaxWidth()) {
                        PeriodButton(period, compact = false, openPeriod)
                        // Roll totals only within a currency. Mixing old digits and a new unit is misleading.
                        key(data.currency) {
                            AnimatedAmount(total, label, style = amountStyle, singleLine = true)
                        }
                    }
                } else {
                    val point = data.spending[index]
                    val pattern = if (LocalDensity.current.fontScale > 1.15f) "dMMM" else "dMMMM"
                    val day = displayDay(range.start.shiftDays(index), pattern)
                    Readout(stringResource(R.string.overview_daily, day), point.daily.financeMoney(data.currency),
                        colors.outgoingOnHero, Modifier.weight(1f))
                    Readout(stringResource(R.string.overview_cumulative), point.cumulative.financeMoney(data.currency),
                        colors.onHero, Modifier.weight(1.1f))
                    PeriodButton(period, compact = true, openPeriod)
                }
            }
            Spacer(Modifier.height(10.dp))
            ExpenseChart(data.spending, data.currency, selected) { selected = it }
        }
        if (data.financePreview.isNotEmpty()) Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            TableHeader(false)
            data.financePreview.forEachIndexed { index, totals ->
                if (index != 0) HorizontalDivider(color = colors.border)
                key(totals.code) { FinanceAmounts(totals) }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .action(Action.COMPARE_EXPENSES, Placement.FINANCE_CARD) { navigate(OverviewTarget.Compare) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.BarChart, null, Modifier.size(20.dp), tint = colors.action)
            Text(stringResource(R.string.finance_compare_expenses), color = colors.action,
                style = MaterialTheme.typography.labelLarge)
        }
    }
}

// A calendar month is a label only. The series and feed still end on the actual selected day.
internal fun OverviewRange.labelPeriod(today: String): FinancePeriod {
    val month = start.endsWith("-01") && start.take(7) == end.take(7) &&
        (end == today || end.shiftDays(1).endsWith("-01"))
    return if (month) FinancePeriod(FinanceInterval.MONTH, start)
        else FinancePeriod(FinanceInterval.DATE_RANGE, start, end)
}

@Composable
private fun PeriodButton(period: FinancePeriod, compact: Boolean, open: () -> Unit) {
    val colors = bubbleColors()
    val title = stringResource(R.string.finance_period)
    val shape = if (compact) CircleShape else RoundedCornerShape(12.dp)
    val interactions = rememberButtonInteractions()
    val button = if (compact) Modifier.size(48.dp).buttonPressScale(interactions).border(1.dp, colors.heroBorder, shape)
        else Modifier.heightIn(min = 48.dp)
    Row(
        button.testTag("overviewPeriod").clip(shape).action(Action.CHOOSE_PERIOD, interactions = interactions, onClick = open),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (compact) {
            Icon(Icons.Outlined.DateRange, "$title, ${period.label(regionalDateLocale())}",
                Modifier.size(17.dp), tint = colors.heroMuted)
        } else {
            Text(stringResource(R.string.expenses), color = colors.heroMuted, style = MaterialTheme.typography.bodyMedium)
            Text("·", Modifier.padding(horizontal = 6.dp), color = colors.heroMuted)
            Box(Modifier.weight(1f, fill = false)) {
                CompositionLocalProvider(LocalContentColor provides colors.onHero) { FinancePeriodLabel(period, inline = true) }
            }
        }
        Icon(Icons.Default.KeyboardArrowDown, if (compact) null else title, Modifier.size(18.dp), tint = colors.onHero)
    }
}

@Composable
private fun Readout(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = bubbleColors().heroMuted, fontWeight = FontWeight.Medium,
            maxLines = 1, lineHeight = 18.sp, autoSize = MaxFirstTextAutoSize(9.sp, 14.sp))
        Text(value, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1,
            lineHeight = 32.sp, autoSize = MaxFirstTextAutoSize(9.sp, 27.sp))
    }
}

@Composable
internal fun DebtCard(totals: List<DebtListBalance>, show: (SurfaceName) -> Unit, navigate: (OverviewTarget) -> Unit) {
    BubbleGroup {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 12.dp)) {
            SectionHeader(Section.DEBTS, navigate) {
                CurrencySelector(stringResource(R.string.overview_currencies), false, show)
            }
            TableHeader(true)
            totals.take(2).forEachIndexed { index, balance ->
                if (index > 0) HorizontalDivider(Modifier.padding(top = 10.dp), color = bubbleColors().border)
                key(balance.currency) {
                    DebtAmounts(balance)
                    if (balance.payable.signum() != 0 || balance.receivable.signum() != 0) {
                        BalanceSplitTrack(
                            balance.receivable, BalanceDirection.Incoming,
                            balance.payable, BalanceDirection.Outgoing,
                            trackColor = bubbleColors().fill, onPaper = true,
                        )
                    }
                }
            }
        }
    }
}

private val debtColumns = listOf(BalanceDirection.Incoming, BalanceDirection.Outgoing)
private val financeColumns = listOf(BalanceDirection.Outgoing, BalanceDirection.Incoming)

@Composable
internal fun TableHeader(debt: Boolean) {
    Row(Modifier.heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        val muted = bubbleColors().muted
        Text(stringResource(R.string.settings_currency), Modifier.width(58.dp), color = muted,
            maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
        for (direction in if (debt) debtColumns else financeColumns) {
            val outgoing = direction == BalanceDirection.Outgoing
            val label = if (debt) {
                if (outgoing) R.string.show_negative else R.string.show_positive
            } else if (outgoing) R.string.expenses else R.string.revenues
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End)) {
                Icon(direction.icon, null,
                    Modifier.size(17.dp), tint = direction.onPaper())
                Text(stringResource(label), color = muted, textAlign = TextAlign.End, lineHeight = 16.sp,
                    maxLines = if (debt) 3 else 1, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
            }
        }
    }
}

@Composable
internal fun FinanceAmounts(row: CurrencyTotals, modifier: Modifier = Modifier) {
    AmountRow(row.code, row.expenses, row.income, financeColumns, modifier)
}

@Composable
internal fun DebtAmounts(balance: DebtListBalance, navigate: ((OverviewTarget) -> Unit)? = null, enabled: Boolean = true) {
    AmountRow(balance.currency, balance.payable.abs(), balance.receivable, debtColumns, navigate = navigate, enabled = enabled)
}

@Composable
private fun AmountRow(code: String, outgoing: BigDecimal, incoming: BigDecimal, columns: List<BalanceDirection>,
    modifier: Modifier = Modifier, navigate: ((OverviewTarget) -> Unit)? = null, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(code, Modifier.width(58.dp), fontWeight = FontWeight.SemiBold, color = bubbleColors().muted, fontSize = 14.sp)
        for (direction in columns) {
            val payable = direction == BalanceDirection.Outgoing
            val value = if (payable) outgoing else incoming
            val amount = value.moneyLabel(code)
            val description = stringResource(if (payable) R.string.show_negative else R.string.show_positive)
            val button = if (navigate == null) Modifier else Modifier
                .semantics { contentDescription = "$code · $description" }
                .clip(RoundedCornerShape(16.dp))
                .action(if (payable) Action.PAYABLE else Action.RECEIVABLE, enabled = enabled) {
                    navigate(OverviewTarget.Debts(code, if (payable) Filter.NEGATIVE else Filter.POSITIVE))
                }
            Box(Modifier.weight(1f).heightIn(min = 48.dp).then(button).padding(start = 5.dp), contentAlignment = Alignment.CenterEnd) {
                AnimatedAmount(value, amount, style = MaterialTheme.typography.titleMedium.copy(
                    color = bubbleColors().ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End))
            }
        }
    }
}
