package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleGroupedRow
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.components.bubbleAddFabSize
import com.breckneck.debtbook.core.ui.components.bubbleListCornerRadius
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.FinanceCategory
import kotlin.math.roundToInt

internal class FinanceDialState {
    var expanded by mutableStateOf(false)
    var anchor by mutableStateOf(Rect.Zero)
    var hovered by mutableStateOf<FinanceCategory?>(null)
    val targets = mutableMapOf<Int, Rect>()

    fun close() {
        expanded = false
        hovered = null
        targets.clear()
    }
}

@Composable
internal fun FinanceBolt(
    dial: FinanceDialState,
    choices: List<FinanceCategory>,
    onSelect: (FinanceCategory) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val colors = bubbleColors()
    Surface(
        onClick = { dial.expanded = !dial.expanded },
        shape = RoundedCornerShape(bubbleListCornerRadius),
        border = BorderStroke(1.dp, colors.border),
        shadowElevation = BubbleElevation.Floating,
        color = colors.paper,
        contentColor = colors.ink,
        modifier = Modifier.size(bubbleAddFabSize).onGloballyPositioned { dial.anchor = it.boundsInRoot() }
            .pointerInput(dial) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dial.expanded = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragCancel = dial::close,
                    onDragEnd = {
                        val target = dial.hovered
                        dial.close()
                        target?.let(select)
                    },
                ) { change, _ ->
                    val point = dial.anchor.topLeft + change.position
                    val target = choices.firstOrNull { dial.targets[it.id]?.contains(point) == true }
                    if (target != null && target != dial.hovered) {
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    dial.hovered = target
                }
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(dial.expanded, label = "Quick entry") { expanded ->
                if (expanded) Icon(Icons.Outlined.Close, stringResource(R.string.cancel))
                else Icon(Icons.Filled.Bolt, stringResource(R.string.finance_quick_entry), tint = colors.action)
            }
        }
    }
}

@Composable
internal fun FinanceDialMenu(
    dial: FinanceDialState,
    choices: List<FinanceCategory>,
    onSelect: (FinanceCategory) -> Unit,
) {
    RouteBackHandler(dial.expanded, dial::close)
    AnimatedVisibility(dial.expanded, enter = fadeIn(tween(130)), exit = fadeOut(tween(110))) {
        var origin by remember { mutableStateOf(Offset.Zero) }
        val colors = bubbleColors()
        BoxWithConstraints(Modifier.fillMaxSize().testTag("quickMenu").onGloballyPositioned { origin = it.positionInRoot() }) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f))
                .clickable(interactionSource = null, indication = null, onClick = dial::close)
                .clearAndSetSemantics {})
            val anchor = dial.anchor.translate(-origin)
            val topInset = WindowInsets.safeDrawing.getTop(LocalDensity.current)
            val shape = RoundedCornerShape(bubbleListCornerRadius)
            Column(
                Modifier.layoutAtAnchor(anchor, topInset)
                    .widthIn(min = 164.dp, max = maxWidth - 32.dp)
                    .width(IntrinsicSize.Max)
                    .shadow(BubbleElevation.Menu, shape),
            ) {
                choices.indices.reversed().forEachIndexed { row, index ->
                    val category = choices[index]
                    val background by animateColorAsState(
                        if (dial.hovered == category) colors.mint else colors.paper,
                        tween(90), label = "Quick category highlight",
                    )
                    BubbleGroupedRow(row, choices.size, Modifier.onGloballyPositioned {
                        dial.targets[category.id] = it.boundsInRoot()
                    }) {
                        BubbleListRow(
                            modifier = Modifier.background(background)
                                .clickable {
                                    dial.close()
                                    onSelect(category)
                                }
                                .animateEnterExit(
                                    enter = slideInVertically(tween(225, index * 35, easing = EaseOutBack)) { it / 2 } +
                                        fadeIn(tween(145, index * 35)),
                                    exit = slideOutVertically(tween(110)) { it / 3 },
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            leading = { CategoryBadge(category) },
                        ) {
                            Text(category.localizedName(), style = MaterialTheme.typography.titleSmall,
                                color = if (dial.hovered == category) colors.onMint else colors.ink,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// Short landscape windows may only have room beside the bolt.
private fun Modifier.layoutAtAnchor(anchor: Rect, topInset: Int) = layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    val gap = 10.dp.roundToPx()
    val top = topInset + gap
    val above = anchor.top.roundToInt() - child.height - gap
    val beside = above < top && anchor.left >= child.width + 2 * gap
    val right = if (beside) anchor.left.roundToInt() - gap else anchor.right.roundToInt()
    val x = (right - child.width).coerceIn(0, constraints.maxWidth - child.width)
    val y = if (beside) anchor.bottom.roundToInt() - child.height else above
    layout(child.width, child.height) {
        child.place(x, y.coerceAtLeast(top))
    }
}
