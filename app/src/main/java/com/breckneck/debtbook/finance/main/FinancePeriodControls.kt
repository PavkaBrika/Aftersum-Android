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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Surface
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.util.LedgerDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale

@Composable
internal fun FinancePeriodControls(
    period: FinancePeriod,
    onStep: (Int) -> Unit,
    onSelectPeriod: () -> Unit,
    onReset: (FinancePeriod) -> Unit,
    currency: String? = null,
) {
    val colors = bubbleColors()
    val today = LedgerDate.today()
    val border = BorderStroke(1.dp, colors.border)
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface({ onStep(-1) }, Modifier.size(48.dp), shape = shape, border = border,
            color = colors.paper, contentColor = colors.ink) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.finance_previous),
                Modifier.padding(12.dp))
        }
        Surface(Modifier.weight(1f), shape = shape, border = border, color = colors.paper, contentColor = colors.ink) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onSelectPeriod)
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.DateRange, null, Modifier.size(17.dp), tint = colors.muted)
                    PeriodLabel(period, currency)
                }
                if (!period.isCurrent(today)) {
                    IconButton({ onReset(period.atToday(LedgerDate.today())) }, Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.Refresh, stringResource(R.string.finance_current_period), Modifier.size(20.dp))
                    }
                }
            }
        }
        Surface({ onStep(1) }, Modifier.size(48.dp), shape = shape, border = border,
            color = colors.paper, contentColor = colors.ink) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.finance_next),
                Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun PeriodLabel(period: FinancePeriod, currency: String?) {
    val locale = regionalDateLocale()
    val label = remember(period, locale, currency) {
        val days = period.days()
        PeriodLabelContent(period.label(locale) + (currency?.let { " · $it" } ?: ""), days.start, days.endInclusive)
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
        Text(shown.text, textAlign = TextAlign.Center, maxLines = 2,
            style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
            autoSize = TextAutoSize.StepBased(10.sp, 14.sp))
    }
}

private data class PeriodLabelContent(val text: String, val start: String, val end: String)
