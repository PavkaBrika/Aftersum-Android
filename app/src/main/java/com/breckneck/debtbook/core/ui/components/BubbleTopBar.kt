package com.breckneck.debtbook.core.ui.components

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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors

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
    action: @Composable (Dp) -> Unit = { Spacer(Modifier.size(it)) },
) {
    val colors = bubbleColors()
    val direction = LocalLayoutDirection.current
    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
    )
    val twoLines = rememberTextMeasurer().measure("$title\n$title", style = titleStyle, maxLines = 2)
    val bubbleHeight = with(LocalDensity.current) { maxOf(48.dp, twoLines.size.height.toDp() + 2.dp) }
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
                            autoSize = TextAutoSize.StepBased(12.sp, titleStyle.fontSize),
                        )
                        Text(
                            subtitle, color = colors.muted, style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            autoSize = TextAutoSize.StepBased(10.sp, 12.sp),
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
            Box { action(bubbleHeight) }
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
        val titleEnd = (actionsStart - if (trailing.width > 0) gap else 0).coerceAtLeast(titleStart)
        val availableWidth = titleEnd - titleStart
        val titleWidth = if (titleContent == null && leadingTitle == null && trailing.width > 0) {
            val center = width / 2
            (2 * minOf(center - titleStart, titleEnd - center)).coerceIn(0, availableWidth)
        } else {
            availableWidth
        }
        val heading = titleBubble.measure(controls.copy(maxWidth = titleWidth))
        val headingStart = if (titleContent == null) {
            ((width - heading.width) / 2).coerceIn(titleStart, titleEnd - heading.width)
        } else {
            titleStart
        }

        val height = maxOf(back.height, heading.height, trailing.height, constraints.minHeight)
        layout(width, height) {
            back.placeRelative(start, (height - back.height) / 2)
            heading.placeRelative(headingStart, (height - heading.height) / 2)
            trailing.placeRelative(actionsStart, (height - trailing.height) / 2)
        }
    }
}
