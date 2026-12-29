package com.breckneck.debtbook.finance.main

import android.text.format.DateFormat
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.finance.FinanceTracking
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal
import java.math.MathContext
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.TimeZone

@Composable
internal fun AnalyticsWeeklyChart(
    weeks: List<AnalyticsWeek>,
    selected: AnalyticsWeek?,
    currency: String,
    onSelect: (AnalyticsWeek?) -> Unit,
    tracking: FinanceTracking,
    modifier: Modifier = Modifier,
) {
    if (weeks.isEmpty()) return
    val palette = bubbleBalancePalette()
    val periodIncome = remember(weeks) { weeks.sumOf { it.income } }
    val periodExpenses = remember(weeks) { weeks.sumOf { it.expenses } }
    val income = selected?.income ?: periodIncome
    val expenses = selected?.expenses ?: periodExpenses
    val limit = remember(weeks) { weeklyAxisLimit(weeks.maxOf { maxOf(it.income, it.expenses) }) }
    val haptic = LocalHapticFeedback.current
    fun choose(week: AnalyticsWeek?, action: EntryAction) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        tracking.pressed(action)
        onSelect(week)
    }

    Surface(
        modifier.fillMaxWidth().testTag("financeWeeks"),
        shape = RoundedCornerShape(20.dp),
        color = palette.container,
        contentColor = palette.content,
    ) {
        val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() <= 355.dp }
        Column(Modifier.padding(horizontal = if (compact) 10.dp else 14.dp).padding(top = 12.dp, bottom = 13.dp)) {
            val balance = income - expenses
            val formatted = balance.moneyLabel(currency, signed = true)
            val balanceStyle = MaterialTheme.typography.headlineSmall.bubbleAmount()
                .copy(fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-1).sp)
            val measurer = rememberTextMeasurer()
            val balanceWidth = measurer.measure(formatted.text, balanceStyle.copy(fontSize = 12.sp)).size.width
            // Measure the localized reset action first. Let a long balance use the entire next line
            // without replacing AnimatedAmount when the selected week changes.
            Layout(
                modifier = Modifier.fillMaxWidth().animateContentSize(),
                content = {
                    AnimatedContent(
                        selected?.period, contentKey = { it != null }, label = "Week heading",
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    ) { period ->
                        if (period == null) {
                            Text(stringResource(R.string.finance_period_total), color = palette.muted,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 22.sp))
                        } else FinancePeriodLabel(period, inline = true)
                    }
                    BoxWithConstraints {
                        val wrap = balanceWidth > constraints.maxWidth
                        AnimatedAmount(
                            balance, formatted, singleLine = !wrap,
                            style = if (wrap) MaterialTheme.typography.titleMedium.bubbleAmount() else balanceStyle,
                        )
                    }
                    Box {
                        ResetWeekButton(selected != null, palette, tracking) {
                            choose(null, EntryAction.CLEAR_CHART_WEEK_BUTTON)
                        }
                    }
                },
            ) { children, constraints ->
                val width = constraints.maxWidth
                val loose = constraints.copy(minWidth = 0)
                val reset = children[2].measure(loose)
                val besideReset = loose.copy(maxWidth = width - reset.width)
                val title = children[0].measure(besideReset)
                val stacked = balanceWidth > besideReset.maxWidth
                val amount = children[1].measure(if (stacked) loose else besideReset)
                val amountY = if (stacked) maxOf(title.height, reset.height) else title.height
                val height = maxOf(amountY + amount.height, reset.height)
                layout(width, height) {
                    val top = if (stacked) 0 else (height - amountY - amount.height) / 2
                    title.placeRelative(0, if (stacked) (amountY - title.height) / 2 else top)
                    amount.placeRelative(0, top + amountY)
                    reset.placeRelative(width - reset.width, ((if (stacked) amountY else height) - reset.height) / 2)
                }
            }
            WeekColumns(weeks, selected, currency, limit, tracking, ::choose)
            WeekTotals(
                BalanceFlow(stringResource(R.string.revenues), income, income.moneyLabel(currency), BalanceDirection.Incoming),
                BalanceFlow(stringResource(R.string.expenses), expenses, expenses.moneyLabel(currency), BalanceDirection.Outgoing),
                palette.muted,
            )
        }
    }
}

@Composable
private fun ResetWeekButton(visible: Boolean, palette: BubbleBalancePalette, tracking: FinanceTracking, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = .94f) + expandHorizontally(),
        exit = fadeOut() + scaleOut(targetScale = .94f) + shrinkHorizontally(),
    ) {
        val interactions = rememberButtonInteractions()
        TextButton(
            onClick = onClick,
            modifier = Modifier
                .testTag("financeWeekReset")
                .widthIn(max = 120.dp)
                .then(tracking.visible(EntryAction.CLEAR_CHART_WEEK_BUTTON, visible))
                .buttonPressScale(interactions),
            enabled = visible,
            interactionSource = interactions,
            colors = ButtonDefaults.textButtonColors(
                contentColor = palette.content, containerColor = palette.content.copy(alpha = .1f),
            ),
            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(stringResource(R.string.finance_chart_all_period), Modifier.weight(1f, false),
                style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.Close, null, Modifier.size(14.dp))
        }
    }
}

@Composable
private fun WeekTotals(income: BalanceFlow, expenses: BalanceFlow, muted: Color) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium
    val valueStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val minimum = valueStyle.copy(fontSize = 12.sp, fontFeatureSettings = "tnum")
    val flows = listOf(income, expenses)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp).animateContentSize()) {
        val density = LocalDensity.current
        val available = constraints.maxWidth
        val half = (available - with(density) { 10.dp.roundToPx() }) / 2
        val iconWidth = with(density) { 20.dp.roundToPx() }
        val stack = flows.any { flow ->
            measurer.measure(flow.label, labelStyle).size.width + iconWidth > half ||
                measurer.measure(flow.formattedAmount.text, minimum).size.width > half
        }
        if (stack) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                flows.forEach { flow ->
                    val fits = measurer.measure(flow.formattedAmount.text, minimum).size.width <= available
                    BalanceFlowValue(flow, muted, Modifier.fillMaxWidth(), valueStyle, singleLineAmount = fits)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                flows.forEach { BalanceFlowValue(it, muted, Modifier.weight(1f), valueStyle, singleLineAmount = true) }
            }
        }
    }
}

private val plotHeight = 101.dp
private val tickHeight = 24.dp

@Composable
private fun WeekColumns(
    weeks: List<AnalyticsWeek>,
    selected: AnalyticsWeek?,
    currency: String,
    limit: BigDecimal,
    tracking: FinanceTracking,
    choose: (AnalyticsWeek?, EntryAction) -> Unit,
) {
    val palette = bubbleBalancePalette()
    val locale = regionalDateLocale()
    val start = weeks.first().period.day
    val end = weeks.last().period.endDay
    val singleMonth = start.take(7) == end.take(7)
    val date = remember(locale, start, end) {
        val pattern = when {
            singleMonth -> "d"
            start.take(4) == end.take(4) -> DateFormat.getBestDateTimePattern(locale, "MMMd")
            else -> DateFormat.getBestDateTimePattern(locale, "yyMd")
        }
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone("UTC") }
    }
    val ticks = remember(limit, currency, MoneyRegion.locale) {
        listOf(limit, limit.divide(2.toBigDecimal()), BigDecimal.ZERO).map { value ->
            val exact = MoneyDisplay.formatExact(value, currency, MoneyRegion.locale)
            if (exact.length <= 8) exact else DecimalFormat("0.#E0", DecimalFormatSymbols(MoneyRegion.locale)).format(value)
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Column(
            Modifier.widthIn(min = 41.dp, max = 56.dp).height(plotHeight + tickHeight).padding(end = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            ticks.forEach { tick ->
                Box(Modifier.height(tickHeight), contentAlignment = Alignment.CenterStart) {
                    Text(tick, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal,
                        color = palette.muted, maxLines = 1,
                        autoSize = MaxFirstTextAutoSize(8.sp, 11.sp))
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val fontScale = LocalDensity.current.fontScale
            // Six date ranges still fit on a 320 dp phone at 1.3×. The entire column is tappable.
            val minimumWidth = if (singleMonth) 34.dp * maxOf(1f, fontScale / 1.3f) else 66.dp * maxOf(1f, fontScale)
            val scrollable = maxWidth < minimumWidth * weeks.size
            // Allocate whole pixels to prevent a fractional extra column from stealing pager swipes.
            val baseWidth = constraints.maxWidth / weeks.size
            val remainder = constraints.maxWidth % weeks.size
            val scroll = rememberLazyListState(
                initialFirstVisibleItemIndex = if (selected == null) 0 else weeks.indexOf(selected).coerceAtLeast(0),
            )
            val dashSize = with(LocalDensity.current) { 3.dp.toPx() }
            val dash = remember(dashSize) { PathEffect.dashPathEffect(floatArrayOf(dashSize, dashSize)) }
            LazyRow(
                state = scroll,
                userScrollEnabled = scrollable,
                modifier = Modifier.fillMaxWidth().drawBehind {
                    for (line in 0..2) {
                        val y = (tickHeight + plotHeight * line).toPx() / 2
                        drawLine(palette.border, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                    }
                },
            ) {
                items(weeks.size, key = { weeks[it].period.day }) { i ->
                    val week = weeks[i]
                    val period = week.period
                    val width = if (scrollable) minimumWidth else with(LocalDensity.current) {
                        (baseWidth + if (i < remainder) 1 else 0).toDp()
                    }
                    val label = remember(period, date) {
                        val first = LedgerDate.display(period.day, date)
                        if (singleMonth && period.endDay != period.day) first + "–" + LedgerDate.display(period.endDay, date)
                        else first
                    }
                    val dateRange = remember(period, locale) { period.label(locale) }
                    val description = "$dateRange, ${stringResource(R.string.revenues)} ${week.income.financeMoney(currency)}, " +
                        "${stringResource(R.string.expenses)} ${week.expenses.financeMoney(currency)}"
                    val active = selected?.period == period
                    val action = if (active) EntryAction.CLEAR_CHART_WEEK_BAR else EntryAction.SELECT_CHART_WEEK
                    WeekPair(
                        week, label, limit, active, selected != null && !active, barWidth = minOf(14.dp, width * .32f),
                        modifier = Modifier
                            .width(width)
                            .testTag("financeWeek-${period.day}")
                            .then(tracking.visible(action))
                            .semantics { contentDescription = description },
                        onClick = { choose(if (active) null else week, action) },
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekPair(
    week: AnalyticsWeek,
    label: String,
    limit: BigDecimal,
    active: Boolean,
    dimmed: Boolean,
    barWidth: Dp,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val palette = bubbleBalancePalette()
    val background by animateColorAsState(
        palette.content.copy(alpha = if (active) .13f else 0f), tween(180), label = "Week selection",
    )
    val opacity by animateFloatAsState(if (dimmed) .46f else 1f, tween(180), label = "Week emphasis")
    val interactions = rememberButtonInteractions()
    Column(
        modifier.padding(top = tickHeight / 2)
            .buttonPressScale(interactions)
            .clip(RoundedCornerShape(7.dp))
            .background(background)
            .selectable(active, interactions, ripple(), role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.height(plotHeight).graphicsLayer { alpha = opacity },
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            WeekBar(week.income, limit, BalanceDirection.Incoming.onHero(), barWidth)
            WeekBar(week.expenses, limit, BalanceDirection.Outgoing.onHero(), barWidth)
        }
        Text(
            label, Modifier.padding(start = 2.dp, end = 2.dp, top = 7.dp).clearAndSetSemantics { },
            style = MaterialTheme.typography.labelMedium, maxLines = 1, autoSize = MaxFirstTextAutoSize(8.sp, 12.sp),
            color = if (active) palette.content else palette.muted,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun WeekBar(amount: BigDecimal, limit: BigDecimal, color: Color, width: Dp) {
    val fraction = remember(amount, limit) { amount.divide(limit, MathContext.DECIMAL64).toFloat() }
    val height by rememberAnimatedProgress(fraction)
    Spacer(
        Modifier.width(width).fillMaxHeight(height)
            .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 1.dp, bottomEnd = 1.dp)),
    )
}
