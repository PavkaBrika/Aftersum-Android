package com.breckneck.debtbook.finance.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate

@Composable
internal fun FinancePeriodControls(
    period: FinancePeriod,
    onStep: (Int) -> Unit,
    onSelectPeriod: () -> Unit,
    onReset: (FinancePeriod) -> Unit,
) {
    val colors = bubbleColors()
    val today = LedgerDate.today()
    val border = BorderStroke(1.dp, colors.border)
    val shape = RoundedCornerShape(24.dp)
    FinancePeriodStepper(onStep) {
        Surface(Modifier.weight(1f), shape = shape, border = border, color = colors.paper, contentColor = colors.ink) {
            val reset = !period.isCurrent(today)
            Box(Modifier.height(48.dp)) {
                Box(
                    Modifier.fillMaxSize().padding(end = if (reset) 48.dp else 0.dp)
                        .clickable(role = Role.Button, onClick = onSelectPeriod),
                ) {
                    Icon(Icons.Outlined.DateRange, null,
                        Modifier.align(Alignment.CenterStart).padding(start = 14.dp).size(17.dp), tint = colors.muted)
                    Box(Modifier.fillMaxSize().padding(start = 48.dp, end = if (reset) 0.dp else 48.dp),
                        contentAlignment = Alignment.Center) {
                        PeriodLabel(period)
                    }
                }
                if (reset) {
                    IconButton({ onReset(period.atToday(LedgerDate.today())) },
                        Modifier.align(Alignment.CenterEnd).size(48.dp)) {
                        Icon(Icons.Outlined.Refresh, stringResource(R.string.finance_current_period), Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun FinancePeriodStepper(
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    previousEnabled: Boolean = true,
    nextEnabled: Boolean = true,
    previousLabel: String = stringResource(R.string.finance_previous),
    nextLabel: String = stringResource(R.string.finance_next),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = bubbleColors()
    val border = BorderStroke(1.dp, colors.border)
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface({ onStep(-1) }, Modifier.size(48.dp), enabled = previousEnabled, shape = shape, border = border,
            color = colors.paper, contentColor = colors.ink) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, previousLabel,
                Modifier.padding(12.dp))
        }
        content()
        Surface({ onStep(1) }, Modifier.size(48.dp), enabled = nextEnabled, shape = shape, border = border,
            color = colors.paper, contentColor = colors.ink) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, nextLabel,
                Modifier.padding(12.dp))
        }
    }
}

@Composable
internal fun PeriodLabel(period: FinancePeriod) {
    val locale = regionalDateLocale()
    val label = remember(period, locale) {
        val days = period.days()
        val full = period.label(locale)
        val visible = when {
            locale.language == "ru" && period.interval in listOf(FinanceInterval.DATE_RANGE, FinanceInterval.WEEK) -> {
                fun short(day: String) = day.takeLast(2) + "." + day.substring(5, 7)
                val start = days.start
                val end = days.endInclusive
                if (start.take(4) == end.take(4)) "${short(start)}–${short(end)} ${end.take(4)}"
                else "${short(start)}.${start.substring(2, 4)} – ${short(end)}.${end.substring(2, 4)}"
            }
            locale.language == "ru" && period.interval == FinanceInterval.MONTH ->
                full.removeSuffix(" г.").replaceFirstChar { it.titlecase(locale) }
            else -> full
        }
        PeriodLabelContent(full, visible, days.start, days.endInclusive)
    }
    val slideDistance = with(LocalDensity.current) { 12.dp.roundToPx() }
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) slideDistance else -slideDistance
    AnimatedContent(
        targetState = label,
        modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(label.text) },
        contentAlignment = Alignment.Center,
        contentKey = { it.text },
        transitionSpec = {
            val earlier = targetState.start < initialState.start ||
                (targetState.start == initialState.start && targetState.end < initialState.end)
            val offset = if (earlier) -forward else forward
            (slideInHorizontally(tween(180)) { offset } + fadeIn(tween(180))) togetherWith
                (slideOutHorizontally(tween(180)) { -offset } + fadeOut(tween(180)))
        },
        label = "Period",
    ) { shown ->
        Text(shown.visible, textAlign = TextAlign.Center, maxLines = 2,
            style = MaterialTheme.typography.titleSmall,
            autoSize = TextAutoSize.StepBased(10.sp, 14.sp))
    }
}

private data class PeriodLabelContent(val text: String, val visible: String, val start: String, val end: String)
