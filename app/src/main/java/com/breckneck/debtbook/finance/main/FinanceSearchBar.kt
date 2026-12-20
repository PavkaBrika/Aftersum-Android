package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.core.navigation.LocalEntrySearchMotion
import com.breckneck.debtbook.core.ui.components.BubbleSearchInput
import com.breckneck.debtbook.core.ui.components.bubbleActionsSurface
import com.breckneck.debtbook.core.ui.components.buttonPressScale
import com.breckneck.debtbook.core.ui.components.rememberButtonInteractions
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.FinanceTracking
import kotlin.math.roundToInt

@Composable
internal fun FinanceSearchBar(
    query: String,
    suppressAutoFocus: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    tracking: FinanceTracking,
) {
    val motion = LocalEntrySearchMotion.current
    val colors = bubbleColors()
    val keyboard = LocalSoftwareKeyboardController.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focus = remember { FocusRequester() }
    var target by remember { mutableStateOf(Rect.Zero) }
    val progress = { motion?.progress?.value ?: 1f }

    // Only the shell changes width. The editor can accept input at full size from the first frame.
    Box(Modifier.fillMaxWidth().onGloballyPositioned {
        target = Rect(it.positionInWindow(), it.size.toSize())
    }) {
        Box(
            Modifier.matchParentSize().layout { measurable, constraints ->
                val origin = motion?.origin?.value ?: Rect.Zero
                val t = progress()
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val valid = !origin.isEmpty && !target.isEmpty
                val startWidth = if (valid) origin.width.roundToInt() else 96.dp.roundToPx()
                val startX = if (valid) (origin.left - target.left).roundToInt() else width - startWidth
                val startY = if (valid) (origin.top - target.top).roundToInt() else 0
                val child = measurable.measure(Constraints.fixed(lerp(startWidth, width, t), height))
                layout(width, height) { child.place(lerp(startX, 0, t), lerp(startY, 0, t)) }
            }.bubbleActionsSurface(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (motion?.progress != null) {
                Icon(Icons.Outlined.MoreHoriz, null, Modifier.padding(end = 60.dp).graphicsLayer {
                    alpha = (1f - progress() * 3f).coerceIn(0f, 1f)
                    scaleX = .7f + .3f * alpha
                    scaleY = scaleX
                }, tint = colors.ink)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BubbleSearchInput(
                label = stringResource(R.string.operation_keyword),
                query = query,
                onQueryChange = onQueryChange,
                focusOnOpen = !suppressAutoFocus && query.isEmpty(),
                focusRequester = focus,
                onSearch = onSearch,
                modifier = Modifier.focusProperties { canFocus = !suppressAutoFocus }.graphicsLayer {
                    val t = progress()
                    val from = motion?.origin?.value ?: Rect.Zero
                    alpha = ((t - .55f) / .45f).coerceIn(0f, 1f)
                    if (!from.isEmpty && !target.isEmpty) {
                        translationX = (if (rtl) from.right - target.right else from.left - target.left) * (1f - t)
                        translationY = (from.top - target.top) * (1f - t)
                    }
                }.drawWithContent {
                    // Do not let the placeholder or an early keystroke escape the moving pill.
                    val t = progress()
                    if (t == 1f) drawContent() else {
                        val left = if (rtl) size.width * (1f - t) else 0f
                        clipRect(left = left, right = left + size.width * t) { this@drawWithContent.drawContent() }
                    }
                },
            )
            val action = if (query.isEmpty()) EntryAction.CLOSE_SEARCH else EntryAction.CLEAR_SEARCH
            val interactions = rememberButtonInteractions()
            IconButton(
                onClick = {
                    tracking.pressed(action)
                    if (query.isEmpty()) onClose() else {
                        onClear()
                        focus.requestFocus()
                        keyboard?.show()
                    }
                },
                interactionSource = interactions,
                modifier = tracking.visible(action).size(48.dp).graphicsLayer {
                    val from = motion?.origin?.value ?: Rect.Zero
                    val remaining = 1f - progress()
                    // The cross stays under the original tap when the bar expands to the left.
                    if (!from.isEmpty && !target.isEmpty) {
                        translationX = (if (rtl) from.left - target.left else from.right - target.right) * remaining
                        translationY = (from.top - target.top) * remaining
                    }
                }.buttonPressScale(interactions),
            ) {
                val label = if (query.isEmpty()) R.string.close_currency_search else R.string.clear_currency_search
                SearchCloseIcon(stringResource(label), progress)
            }
        }
    }
}

@Composable
private fun SearchCloseIcon(label: String, progress: () -> Float) {
    val ink = bubbleColors().ink
    val path = remember { Path() }
    Canvas(Modifier.size(24.dp), contentDescription = label) {
        val t = progress()
        val unit = size.width / 24f
        fun point(start: Float, end: Float) = lerp(start, end, t) * unit
        // The upper half of the lens straightens into one diagonal. Extend the handle for the other.
        path.rewind()
        path.moveTo(point(13.39f, 18.4f), point(5.61f, 5.6f))
        path.cubicTo(point(11.24f, 16f), point(3.46f, 8f), point(7.76f, 14f), point(3.46f, 10f),
            point(5.61f, 12f), point(5.61f, 12f))
        path.cubicTo(point(3.46f, 10f), point(7.76f, 14f), point(3.46f, 8f), point(11.24f, 16f),
            point(5.61f, 5.6f), point(13.39f, 18.4f))
        drawPath(path, ink, style = Stroke(2 * unit))
        drawArc(ink, -45f, 180f, false, topLeft = Offset(4 * unit, 4 * unit), size = Size(11 * unit, 11 * unit),
            alpha = (1f - 2f * t).coerceAtLeast(0f), style = Stroke(2 * unit))
        val start = point(13f, 5.6f)
        val end = point(20.3f, 18.4f)
        drawLine(ink, Offset(start, start), Offset(end, end), 2 * unit)
    }
}
