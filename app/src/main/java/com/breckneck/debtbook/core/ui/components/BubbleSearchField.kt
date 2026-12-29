package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import kotlin.math.roundToInt

internal const val SearchExpansionDuration = 260

internal fun searchContentAlpha(progress: Float) = ((progress - .38f) / .62f).coerceIn(0f, 1f)

/** Keep the field mounted through collapse, including a reversal while it is opening. */
@Composable
internal fun rememberSearchProgress(searching: Boolean): State<Float>? {
    val transition = updateTransition(searching, label = "Search")
    val progress = transition.animateFloat(
        transitionSpec = { tween(SearchExpansionDuration) },
        label = "Search expansion",
    ) { if (it) 1f else 0f }
    return progress.takeIf { searching || transition.currentState || transition.isRunning }
}

@Composable
internal fun BubbleSearchField(
    label: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    expansion: State<Float>?,
    modifier: Modifier = Modifier,
    diameter: Dp = 48.dp,
    menuOrigin: State<Rect>? = null,
    suppressAutoFocus: Boolean = false,
    onReopen: (() -> Unit)? = null,
    onSearch: () -> Unit = {},
    onClear: () -> Unit = { onQueryChange("") },
    actionModifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    val keyboard = LocalSoftwareKeyboardController.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focus = remember { FocusRequester() }
    var target by remember { mutableStateOf(Rect.Zero) }
    val progress = { expansion?.value?.coerceIn(0f, 1f) ?: 1f }

    val closing = onReopen != null
    LaunchedEffect(closing) {
        if (!closing && !suppressAutoFocus) {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    // Only the shell changes width. The editor can accept input at full size from the first frame.
    Box(modifier.fillMaxWidth().height(diameter).onGloballyPositioned {
        target = Rect(it.positionInWindow(), it.size.toSize())
    }) {
        Box(
            Modifier.matchParentSize().layout { measurable, constraints ->
                val origin = menuOrigin?.value ?: Rect.Zero
                val t = progress()
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val valid = !origin.isEmpty && !target.isEmpty
                val startWidth = when {
                    valid -> origin.width.roundToInt()
                    menuOrigin != null -> 96.dp.roundToPx()
                    else -> height
                }
                val startX = when {
                    valid -> (origin.left - target.left).roundToInt()
                    rtl -> 0
                    else -> width - startWidth
                }
                val startY = if (valid) (origin.top - target.top).roundToInt() else 0
                val child = measurable.measure(Constraints.fixed(lerp(startWidth, width, t), height))
                layout(width, height) { child.place(lerp(startX, 0, t), lerp(startY, 0, t)) }
            }.bubbleActionsSurface(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (menuOrigin != null && expansion != null) {
                Icon(Icons.Outlined.MoreHoriz, null, Modifier.padding(end = 60.dp).graphicsLayer {
                    alpha = (1f - progress() * 3f).coerceIn(0f, 1f)
                    scaleX = .7f + .3f * alpha
                    scaleY = scaleX
                }, tint = colors.ink)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BubbleSearchInput(
                label = label,
                query = query,
                onQueryChange = onQueryChange,
                focusRequester = focus,
                onSearch = onSearch,
                modifier = Modifier.focusProperties { canFocus = !closing && !suppressAutoFocus }.graphicsLayer {
                    val t = progress()
                    val from = menuOrigin?.value ?: Rect.Zero
                    alpha = ((t - .55f) / .45f).coerceIn(0f, 1f)
                    if (!from.isEmpty && !target.isEmpty) {
                        translationX = (if (rtl) from.right - target.right else from.left - target.left) * (1f - t)
                        translationY = (from.top - target.top) * (1f - t)
                    } else {
                        translationX = (if (rtl) -1f else 1f) * (size.width + 16.dp.toPx()) * (1f - t)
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
            val interactions = rememberButtonInteractions()
            IconButton(
                onClick = {
                    when {
                        onReopen != null -> onReopen()
                        query.isEmpty() -> onClose()
                        else -> {
                            onClear()
                            focus.requestFocus()
                            keyboard?.show()
                        }
                    }
                },
                interactionSource = interactions,
                modifier = actionModifier.size(diameter).graphicsLayer {
                    val from = menuOrigin?.value ?: Rect.Zero
                    val remaining = 1f - progress()
                    // The cross stays under the original tap when the bar expands to the left.
                    if (!from.isEmpty && !target.isEmpty) {
                        translationX = (if (rtl) from.left - target.left else from.right - target.right) * remaining
                        translationY = (from.top - target.top) * remaining
                    }
                }.buttonPressScale(interactions),
            ) {
                val description = when {
                    closing -> label
                    query.isEmpty() -> stringResource(R.string.close_currency_search)
                    else -> stringResource(R.string.clear_currency_search)
                }
                SearchCloseIcon(description, progress)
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

@Composable
private fun RowScope.BubbleSearchInput(
    label: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    val keyboard = LocalSoftwareKeyboardController.current

    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.weight(1f)
            .focusRequester(focusRequester)
            .semantics { contentDescription = label },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.action),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            onSearch()
            keyboard?.hide()
        }),
        decorationBox = { editor ->
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        label,
                        Modifier.clearAndSetSemantics {},
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                editor()
            }
        },
    )
}
