package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleIconButton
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
    BubbleIconButton(
        onClick = { dial.expanded = !dial.expanded },
        modifier = Modifier.onGloballyPositioned { dial.anchor = it.boundsInRoot() }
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
        AnimatedContent(dial.expanded, label = "Quick entry") { expanded ->
            if (expanded) Icon(Icons.Outlined.Close, stringResource(R.string.cancel))
            else Icon(Icons.Filled.Bolt, stringResource(R.string.finance_quick_entry), tint = bubbleColors().action)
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
            val width = constraints.maxWidth
            val anchor = dial.anchor.translate(-origin)
            val step = minOf(62.dp, with(LocalDensity.current) {
                (anchor.top.toDp() - 8.dp).coerceAtLeast(0.dp) / choices.size.coerceAtLeast(1)
            })
            Column(
                Modifier.layoutAtAnchor(anchor, width)
                    .widthIn(min = 132.dp, max = maxWidth - 32.dp)
                    .width(IntrinsicSize.Max),
            ) {
                choices.indices.reversed().forEach { index ->
                    val category = choices[index]
                    val highlighted = dial.hovered == category
                    val scale by animateFloatAsState(if (highlighted) 1.06f else 1f, label = "Selection")
                    // Keep the touch target fixed while its contents spring into place.
                    Box(Modifier.fillMaxWidth().height(step)
                        .onGloballyPositioned { dial.targets[category.id] = it.boundsInRoot() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            onClick = {
                                dial.close()
                                onSelect(category)
                            },
                            modifier = Modifier.fillMaxWidth().animateEnterExit(
                                enter = slideInVertically(tween(235, index * 36, easing = EaseOutBack)) { it } +
                                    scaleIn(tween(175, index * 36), initialScale = .78f),
                                exit = slideOutVertically(tween(110)) { it / 2 },
                            ).graphicsLayer { scaleX = scale; scaleY = scale },
                            shape = CircleShape,
                            shadowElevation = 4.dp,
                            color = if (highlighted) colors.mint else colors.paper,
                            contentColor = if (highlighted) colors.onMint else colors.ink,
                        ) {
                            Row(Modifier.padding(start = 5.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                CategoryBadge(category)
                                Text(category.localizedName(), style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

// Place relative to the actual extended FAB, including translated labels and system insets.
private fun Modifier.layoutAtAnchor(anchor: Rect, windowWidth: Int) = layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    val margin = 16.dp.roundToPx()
    val x = (anchor.center.x - child.width / 2f).roundToInt()
        .coerceIn(margin, (windowWidth - child.width - margin).coerceAtLeast(margin))
    layout(child.width, child.height) {
        child.place(x, anchor.top.roundToInt() - child.height - 8.dp.roundToPx())
    }
}
