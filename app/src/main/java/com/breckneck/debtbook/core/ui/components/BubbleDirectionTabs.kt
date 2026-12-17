package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.LocalMainTabStyle
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun <T> BubbleDirectionTabs(
    directions: List<T>,
    selected: T,
    indicatorColor: Color,
    enabled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    orientation: Orientation = Orientation.Horizontal,
    tabModifier: (T) -> Modifier = { Modifier },
    content: @Composable (T, Boolean) -> Unit,
) {
    val colors = bubbleColors()
    val haptic = LocalHapticFeedback.current
    val tab: @Composable (T, Modifier) -> Unit = { direction, layout ->
        val active = direction == selected
        Box(
            layout.selectable(active, enabled = enabled, role = Role.Tab) {
                if (!active) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onSelect(direction)
                }
            }.then(tabModifier(direction)).heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            content(direction, active)
        }
    }
    if (orientation == Orientation.Vertical) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier.fillMaxWidth()
                .shadow(BubbleElevation.Card, shape, clip = false)
                .clip(shape)
                .background(colors.fill)
                .padding(4.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (direction in directions) {
                val background = if (direction == selected) indicatorColor else colors.fill
                tab(direction, Modifier.fillMaxWidth().clip(shape).background(background))
            }
        }
    } else {
        val onTab = LocalMainTabStyle.current
        val shape = if (onTab) RoundedCornerShape(16.dp) else CircleShape
        val segment = if (onTab) RoundedCornerShape(12.dp) else CircleShape
        val indicator by animateColorAsState(indicatorColor, tween(200), label = "Direction color")
        BoxWithConstraints(
            modifier.fillMaxWidth()
                .shadow(if (onTab) 0.dp else BubbleElevation.Card, shape, clip = false)
                .clip(shape)
                .background(colors.fill)
                .padding(4.dp),
        ) {
            val width = maxWidth / directions.size
            val offset by animateDpAsState(width * directions.indexOf(selected), tween(200), label = "Direction")
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.offset { IntOffset(offset.roundToPx(), 0) }.width(width).fillMaxHeight()
                        .drawBehind { drawRoundRect(indicator, cornerRadius = CornerRadius(if (onTab) 12.dp.toPx() else size.minDimension / 2)) },
                )
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                directions.forEach { tab(it, Modifier.weight(1f).clip(segment)) }
            }
        }
    }
}
