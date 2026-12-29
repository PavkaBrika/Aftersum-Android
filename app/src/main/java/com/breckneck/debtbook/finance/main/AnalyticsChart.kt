package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.MaxFirstTextAutoSize
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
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
    val groupColor = if (LocalDebtBookDarkTheme.current) Color(0xFF8B9EAE) else Color(0xFF97A4B4)
    val overview = remember(totals, groupColor) { totals.ringLayout(false, groupColor) }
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
        val layout = if (detail) remember(overview) { totals.ringLayout(true, groupColor) } else overview
        val selected = layout.slices.firstOrNull { it.row != null && it.row.category.id == selection.categoryId }?.row
        val visibleTracking = tracking.forPage(detail == expanded)
        Column(
            Modifier.fillMaxWidth().heightIn(min = 271.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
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
                val large = layout.small.isEmpty()
                val style = MaterialTheme.typography.titleLarge.bubbleAmount().copy(
                    color = colors.ink, fontSize = if (large) 25.sp else 21.sp,
                    lineHeight = if (large) 30.sp else 25.sp, letterSpacing = (-.7).sp,
                )
                val minWidth = rememberTextMeasurer().measure(label.text, style.copy(fontSize = 8.sp)).size.width
                val wrap = with(LocalDensity.current) { minWidth.toDp() > 114.dp }
                val showBadge = detail && selected != null && !wrap && LocalDensity.current.fontScale <= 1.15f
                if (showBadge) CategoryBadge(selected.category, Modifier.size(28.dp).clearAndSetSemantics {})
                Text(title, color = if (detail) colors.ink else colors.muted,
                    style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, autoSize = MaxFirstTextAutoSize(10.sp, 14.sp))
                if (wrap) {
                    Text(label.text, style = style.copy(lineHeight = 15.sp), textAlign = TextAlign.Center,
                        maxLines = 2, autoSize = MaxFirstTextAutoSize(8.sp, 13.sp))
                } else AnimatedAmount(amount, label, singleLine = true, style = style)
                Text(caption, color = colors.muted, style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 12.sp))
            }
            if (layout.small.isNotEmpty()) {
                if (detail) Spacer(Modifier.height(4.dp))
                RingMarkers(
                    layout, detail, selected, totals.total, percent, currency, visibleTracking,
                    onGroup = ::changeGroup, onPick = { select(it, true) }, onCategory = onCategory,
                )
            }
        }
    }
}

@Composable
private fun RingDisk(
    layout: AnalyticsRingLayout,
    selected: CategoryTotal?,
    tracking: FinanceTracking,
    onSlice: (CategoryTotal?) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ink = bubbleColors().ink
    val title = stringResource(R.string.finance_category_shares)
    val next = stringResource(R.string.finance_next_sector)
    val slices = layout.slices
    val group = slices.lastOrNull()?.takeIf { it.row == null }
    val offset = layout.rotation
    val current = slices.indexOfFirst { it.row != null && it.row.category.id == selected?.category?.id }
    val pick by rememberUpdatedState(onSlice)
    val diameter = when {
        layout.expanded -> 219.dp
        layout.small.isEmpty() -> 264.dp
        else -> 218.dp
    }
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
            .pointerInput(slices, offset) {
                detectTapGestures { tap ->
                    val p = tap - Offset(size.width / 2f, size.height / 2f)
                    val unit = minOf(size.width, size.height) / RingSize
                    if (p.getDistance() !in (RingInner * unit - 5.dp.toPx())..(RingOuter * unit + 5.dp.toPx())) {
                        return@detectTapGestures
                    }
                    val angle = (atan2(p.y, p.x) * 180f / PI.toFloat() + 450f - offset) % 360f
                    val slice = slices.firstOrNull { angle < it.start + it.sweep } ?: slices.last()
                    pick(slice.row)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val paths = remember(layout) { layout.sectorPaths() }
        val pin = remember {
            Path().apply {
                moveTo(-7f, -137f)
                lineTo(7f, -137f)
                lineTo(0f, -126f)
                close()
            }
        }
        val pointed = current >= 0 && (layout.expanded || slices[current].fine)
        val dim by animateFloatAsState(
            when {
                current < 0 -> 0f
                layout.expanded -> .15f
                pointed -> 0f
                else -> .28f
            }, tween(200), label = "Ring contrast",
        )
        // Only full-size overview sectors lift. Keep the marker, glyph and hit angle aligned.
        val lift = slices.mapIndexed { index, slice ->
            if (layout.expanded || slice.fine || slice.row == null) null
            else animateFloatAsState(if (index == current) 1f else 0f, tween(240), label = "Sector lift")
        }
        Canvas(Modifier.fillMaxSize()) {
            translate(center.x, center.y) {
                scale(size.minDimension / RingSize, pivot = Offset.Zero) {
                    slices.forEachIndexed { index, slice ->
                        val amount = lift[index]?.value ?: 0f
                        val alpha = if (current == index || slice.fine) 1f else 1f - dim
                        scale(1f + .037f * amount, pivot = Offset.Zero) {
                            drawPath(paths[index], slice.color, alpha)
                        }
                    }
                    if (pointed) rotate(slices[current].middle + offset, pivot = Offset.Zero) {
                        drawPath(pin, ink)
                    }
                }
            }
        }
        val distance = diameter * ((RingOuter + RingInner) / (2 * RingSize))
        val glyphSize = with(LocalDensity.current) { (if (layout.expanded) 17.dp else 19.dp).toSp() }
        slices.forEachIndexed { index, slice ->
            val space = slice.sweep * PI / 180 * distance.value
            val show = when {
                slice.row == null -> space >= 28
                layout.expanded -> space >= 30
                else -> !slice.fine
            }
            if (!show) return@forEachIndexed
            val angle = (slice.middle + offset - 90) * PI / 180
            val x = cos(angle).toFloat()
            val y = sin(angle).toFloat()
            val position = Modifier.absoluteOffset {
                val radius = distance.toPx() * (1f + .037f * (lift[index]?.value ?: 0f))
                IntOffset((radius * x).roundToInt(), (radius * y).roundToInt())
            }.clearAndSetSemantics {}
            if (slice.row == null) {
                Icon(Icons.Rounded.MoreHoriz, null, position.size(22.dp), tint = Color.White)
            } else {
                Text(categoryGlyph(slice.row.category.image), position, fontSize = glyphSize, lineHeight = glyphSize)
            }
        }
        Column(
            Modifier.fillMaxWidth(if (layout.expanded) .57f else .60f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}
