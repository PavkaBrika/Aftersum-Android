package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal class RingSelection {
    var expanded by mutableStateOf(false)
    var categoryId by mutableStateOf<Int?>(null)
}

@Composable
internal fun rememberRingSelection(vararg keys: Any) = rememberSaveable(
    *keys,
    saver = androidx.compose.runtime.saveable.listSaver<RingSelection, Any?>(
        save = { listOf(it.expanded, it.categoryId) },
        restore = { RingSelection().apply { expanded = it[0] as Boolean; categoryId = it[1] as Int? } },
    ),
) { RingSelection() }

@Composable
internal fun AnalyticsChart(
    totals: FinanceTotals,
    currency: String,
    tracking: FinanceTracking,
    onCategory: (FinanceCategory) -> Unit,
    modifier: Modifier = Modifier,
    selection: RingSelection = rememberRingSelection(totals),
) {
    val colors = bubbleColors()
    val haptic = LocalHapticFeedback.current
    val locale = regionalDateLocale()
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 } }
    val overview = remember(totals, colors.muted) { totals.ringLayout(false, colors.muted) }
    if (overview.slices.isEmpty()) return
    val operationCount = remember(totals) { totals.categories.sumOf { it.operationCount } }
    val expanded = overview.grouped && selection.expanded
    fun changeGroup(show: Boolean, action: EntryAction) {
        if (show == selection.expanded) return
        tracking.pressed(action)
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        selection.categoryId = null
        selection.expanded = show
    }
    fun select(row: CategoryTotal, marker: Boolean) {
        val clear = row.category.id == selection.categoryId
        tracking.pressed(chartCategoryAction(marker, clear))
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        selection.categoryId = if (clear) null else row.category.id
    }
    AnimatedContent(
        targetState = expanded,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(200)) + scaleIn(tween(210), .96f)) togetherWith
                (fadeOut(tween(125)) + scaleOut(tween(150), .96f))
        },
        label = "Small categories",
    ) { detail ->
        val layout = if (detail) remember(overview) { totals.ringLayout(true, colors.muted) } else overview
        val selected = layout.slices.firstOrNull { it.row != null && it.row.category.id == selection.categoryId }?.row
        val visibleTracking = tracking.forPage(detail == expanded)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            RingDisk(
                layout, selected, visibleTracking,
                onSlice = { row ->
                    if (row == null) changeGroup(true, EntryAction.EXPAND_CATEGORIES_RING)
                    else select(row, false)
                },
            ) {
                val expenses = totals.categories.first().category.state == FinanceCategoryState.EXPENSE
                val amount = selected?.amount ?: if (detail) layout.smallTotal else totals.total
                val title = selected?.category?.localizedName() ?: if (detail) {
                    pluralStringResource(R.plurals.finance_chart_categories, layout.small.size, layout.small.size)
                } else stringResource(if (expenses) R.string.expenses else R.string.revenues)
                val caption = if (selected == null && !detail) {
                    pluralStringResource(R.plurals.finance_chart_operations, operationCount, operationCount)
                } else stringResource(
                    if (expenses) R.string.finance_chart_expense_share else R.string.finance_chart_income_share,
                    percent.chartShare(amount, totals.total),
                )
                val label = amount.moneyLabel(currency)
                val style = MaterialTheme.typography.titleLarge.copy(
                    color = colors.ink, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold,
                )
                val minWidth = rememberTextMeasurer().measure(label.text, style.copy(fontSize = 8.sp)).size.width
                val wrap = with(LocalDensity.current) { minWidth.toDp() > 114.dp }
                val showBadge = detail && selected != null && !wrap && LocalDensity.current.fontScale <= 1.15f
                if (showBadge) CategoryBadge(selected.category, Modifier.size(28.dp).clearAndSetSemantics {})
                Text(title, color = colors.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, autoSize = MaxFirstTextAutoSize(10.sp, 14.sp))
                if (wrap) {
                    Text(label.text, style = style.copy(lineHeight = 15.sp), textAlign = TextAlign.Center,
                        maxLines = 2, autoSize = MaxFirstTextAutoSize(8.sp, 13.sp))
                } else AnimatedAmount(amount, label, singleLine = true, style = style)
                Text(caption, color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 12.sp))
            }
            if (layout.small.isNotEmpty()) {
                RingMarkers(
                    layout, detail, selected, totals.total, percent, currency, visibleTracking,
                    onGroup = ::changeGroup, onPick = { select(it, true) }, onCategory = onCategory,
                )
            }
        }
    }
}

private const val InnerRatio = .66f

@Composable
private fun RingDisk(
    layout: AnalyticsRingLayout,
    selected: CategoryTotal?,
    tracking: FinanceTracking,
    onSlice: (CategoryTotal?) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = bubbleColors().ink
    val background = bubbleColors().background
    val title = stringResource(R.string.finance_category_shares)
    val next = stringResource(R.string.finance_next_sector)
    val slices = layout.slices
    val group = slices.lastOrNull()?.takeIf { it.row == null }
    val offset = (group?.sweep ?: 0f) / 2f
    val current = slices.indexOfFirst { it.row != null && it.row.category.id == selected?.category?.id }
    val pick by rememberUpdatedState(onSlice)
    val diameter = if (layout.small.isEmpty()) 256.dp else 222.dp
    Box(
        Modifier.size(diameter)
            .then(tracking.visible(EntryAction.EXPAND_CATEGORIES_RING, group != null))
            .then(tracking.visible(EntryAction.SELECT_RING_CATEGORY, slices.any { it.row != null && it.row != selected }))
            .then(tracking.visible(EntryAction.CLEAR_RING_CATEGORY, selected != null))
            .semantics(mergeDescendants = true) {
                text = AnnotatedString(title)
                liveRegion = LiveRegionMode.Polite
                customActions = listOf(CustomAccessibilityAction(next) {
                    pick(slices[(current + 1) % slices.size].row)
                    true
                })
            }
            .pointerInput(slices) {
                detectTapGestures { tap ->
                    val p = tap - Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) / 2f - 9.dp.toPx()
                    if (p.getDistance() !in (radius * InnerRatio - 5.dp.toPx())..(radius + 5.dp.toPx())) {
                        return@detectTapGestures
                    }
                    val angle = (atan2(p.y, p.x) * 180f / PI.toFloat() + 450f - offset) % 360f
                    val slice = slices.firstOrNull { angle < it.start + it.sweep } ?: slices.last()
                    pick(slice.row)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val focus by androidx.compose.animation.core.animateFloatAsState(
            if (current >= 0) 1f else 0f, tween(160), label = "Sector focus",
        )
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2 - 9.dp.toPx()
            val stroke = radius * (1 - InnerRatio)
            val mid = radius - stroke / 2
            val origin = center - Offset(mid, mid)
            val bounds = Size(mid * 2, mid * 2)
            slices.forEachIndexed { index, slice ->
                // Keep the exact angle of narrow slices. A decorative gap must never consume one.
                val previous = slices[(index + slices.lastIndex) % slices.size]
                val following = slices[(index + 1) % slices.size]
                val gap = if (slices.size > 1 && slice.sweep >= 18f) .85f else 0f
                val left = if (previous.sweep >= 18f) gap else 0f
                val right = if (following.sweep >= 18f) gap else 0f
                val color = if (index == current) slice.color else slice.color.copy(alpha = 1f - .22f * focus)
                drawArc(color, slice.start + offset - 90f + left, slice.sweep - left - right,
                    false, origin, bounds, style = Stroke(stroke))
            }
            if (current >= 0) rotate(slices[current].middle + offset) {
                val y = center.y - radius
                val arrow = Path().apply {
                    moveTo(center.x - 5.dp.toPx(), y - 8.dp.toPx())
                    lineTo(center.x + 5.dp.toPx(), y - 8.dp.toPx())
                    lineTo(center.x, y)
                    close()
                }
                drawPath(arrow, ink)
            }
        }
        val distance = (diameter / 2 - 9.dp) * ((1 + InnerRatio) / 2)
        val glyphSize = with(LocalDensity.current) { 17.dp.toSp() }
        for (slice in slices) {
            if (slice.sweep * PI / 180 * distance.value < 26) continue
            val angle = (slice.middle + offset - 90) * PI / 180
            Text(
                slice.row?.let { categoryGlyph(it.category.image) } ?: "•••",
                Modifier.absoluteOffset(distance * cos(angle).toFloat(), distance * sin(angle).toFloat())
                    .clearAndSetSemantics {},
                fontSize = glyphSize, lineHeight = glyphSize, color = if (slice.row == null) background else ink,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(Modifier.fillMaxWidth(.52f), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}
