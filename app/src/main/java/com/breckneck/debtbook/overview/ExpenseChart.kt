package com.breckneck.debtbook.overview

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

internal val chartLine = Color(0xFFDDF58A)

@Composable
internal fun ExpenseChart(series: SpendingSeries, code: String, selected: Int?, select: (Int?) -> Unit) {
    val colors = bubbleColors()
    val end = series.lastIndex
    val focus = remember { FocusRequester() }
    val events by rememberUpdatedState(LocalEvents.current)
    val update by rememberUpdatedState(select)
    val index = selected ?: end
    val point = series[index]
    val description = stringResource(R.string.overview_chart)
    val daily = stringResource(R.string.overview_daily, displayDay(series.range.start.shiftDays(index), "dMMMy"))
    val cumulative = stringResource(R.string.overview_cumulative)
    val previous = stringResource(R.string.finance_previous_day)
    val next = stringResource(R.string.finance_next_day)
    val reading = "$daily ${point.daily.financeMoney(code)}, $cumulative ${point.cumulative.financeMoney(code)}"
    fun step(target: Int): Boolean {
        if (target !in 0..end || target == selected) return false
        events?.press(Action.READ_CHART)
        select(target)
        return true
    }
    val stepSize = remember(series.total) {
        val total = series.total
        if (total.signum() == 0) BigDecimal.ONE else
            total.divide(3.toBigDecimal(), 1 - total.precision() + total.scale() + 1, RoundingMode.CEILING)
    }
    val locale = regionalDateLocale()
    val formatter = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 } }
    val line = chartLine
    val marked = rememberUpdatedState(selected)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(90.dp).testTag("overviewChart")
                .exposure(Action.READ_CHART)
                .semantics {
                    contentDescription = description
                    stateDescription = reading
                    progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..end.toFloat(), end - 1)
                    setProgress { step(it.roundToInt()) }
                    customActions = listOf(
                        CustomAccessibilityAction(previous) { step(index - 1) },
                        CustomAccessibilityAction(next) { step(index + 1) },
                    )
                }
                .focusRequester(focus)
                .onFocusChanged { if (!it.hasFocus) update(null) }
                .onKeyEvent {
                    if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                        Key.DirectionLeft -> step(index - 1)
                        Key.DirectionRight -> step(index + 1)
                        else -> false
                    }
                }.focusable()
                .pointerInput(series.range, code) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun position(x: Float) = (x / size.width * end).roundToInt().coerceIn(0, end)
                        var horizontal = false
                        var accepted = false
                        focus.requestFocus()
                        update(position(down.position.x))
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                val delta = change.position - down.position
                                if (!horizontal && delta.getDistance() > viewConfiguration.touchSlop) {
                                    if (abs(delta.y) >= abs(delta.x)) break
                                    horizontal = true
                                }
                                if (horizontal) change.consume()
                                update(position(change.position.x))
                                if (!change.pressed) {
                                    accepted = true
                                    events?.press(Action.READ_CHART)
                                    break
                                }
                            }
                        } finally {
                            if (!accepted) update(null)
                        }
                    }
                }
                .drawWithCache {
                    val max = stepSize.toDouble() * 3
                    fun offset(day: Int) = Offset(day.toFloat() / end * size.width,
                        size.height * (1 - (series[day].cumulative.toDouble() / max).toFloat()))
                    val path = Path()
                    val samples = minOf(end, size.width.toInt().coerceAtLeast(1))
                    for (i in 0..samples) {
                        val p = offset((end.toLong() * i / samples).toInt())
                        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    val fill = Path().apply {
                        addPath(path)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    val gradient = Brush.verticalGradient(listOf(line.copy(.28f), line.copy(.015f)))
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
                    onDrawBehind {
                        repeat(4) { i ->
                            val y = i * size.height / 3
                            drawLine(colors.heroBorder, Offset(0f,y), Offset(size.width,y), 1.dp.toPx(), pathEffect = dash)
                        }
                        drawPath(fill, gradient)
                        drawPath(path, line, style = Stroke(2.5.dp.toPx()))
                        val cursor = offset(marked.value ?: end)
                        if (marked.value != null) {
                            drawLine(colors.heroMuted, Offset(cursor.x, 0f), Offset(cursor.x, size.height),
                                1.dp.toPx(), pathEffect = dash)
                        }
                        drawCircle(line.copy(alpha = .20f), 9.5.dp.toPx(), cursor)
                        drawCircle(line, 4.5.dp.toPx(), cursor)
                    }
                })
            Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                for (i in 0..minOf(end, 4)) {
                    val day = series.range.start.shiftDays((end.toLong() * i / minOf(end,4)).toInt())
                    Text(displayDay(day, if (i == 0 || i == minOf(end, 4)) "dMMM" else "d"),
                        color = colors.heroMuted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        Column(Modifier.height(106.dp).widthIn(max = 78.dp), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End) {
            for (i in 3 downTo 0) Text(formatter.format(stepSize * i.toBigDecimal()),
                color = colors.heroMuted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                autoSize = com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize(8.sp,11.sp))
        }
    }
}
