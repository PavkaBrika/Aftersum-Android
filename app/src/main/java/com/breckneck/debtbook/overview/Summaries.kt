package com.breckneck.debtbook.overview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BubbleBalanceCurrencyButton
import com.breckneck.debtbook.core.ui.components.BubbleBalancePalette
import com.breckneck.debtbook.core.ui.components.bubbleBalancePalette
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.main.DebtListBalance
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinancePeriodLabel
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.label
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.Filter
import java.math.BigDecimal
import java.math.RoundingMode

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
    val period = FinancePeriod(FinanceInterval.DATE_RANGE, range.start, range.end)
    var selected by remember(range, data.currency) { mutableStateOf<Int?>(null) }
    BubbleGroup {
        Column(Modifier.background(colors.hero, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 12.dp)) {
            SectionHeader(Section.FINANCES, navigate, color = colors.onHero) {
                CurrencySelector(data.currency, true, show)
            }
            val index = selected
            // Reserve the same space for both modes. Scrubbing must not move the plot under the finger.
            val height = with(LocalDensity.current) { 66.sp.toDp() }
            Row(Modifier.fillMaxWidth().heightIn(min = height),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (index == null) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.expenses), color = colors.heroMuted, fontSize = 14.sp, lineHeight = 18.sp)
                        val total = data.spending.total
                        val style = MaterialTheme.typography.headlineLarge.copy(color = colors.onHero, fontWeight = FontWeight.SemiBold)
                        // Roll totals only within a currency. Mixing old digits and a new unit is misleading.
                        key(data.currency) {
                            AnimatedAmount(total, total.financeMoney(data.currency), style = style, singleLine = true)
                        }
                    }
                } else {
                    val point = data.spending[index]
                    val pattern = if (LocalDensity.current.fontScale > 1.15f) "dMMM" else "dMMMM"
                    val day = displayDay(range.start.shiftDays(index), pattern)
                    Readout(stringResource(R.string.overview_daily, day), point.daily.financeMoney(data.currency),
                        chartLine, Modifier.weight(1f))
                    Readout(stringResource(R.string.overview_cumulative), point.cumulative.financeMoney(data.currency),
                        colors.onHero, Modifier.weight(1.1f))
                }
                val compact = index != null
                val width = if (compact) Modifier.width(48.dp) else Modifier.weight(1.15f)
                PeriodButton(period, compact, width) {
                    selected = null
                    show(SurfaceName.OVERVIEW_PERIOD)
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
    }
}

@Composable
private fun PeriodButton(period: FinancePeriod, compact: Boolean, modifier: Modifier, open: () -> Unit) {
    val colors = bubbleColors()
    val title = stringResource(R.string.finance_period)
    val description = if (compact) "$title, ${period.label(regionalDateLocale())}" else title
    Row(
        modifier.heightIn(min = 48.dp).testTag("overviewPeriod")
            .clip(CircleShape).border(1.dp, colors.heroBorder, CircleShape)
            .action(Action.CHOOSE_PERIOD, onClick = open)
            .padding(horizontal = if (compact) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.DateRange, description, Modifier.size(17.dp), tint = colors.heroMuted)
        if (compact) {
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(15.dp), tint = colors.onHero)
        } else {
            Spacer(Modifier.width(6.dp))
            CompositionLocalProvider(LocalContentColor provides colors.onHero) { FinancePeriodLabel(period) }
        }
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
                key(balance.currency) { DebtAmounts(balance) }
                val total = balance.receivable + balance.payable.abs()
                if (total.signum() > 0) {
                    val fraction by animateFloatAsState(balance.payable.abs().divide(total, 8, RoundingMode.HALF_UP).toFloat(), tween(360))
                    LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth().height(7.dp), color = bubbleColors().danger,
                        trackColor = bubbleColors().action, gapSize = 0.dp, drawStopIndicator = {})
                }
            }
        }
    }
}

@Composable
internal fun TableHeader(debt: Boolean) {
    Row(Modifier.heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        val muted = bubbleColors().muted
        Text(stringResource(R.string.settings_currency), Modifier.width(58.dp), color = muted,
            maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
        for (outgoing in listOf(true, false)) {
            val label = if (debt) {
                if (outgoing) R.string.show_negative else R.string.show_positive
            } else if (outgoing) R.string.expenses else R.string.revenues
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End)) {
                Icon(if (outgoing) Icons.Outlined.NorthEast else Icons.Outlined.SouthWest, null,
                    Modifier.size(17.dp), tint = if (outgoing) bubbleColors().danger else bubbleColors().action)
                Text(stringResource(label), color = muted, textAlign = TextAlign.End, lineHeight = 16.sp,
                    maxLines = if (debt) 3 else 1, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
            }
        }
    }
}

@Composable
internal fun FinanceAmounts(row: CurrencyTotals, modifier: Modifier = Modifier) {
    AmountRow(row.code, row.expenses, row.income, modifier)
}

@Composable
internal fun DebtAmounts(balance: DebtListBalance, navigate: ((OverviewTarget) -> Unit)? = null, enabled: Boolean = true) {
    AmountRow(balance.currency, balance.payable.abs(), balance.receivable, navigate = navigate, enabled = enabled)
}

@Composable
private fun AmountRow(code: String, outgoing: BigDecimal, incoming: BigDecimal,
    modifier: Modifier = Modifier, navigate: ((OverviewTarget) -> Unit)? = null, enabled: Boolean = true) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(code, Modifier.width(58.dp), fontWeight = FontWeight.SemiBold, color = bubbleColors().muted, fontSize = 14.sp)
        for (payable in listOf(true, false)) {
            val value = if (payable) outgoing else incoming
            val amount = value.financeMoney(code)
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
