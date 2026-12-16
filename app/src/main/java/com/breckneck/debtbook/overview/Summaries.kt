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
import androidx.compose.ui.platform.LocalContext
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
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.main.DebtListBalance
import com.breckneck.debtbook.finance.financeMoney
import android.text.format.DateUtils
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Formatter
import com.breckneck.deptbook.domain.util.Filter
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
private fun CurrencySelector(label: String, finance: Boolean, show: (SurfaceName) -> Unit) {
    val colors = bubbleColors()
    val ink = if (finance) colors.onHero else colors.ink
    val border = if (finance) colors.heroBorder else colors.border
    Box(Modifier.heightIn(min = 48.dp).action(if (finance) Action.FINANCE_CURRENCIES else Action.DEBT_CURRENCIES) {
        show(if (finance) SurfaceName.OVERVIEW_FINANCES else SurfaceName.OVERVIEW_DEBTS)
    }, contentAlignment = Alignment.Center) {
        Row(Modifier.border(1.dp, border, CircleShape).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp), tint = ink)
        }
    }
}

@Composable
internal fun FinanceCard(data: OverviewData, show: (SurfaceName) -> Unit, navigate: (OverviewTarget) -> Unit) {
    val colors = bubbleColors()
    val range = data.range
    val locale = regionalDateLocale()
    val context = LocalContext.current
    val label = remember(range, locale) {
        Formatter(locale).use { formatter ->
            DateUtils.formatDateRange(context, formatter, LedgerDate.pickerMillis(range.start),
                LedgerDate.pickerMillis(range.end) + 43_200_000L,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH, "UTC").toString()
        }
    }
    var selected by remember(range, data.currency) { mutableStateOf<Int?>(null) }
    BubbleGroup {
        Column(Modifier.background(colors.hero, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 12.dp)) {
            SectionHeader(Section.FINANCES, navigate, color = colors.onHero) {
                CurrencySelector(data.currency, true, show)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1.4f)) {
                    val index = selected
                    val style = MaterialTheme.typography.headlineLarge.copy(color = colors.onHero, fontWeight = FontWeight.SemiBold)
                    // Both readings reserve the same space even with a large system font.
                    Column(Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { 76.sp.toDp() }),
                        verticalArrangement = Arrangement.Center) {
                        if (index == null) {
                            Text(stringResource(R.string.expenses), color = colors.heroMuted, fontSize = 14.sp)
                            val total = data.spending.total
                            AnimatedAmount(total, total.financeMoney(data.currency), style = style, singleLine = true)
                        } else {
                            val point = data.spending[index]
                            val day = displayDay(range.start.shiftDays(index), "dMMM")
                            Readout(stringResource(R.string.overview_daily, day), point.daily.financeMoney(data.currency))
                            Readout(stringResource(R.string.overview_cumulative), point.cumulative.financeMoney(data.currency))
                        }
                    }
                }
                Row(Modifier.weight(1f).heightIn(min = 48.dp).testTag("overviewPeriod").action(Action.CHOOSE_PERIOD) {
                    selected = null
                    show(SurfaceName.OVERVIEW_PERIOD)
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    Icon(Icons.Outlined.DateRange, null, Modifier.size(16.dp), tint = colors.onHero)
                    Text(label, Modifier.weight(1f, false).padding(horizontal = 3.dp), color = colors.onHero,
                        fontSize = 13.sp, lineHeight = 16.sp, textAlign = TextAlign.End)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(15.dp), tint = colors.onHero)
                }
            }
            Spacer(Modifier.height(10.dp))
            ExpenseChart(data.spending, data.currency, selected) { selected = it }
        }
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)) {
            TableHeader(false)
            data.financeTotals.take(2).forEachIndexed { index, totals ->
                if (index != 0) HorizontalDivider(color = colors.border)
                FinanceAmounts(totals)
            }
        }
    }
}

@Composable
private fun Readout(label: String, value: String) {
    Text(label, color = bubbleColors().heroMuted, maxLines = 1, lineHeight = 16.sp, autoSize = MaxFirstTextAutoSize(9.sp, 13.sp))
    Text(value, color = bubbleColors().onHero, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = 20.sp,
        autoSize = MaxFirstTextAutoSize(9.sp, 17.sp))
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
                DebtAmounts(balance)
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
        Text(stringResource(R.string.settings_currency), Modifier.width(58.dp), color = muted, fontSize = 13.sp)
        for (outgoing in listOf(true, false)) {
            val label = if (debt) {
                if (outgoing) R.string.show_negative else R.string.show_positive
            } else if (outgoing) R.string.expenses else R.string.revenues
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End)) {
                Icon(if (outgoing) Icons.Outlined.NorthEast else Icons.Outlined.SouthWest, null,
                    Modifier.size(17.dp), tint = if (outgoing) bubbleColors().danger else bubbleColors().action)
                Text(stringResource(label), color = muted, fontSize = 13.sp, textAlign = TextAlign.End)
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
