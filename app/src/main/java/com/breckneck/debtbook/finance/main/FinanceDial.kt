package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.components.buttonPressScale
import com.breckneck.debtbook.core.ui.components.rememberButtonInteractions
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.finance.FinanceTracking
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

internal class FinanceDialState(private val analytics: EntryAnalytics) {
    var expanded by mutableStateOf(false)
        private set
    var anchor by mutableStateOf(Rect.Zero)
    var hovered by mutableStateOf<FinanceCategory?>(null)
    val targets = mutableMapOf<Int, Rect>()

    fun open() {
        if (expanded) return
        expanded = true
        analytics.actionPressed(EntryAction.OPEN_MENU)
    }

    fun closeButton() {
        if (!expanded) return
        close()
        analytics.actionPressed(EntryAction.CLOSE_MENU)
    }

    fun select(category: FinanceCategory, onSelect: (FinanceCategory) -> Unit) {
        if (!expanded) return
        close()
        analytics.actionPressed(EntryAction.SELECT_CATEGORY)
        onSelect(category)
    }

    fun pinExpense(request: () -> Unit) {
        if (!expanded) return
        close()
        analytics.actionPressed(EntryAction.PIN_EXPENSE)
        request()
    }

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
    modifier: Modifier,
    onSelect: (FinanceCategory) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val colors = bubbleColors()
    val interactions = rememberButtonInteractions()
    Surface(
        interactionSource = interactions,
        onClick = { if (dial.expanded) dial.closeButton() else dial.open() },
        shape = RoundedCornerShape(bubbleListCornerRadius),
        border = BorderStroke(1.dp, colors.border),
        shadowElevation = BubbleElevation.Floating,
        color = colors.paper,
        contentColor = colors.ink,
        modifier = modifier.size(bubbleAddFabSize).onGloballyPositioned { dial.anchor = it.boundsInRoot() }
            .buttonPressScale(interactions)
            .pointerInput(dial, choices) {
                if (choices.isEmpty()) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dial.open()
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDragCancel = dial::close,
                    onDragEnd = {
                        val target = dial.hovered
                        if (target == null) dial.close() else dial.select(target, select)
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
    tracking: FinanceTracking,
    showShortcut: Boolean,
    onSelect: (FinanceCategory) -> Unit,
) {
    RouteBackHandler(dial.expanded, dial::close)
    val rows = if (dial.expanded && choices.isNotEmpty()) tracking.menuAction(EntryAction.SELECT_CATEGORY) else Modifier
    val pin = if (dial.expanded && showShortcut) tracking.menuAction(EntryAction.PIN_EXPENSE) else Modifier
    AnimatedVisibility(dial.expanded, enter = fadeIn(tween(130)), exit = fadeOut(tween(110))) {
        var origin by remember { mutableStateOf(Offset.Zero) }
        val colors = bubbleColors()
        BoxWithConstraints(Modifier.fillMaxSize().testTag("quickMenu").onGloballyPositioned { origin = it.positionInRoot() }) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .28f))
                .pointerInput(dial) {
                    // The scrim covers the bolt. Only taps on the X count as button presses.
                    detectTapGestures { point ->
                        if (dial.anchor.contains(point + origin)) dial.closeButton() else dial.close()
                    }
                }
                .clearAndSetSemantics {})
            val anchor = dial.anchor.translate(-origin)
            val safe = WindowInsets.safeDrawing
            val shape = RoundedCornerShape(bubbleListCornerRadius)
            Column(
                Modifier.layoutAtAnchor(anchor, safe.getTop(LocalDensity.current), safe.getBottom(LocalDensity.current))
                    .widthIn(min = 164.dp, max = maxWidth - 32.dp)
                    .width(IntrinsicSize.Max)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Only categories register drag targets. Pinning always requires a separate tap.
                if (showShortcut) {
                    val context = LocalContext.current
                    // Keep the category list's natural width. Wrap the offer inside that width.
                    val offer = pin.fillMaxWidth().width(IntrinsicSize.Min).shadow(BubbleElevation.Menu, shape)
                    BubbleGroupedRow(0, 1, offer) {
                        BubbleListRow(
                            Modifier.clickable(role = Role.Button) {
                                dial.pinExpense { ExpenseShortcut.request(context, EntryAction.PIN_EXPENSE) }
                            }.padding(horizontal = 10.dp, vertical = 9.dp),
                            spacing = 8.dp,
                            leading = {
                                Image(painterResource(R.drawable.ic_shortcut_expense), null, Modifier.size(32.dp))
                            },
                        ) {
                            Text(stringResource(R.string.expense_shortcut_pin),
                                style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.expense_shortcut_pin_hint),
                                style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        }
                    }
                }
                if (choices.isNotEmpty()) Column(rows.shadow(BubbleElevation.Menu, shape)) {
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
                                    .clickable { dial.select(category, onSelect) }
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
}

// Short landscape windows may only have room beside the bolt.
private fun Modifier.layoutAtAnchor(anchor: Rect, topInset: Int, bottomInset: Int) = layout { measurable, constraints ->
    val gap = 10.dp.roundToPx()
    val top = topInset + gap
    val height = (constraints.maxHeight - top - bottomInset - gap).coerceAtLeast(0)
    val above = (anchor.top.roundToInt() - top - gap).coerceIn(0, height)
    // The anchor is measured in physical coordinates. Place the menu from the logical start.
    val rtl = layoutDirection == LayoutDirection.Rtl
    val start = if (rtl) constraints.maxWidth - anchor.right.roundToInt() else anchor.left.roundToInt()
    val end = if (rtl) constraints.maxWidth - anchor.left.roundToInt() else anchor.right.roundToInt()
    val sideWidth = (start - 2 * gap).coerceAtMost(constraints.maxWidth)
    val beside = sideWidth >= 164.dp.roundToPx() && measurable.maxIntrinsicHeight(constraints.maxWidth) > above
    val child = measurable.measure(constraints.copy(
        maxWidth = if (beside) sideWidth else constraints.maxWidth,
        maxHeight = if (beside) height else above,
    ))
    val menuEnd = if (beside) start - gap else end
    val x = (menuEnd - child.width).coerceIn(0, constraints.maxWidth - child.width)
    val y = (if (beside) anchor.bottom.roundToInt() else anchor.top.roundToInt() - gap) - child.height
    layout(constraints.maxWidth, child.height) {
        child.placeRelative(x, y.coerceAtLeast(top))
    }
}
