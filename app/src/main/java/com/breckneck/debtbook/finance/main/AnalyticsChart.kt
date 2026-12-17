package com.breckneck.debtbook.finance.main

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.finance.categoryGlyph
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
internal fun AnalyticsChart(totals: FinanceTotals, currency: String, modifier: Modifier = Modifier) {
    val sectors = remember(totals) { totals.categorySectors().distinguishNeighbours() }
    if (sectors.isEmpty()) return
    val colors = bubbleColors()
    val formatter = remember(LocalConfiguration.current) {
        NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }
    }
    val names = sectors.map { it.row.category.localizedName() }
    val shares = remember(sectors, formatter) {
        sectors.map {
            if (it.row.percent.signum() == 0) "<" + formatter.format(.001)
            else formatter.format(it.row.percent.movePointLeft(2))
        }
    }
    var selectedId by rememberSaveable { mutableIntStateOf(sectors.first().row.category.id) }
    val index = sectors.indexOfFirst { it.row.category.id == selectedId }.coerceAtLeast(0)
    val selected = sectors[index].row
    val title = stringResource(R.string.finance_category_shares)
    val next = stringResource(R.string.finance_next_sector)
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
    )
    BoxWithConstraints(
        modifier.semantics(mergeDescendants = true) {
            text = AnnotatedString(title)
            if (sectors.size > 1) customActions = listOf(CustomAccessibilityAction(next) {
                selectedId = sectors[(index + 1) % sectors.size].row.category.id
                true
            })
        },
        contentAlignment = Alignment.Center,
    ) {
        val diameter = minOf(232.dp, maxWidth * .68f)
        val height = diameter + 32.dp
        val density = LocalDensity.current
        val radius = with(density) { diameter.toPx() / 2 }
        val stroke = radius * .4f
        val labels = remember(sectors, names, shares, measurer, style, density, maxWidth) {
            with(density) {
                ringLabels(sectors, names, shares, measurer, style, radius, stroke,
                    maxWidth.toPx() / 2, height.toPx() / 2, 4.dp.toPx())
            }
        }
        Canvas(Modifier.fillMaxWidth().height(height).pointerInput(sectors, labels) {
            detectTapGestures { tap ->
                val point = tap - Offset(size.width / 2f, size.height / 2f)
                val label = labels.firstOrNull { it.anchor != null && point in it.bounds.inflate(6.dp.toPx()) }
                val sector = when {
                    label != null -> label.sector
                    point.getDistance() in (radius - stroke)..radius -> {
                        val angle = point.clockwiseDegrees()
                        sectors.firstOrNull { angle < it.start + it.sweep } ?: sectors.last()
                    }
                    else -> return@detectTapGestures
                }
                selectedId = sector.row.category.id
            }
        }) {
            val r = radius - stroke / 2
            val origin = center - Offset(r, r)
            val bounds = Size(2 * r, 2 * r)
            // The underpaint keeps antialiased radial joins opaque without changing sector angles.
            drawCircle(sectors.first().color, r, style = Stroke(stroke))
            for (i in 1 until sectors.size) {
                val sector = sectors[i]
                drawArc(sector.color, sector.start - 90f, sector.sweep, false, origin, bounds, style = Stroke(stroke))
            }
            for (label in labels) {
                val anchor = label.anchor
                if (anchor != null) {
                    val end = center + Offset(
                        if (anchor.x < 0) label.bounds.right + 3.dp.toPx() else label.bounds.left - 3.dp.toPx(),
                        label.bounds.center.y,
                    )
                    val elbow = center + anchor * 1.05f
                    val ink = colors.muted.copy(alpha = .72f)
                    drawLine(ink, center + anchor, elbow, 1.dp.toPx())
                    drawLine(ink, elbow, end, 1.dp.toPx())
                    drawCircle(ink, 1.6.dp.toPx(), center + anchor)
                }
                val ink = when {
                    anchor != null -> colors.ink
                    label.sector.color.luminance() > .18f -> Color.Black
                    else -> Color.White
                }
                val top = center + label.bounds.topCenter
                drawText(label.name, color = ink, topLeft = top - Offset(label.name.size.width / 2f, 0f))
                drawText(label.share, color = ink.copy(alpha = .8f),
                    topLeft = top + Offset(-label.share.size.width / 2f, label.name.size.height.toFloat()))
            }
        }
        Column(Modifier.width(diameter * .49f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(names[index], color = colors.ink, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(10.sp, 14.sp))
            Text(shares[index], color = colors.ink, style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(14.sp, 32.sp))
            AnimatedAmount(selected.amount, selected.amount.financeMoney(currency),
                style = MaterialTheme.typography.titleSmall.copy(color = colors.ink), singleLine = true)
        }
    }
}

// The first and last sectors are neighbours, too. Keep the saved colours outside this chart.
internal fun List<CategorySector>.distinguishNeighbours(): List<CategorySector> {
    if (size < 2) return this
    val result = mutableListOf<CategorySector>()
    forEachIndexed { index, sector ->
        val previous = result.lastOrNull()?.color
        val next = if (index == lastIndex) result.first().color else null
        val color = sector.color
        val darker = color.luminance() > .35f
        val alternate = lerp(color, if (darker) Color.Black else Color.White, .18f)
        result += when {
            color != previous && color != next -> sector
            alternate != previous && alternate != next -> sector.copy(color = alternate)
            else -> sector.copy(color = lerp(color, if (darker) Color.Black else Color.White, .36f))
        }
    }
    return result
}

private data class RingLabel(
    val sector: CategorySector,
    val name: TextLayoutResult,
    val share: TextLayoutResult,
    val bounds: Rect,
    val anchor: Offset? = null,
)

private fun Offset.clockwiseDegrees() = (atan2(y, x) * 180f / PI.toFloat() + 450f) % 360f

// Work in coordinates relative to the ring centre so drawing and hit testing share the same layout.
private fun ringLabels(
    sectors: List<CategorySector>,
    names: List<String>,
    shares: List<String>,
    measurer: TextMeasurer,
    style: TextStyle,
    radius: Float,
    stroke: Float,
    halfWidth: Float,
    halfHeight: Float,
    gap: Float,
): List<RingLabel> {
    val glyphs by lazy(LazyThreadSafetyMode.NONE) { Paint() }
    val shareStyle = style.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium)
    fun measure(text: String, textStyle: TextStyle, maxWidth: Int = Constraints.Infinity) = measurer.measure(
        text, textStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, softWrap = false,
        constraints = Constraints(maxWidth = maxWidth),
    )
    fun label(i: Int, center: Offset, anchor: Offset? = null, width: Int = Constraints.Infinity): RingLabel {
        val title = measure(names[i], style, width)
        val name = if (title.isLineEllipsized(0)) {
            val symbol = categoryGlyph(sectors[i].row.category.image)
            if (glyphs.hasGlyph(symbol)) measure(symbol, style, width) else title
        } else title
        val percent = measure(shares[i], shareStyle)
        val share = if (percent.size.width > width) {
            measure(shares[i], shareStyle.copy(fontSize = shareStyle.fontSize * (width.toFloat() / percent.size.width)))
        } else percent
        val size = Size(maxOf(name.size.width, share.size.width).toFloat(), (name.size.height + share.size.height).toFloat())
        return RingLabel(sectors[i], name, share, Rect(center - Offset(size.width / 2, size.height / 2), size), anchor)
    }
    val labels = mutableListOf<RingLabel>()
    val outside = mutableListOf<Pair<Int, Offset>>()
    val lineHeight = label(0, Offset.Zero).bounds.height
    sectors.forEachIndexed { i, sector ->
        val angle = (sector.start + sector.sweep / 2 - 90) * PI / 180
        val unit = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        val layout = label(i, unit * (radius - stroke / 2))
        val padded = layout.bounds.inflate(gap / 2)
        val nearest = Offset(0f.coerceIn(padded.left, padded.right), 0f.coerceIn(padded.top, padded.bottom))
        val fits = nearest.getDistance() >= radius - stroke &&
            listOf(padded.topLeft, padded.topRight, padded.bottomLeft, padded.bottomRight).all {
                it.getDistance() <= radius && (it.clockwiseDegrees() - sector.start + 360) % 360 <= sector.sweep
            }
        if (fits) labels += layout
        else outside += i to unit * radius
    }
    for ((left, group) in outside.groupBy { it.second.x < 0 }) {
        val spacing = lineHeight + gap
        val capacity = ((2 * halfHeight + gap) / spacing).toInt()
        val side = group.take(capacity).sortedBy { it.second.y }
        val ys = labelPositions(side.map { it.second.y }, halfHeight - lineHeight / 2, spacing)
        side.forEachIndexed { n, (i, anchor) ->
            val y = ys[n]
            val edgeY = (abs(y) - lineHeight / 2).coerceAtLeast(0f)
            val edgeX = sqrt((radius * radius - edgeY * edgeY).coerceAtLeast(0f))
            val inner = maxOf(abs(anchor.x), edgeX) + 2.5f * gap
            val width = (halfWidth - inner).toInt()
            if (width < 4 * gap) return@forEachIndexed
            val callout = label(i, Offset.Zero, anchor, width)
            val x = (inner + callout.bounds.width / 2f) * if (left) -1 else 1
            labels += callout.copy(bounds = callout.bounds.translate(Offset(x, y)))
        }
    }
    return labels
}

internal fun labelPositions(anchors: List<Float>, limit: Float, spacing: Float): List<Float> {
    var previous = -limit - spacing
    return anchors.mapIndexed { i, anchor ->
        val last = limit - (anchors.lastIndex - i) * spacing
        anchor.coerceAtLeast(previous + spacing).coerceAtMost(last).also { previous = it }
    }
}
