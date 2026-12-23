package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toRect
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors

// On hand-off both layers have the exact same silhouette. Grow only after the icons are covered.
private const val CoverFraction = .10f
private val MenuGap = 8.dp
private val MenuVerticalPadding = 2.dp

// A bar only follows the menu in its own action slot. Row menus have no effect on the bar.
internal val LocalBubbleBarMenu = staticCompositionLocalOf<BubbleBarMenu?> { null }

internal class BubbleBarMenu {
    var motion by mutableStateOf<BubbleMenuMotion?>(null)
    var maxWidthPx by mutableIntStateOf(0)
    var titleSize by mutableStateOf(IntSize.Zero)

    fun sharesRow(width: Int, gap: Int) = titleSize.width + gap + width <= maxWidthPx

    fun titleShift(space: Int, gap: Int): Float {
        val menu = motion ?: return 0f
        if (!sharesRow(menu.width, gap)) return 0f
        return (menu.width - space).coerceAtLeast(0) * menu.growth
    }
}

internal class BubbleMenuMotion {
    var expanded by mutableStateOf(true)
    val progress = Animatable(0f)
    var origin by mutableStateOf(Rect.Zero)
    var width by mutableIntStateOf(0)

    var heightLimit by mutableIntStateOf(0)

    val cover: Float
        get() = (progress.value / CoverFraction).coerceAtMost(1f)

    val growth: Float
        get() = ((progress.value - CoverFraction) / (1f - CoverFraction)).coerceIn(0f, 1f)

    fun bounds(size: Size, inset: Float): Rect {
        val target = Rect(0f, inset, size.width, size.height)
        if (inset == 0f) return lerp(origin, target, growth)

        // Clear the title at the original width before expanding across its column.
        val belowTitle = origin.translate(0f, inset - origin.top)
        val turn = .35f
        return if (growth < turn) lerp(origin, belowTitle, growth / turn)
        else lerp(belowTitle, target, (growth - turn) / (1f - turn))
    }
}

internal class BubbleMenuPosition(
    private val diameter: Int,
    private val gutter: Int,
    private val motion: BubbleMenuMotion,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        // A 36 dp circle has a 48 dp touch target. A shared pill occupies its entire anchor.
        val inset = ((anchorBounds.height - diameter) / 2).coerceAtLeast(0)
        val source = IntRect(
            anchorBounds.left + inset, anchorBounds.top + inset,
            anchorBounds.right - inset, anchorBounds.bottom - inset,
        )
        val (width, height) = popupContentSize
        val end = if (layoutDirection == LayoutDirection.Ltr) source.right - width else source.left
        val top = if (source.top + height <= windowSize.height - gutter) source.top else source.bottom - height
        val offset = IntOffset(
            end.fit(windowSize.width - width, source.left, windowSize.width - source.right),
            top.fit(windowSize.height - height, source.top, windowSize.height - source.bottom),
        )
        motion.origin = source.translate(-offset).toRect()
        motion.width = width
        motion.heightLimit = (windowSize.height - source.top - gutter).coerceAtLeast(diameter)
        return offset
    }

    private fun Int.fit(free: Int, before: Int, after: Int): Int {
        val margin = minOf(gutter, free / 2, before, after).coerceAtLeast(0)
        return coerceIn(margin, (free - margin).coerceAtLeast(margin))
    }
}

private class BubbleMenuShape(val bounds: Rect, val radius: CornerRadius) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(bounds, radius))
}

private fun BubbleMenuMotion.shape(size: Size, inset: Float, radius: Float): BubbleMenuShape {
    return BubbleMenuShape(bounds(size, inset), CornerRadius(lerp(origin.height / 2f, radius, growth)))
}

@Composable
internal fun BubbleMenuPopup(
    motion: BubbleMenuMotion,
    diameter: Dp,
    onClosed: () -> Unit,
    items: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val barMenu = LocalBubbleBarMenu.current
    DisposableEffect(barMenu, motion) {
        barMenu?.motion = motion
        onDispose { barMenu?.motion = null }
    }
    val density = LocalDensity.current
    val position = remember(motion, diameter, density) {
        with(density) { BubbleMenuPosition(diameter.roundToPx(), MenuGap.roundToPx(), motion) }
    }
    val dismiss = { motion.expanded = false }
    val ready = motion.width > 0
    LaunchedEffect(ready, motion.expanded) {
        if (!motion.expanded) {
            val remaining = (180 * motion.progress.value).toInt()
            if (remaining > 0) motion.progress.animateTo(0f, tween(remaining))
            onClosed()
        } else if (ready) {
            motion.progress.animateTo(1f, tween(260))
        }
    }

    Popup(position, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
        val colors = bubbleColors()
        val widthLimit = with(density) {
            barMenu?.maxWidthPx?.takeIf { it > 0 }?.toDp() ?: Dp.Unspecified
        }
        val heightLimit = with(density) {
            motion.heightLimit.takeIf { barMenu != null && it > 0 }?.toDp() ?: Dp.Unspecified
        }
        val inset = with(density) {
            if (barMenu == null || !ready || barMenu.sharesRow(motion.width, MenuGap.roundToPx())) 0.dp
            else maxOf(diameter, barMenu.titleSize.height.toDp()) + MenuGap
        }
        // Measure the rows once at full width. Only the outline, shadow and ink move.
        Column(
            Modifier.widthIn(max = widthLimit).width(IntrinsicSize.Max)
                .heightIn(max = heightLimit)
                .pointerInput(motion, inset) {
                    // The first row may occupy the old button. Do not accept a second tap
                    // that started while the menu was still revealing its actions.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!motion.expanded || motion.progress.value < .75f) {
                            down.consume()
                        } else if (down.position.y < inset.toPx()) {
                            down.consume()
                            dismiss()
                        }
                    }
                }
                .graphicsLayer {
                    shape = motion.shape(size, inset.toPx(), bubbleRaisedCornerRadius.toPx())
                    clip = true
                    shadowElevation = BubbleElevation.Menu.toPx() * motion.progress.value
                    alpha = motion.cover
                }
                .background(colors.headerBubble)
                .drawWithContent {
                    drawContent()
                    val outline = motion.shape(size, inset.toPx(), bubbleRaisedCornerRadius.toPx())
                    val stroke = 1.dp.toPx()
                    val bounds = outline.bounds.deflate(stroke / 2)
                    drawRoundRect(colors.border, bounds.topLeft, bounds.size, outline.radius, style = Stroke(stroke))
                }
                .padding(top = inset)
                .heightIn(min = diameter + MenuVerticalPadding * 2)
                .graphicsLayer {
                    // Keep complete glyphs inside the moving outline without reflow or stretching.
                    val bounds = motion.bounds(Size(size.width, size.height + inset.toPx()), inset.toPx())
                    val fit = if (size.isEmpty()) 1f else minOf(bounds.width / size.width, bounds.height / size.height)
                    scaleX = fit
                    scaleY = fit
                    translationX = bounds.center.x - size.width / 2f
                    translationY = bounds.center.y - size.height / 2f - inset.toPx()
                    alpha = motion.growth
                }
                .then(if (motion.expanded) Modifier else Modifier.clearAndSetSemantics {})
                .verticalScroll(rememberScrollState())
                .padding(vertical = MenuVerticalPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            items(dismiss)
        }
    }
}
