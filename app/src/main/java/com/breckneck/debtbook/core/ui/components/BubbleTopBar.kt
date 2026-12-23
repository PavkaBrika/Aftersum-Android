package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading

@Composable
internal fun BubbleTopBar(
    title: String,
    onBack: () -> Unit,
    hostInsets: PaddingValues,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    leadingTitle: (@Composable () -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    confirmation: String? = null,
    action: @Composable (Dp) -> Unit = { Spacer(Modifier.size(it)) },
) {
    val colors = bubbleColors()
    val direction = LocalLayoutDirection.current
    val titleStyle = MaterialTheme.typography.titleMedium.bubbleHeading().copy(
        fontSize = 18.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
    )
    val twoLines = rememberTextMeasurer().measure("$title\n$title", style = titleStyle, maxLines = 2)
    val bubbleHeight = with(LocalDensity.current) { maxOf(48.dp, twoLines.size.height.toDp() + 2.dp) }
    val menu = remember { BubbleBarMenu() }
    val titleWidthPx = remember { mutableIntStateOf(0) }
    val transition = updateTransition(confirmation, label = "Header confirmation")
    val expansion = transition.animateFloat(
        transitionSpec = { tween(if (targetState == null) 320 else 400, easing = FastOutSlowInEasing) },
        label = "Pill expansion",
    ) { if (it == null) 0f else 1f }
    val message = confirmation ?: transition.currentState
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to colors.background.copy(alpha = .92f),
                    .45f to colors.background.copy(alpha = .64f),
                    1f to colors.background.copy(alpha = 0f),
                ),
            )
            .padding(top = hostInsets.calculateTopPadding() + 6.dp, bottom = 6.dp),
        content = {
            BubbleIconButton(
                onClick = onBack,
                enabled = backEnabled,
                diameter = bubbleHeight,
                containerColor = colors.headerBubble,
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
            }
            Row(
                modifier = Modifier.height(bubbleHeight)
                    .then(if (message != null) Modifier
                        .onSizeChanged { titleWidthPx.intValue = it.width }
                        .clearAndSetSemantics {}
                        .graphicsLayer { alpha = (1f - expansion.value / .52f).coerceIn(0f, 1f) }
                    else Modifier)
                    .then(if (titleContent == null) Modifier.semantics(mergeDescendants = true) { heading() } else Modifier.fillMaxWidth())
                    .dropShadow(CircleShape, BubbleElevation.PillShadow)
                    .background(colors.headerBubble, CircleShape)
                    .border(1.dp, colors.border, CircleShape)
                    .padding(horizontal = if (leadingTitle == null) 14.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (titleContent != null) {
                    titleContent()
                } else if (subtitle != null) {
                    leadingTitle?.invoke()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            title, color = colors.ink, style = titleStyle,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            autoSize = MaxFirstTextAutoSize(12.sp, titleStyle.fontSize),
                        )
                        Text(
                            subtitle, color = colors.muted, style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            autoSize = MaxFirstTextAutoSize(10.sp, 12.sp),
                        )
                    }
                } else {
                    leadingTitle?.invoke()
                    Text(
                        title,
                        color = colors.ink,
                        style = titleStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                CompositionLocalProvider(LocalBubbleBarMenu provides menu) { action(bubbleHeight) }
            }
            if (message != null) {
                // Keep the message at its final width. Only drawing changes between frames.
                Box(
                    Modifier.drawBehind {
                        val fraction = expansion.value
                        val width = lerp(titleWidthPx.intValue.toFloat(), size.width, fraction)
                        drawRoundRect(
                            color = colors.hero,
                            topLeft = Offset((size.width - width) / 2, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2),
                            alpha = (fraction / .52f).coerceIn(0f, 1f),
                        )
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .graphicsLayer {
                                alpha = ((expansion.value - .42f) / .58f).coerceIn(0f, 1f)
                                translationY = (1f - alpha) * 5.dp.toPx()
                            }
                            .semantics(mergeDescendants = true) {
                                heading()
                                liveRegion = LiveRegionMode.Polite
                            }
                            .padding(horizontal = bubbleHeight + 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(22.dp), tint = colors.heroMuted)
                        Text(
                            message, color = colors.onHero, style = titleStyle,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            autoSize = MaxFirstTextAutoSize(12.sp, titleStyle.fontSize),
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val (backButton, titleBubble, actions) = measurables
        val width = constraints.maxWidth
        val start = (hostInsets.calculateStartPadding(direction) + 16.dp).roundToPx()
        val end = width - (hostInsets.calculateEndPadding(direction) + 16.dp).roundToPx()
        val gap = 8.dp.roundToPx()
        val controls = Constraints(maxWidth = (end - start).coerceAtLeast(0), maxHeight = constraints.maxHeight)
        val back = backButton.measure(controls)
        val trailing = actions.measure(controls.copy(maxWidth = controls.maxWidth - back.width))
        val actionsStart = end - trailing.width
        val titleStart = start + back.width + gap
        // Reserve the back button and the same gap even if menu labels wrap at a large font size.
        menu.maxWidthPx = maxOf(trailing.width, end - titleStart)
        val titleEnd = (actionsStart - if (trailing.width > 0) gap else 0).coerceAtLeast(titleStart)
        val availableWidth = titleEnd - titleStart
        val titleWidth = if (titleContent == null && leadingTitle == null && trailing.width > 0) {
            val center = width / 2
            (2 * minOf(center - titleStart, titleEnd - center)).coerceIn(0, availableWidth)
        } else {
            availableWidth
        }
        val heading = titleBubble.measure(controls.copy(maxWidth = titleWidth))
        menu.titleSize = IntSize(heading.width, heading.height)
        val headingStart = if (titleContent == null) {
            ((width - heading.width) / 2).coerceIn(titleStart, titleEnd - heading.width)
        } else {
            titleStart
        }

        val height = maxOf(back.height, heading.height, trailing.height, constraints.minHeight)
        val feedback = measurables.getOrNull(3)?.measure(Constraints.fixed(controls.maxWidth, heading.height))
        layout(width, height) {
            val top = (height - heading.height) / 2
            heading.placeRelativeWithLayer(headingStart, top) {
                val space = end - headingStart - heading.width - gap
                val shift = menu.titleShift(space, gap)
                translationX = if (direction == LayoutDirection.Ltr) -shift else shift
            }
            feedback?.placeRelative(start, top)
            back.placeRelative(start, (height - back.height) / 2)
            trailing.placeRelative(actionsStart, (height - trailing.height) / 2)
        }
    }
}
