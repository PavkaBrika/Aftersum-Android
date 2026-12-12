package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DonutSmall
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.ui.theme.bubbleColors

private data class BarTab(val destination: MainTab, val title: Int, val icon: ImageVector)

private val barTabs = listOf(
    BarTab(MainTab.OVERVIEW, R.string.overview_title, Icons.Outlined.Dashboard),
    BarTab(MainTab.FINANCES, R.string.finances, Icons.Outlined.DonutSmall),
    BarTab(MainTab.DEBTS, R.string.debts, Icons.Outlined.MenuBook),
    BarTab(MainTab.GOALS, R.string.goals, Icons.Outlined.Flag),
    BarTab(MainTab.SETTINGS, R.string.settings, Icons.Outlined.Tune),
)

internal val LocalHostedTabBarHeight = compositionLocalOf<Dp?> { null }

/** Keep the content clear of the shared panel. Previews can render their own panel. */
@Composable
internal fun BubbleScreenTabs(destination: MainTab) {
    val hostedHeight = LocalHostedTabBarHeight.current
    if (hostedHeight == null) {
        BubbleBottomBar(destination, {})
    } else {
        Spacer(Modifier.height(hostedHeight))
    }
}

/** Place above the system gesture inset. The host supplies the current nav graph destination. */
@Composable
internal fun BubbleBottomBar(
    destination: MainTab,
    onDestinationSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = barTabs.indexOfFirst { it.destination == destination }
    if (selectedIndex < 0) return

    val colors = bubbleColors()
    val layoutDirection = LocalLayoutDirection.current
    val labels = barTabs.map { stringResource(it.title) }
    val labelStyle = LocalTextStyle.current.copy(fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.sp)
    val measurer = rememberTextMeasurer()
    val boldStyle = labelStyle.copy(fontWeight = FontWeight.Bold)
    val longest = with(LocalDensity.current) {
        labels.maxOf { measurer.measure(it, style = boldStyle, maxLines = 1).size.width }.toDp()
    }
    val position by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "Selected tab",
    )

    Box(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("bubbleBottomBar-${destination.key}"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
            shape = CircleShape,
            color = colors.paper,
            border = BorderStroke(1.dp, colors.border),
            shadowElevation = 3.dp,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                if (maxWidth <= 0.dp) return@BoxWithConstraints
                val slot = maxWidth / barTabs.size
                // Keep the whole translated label inside the curved ends, even with scaled text.
                val compact = longest + 10.dp > slot
                val otherWidth = if (compact) 48.dp.coerceAtMost(slot) else slot
                val activeWidth = maxWidth - otherWidth * (barTabs.size - 1)
                val showActiveLabel = activeWidth >= longest + 12.dp
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier.width(activeWidth).fillMaxHeight()
                            .graphicsLayer {
                                val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
                                translationX = direction * otherWidth.toPx() * position
                            }
                            .background(colors.selectedTab, CircleShape).testTag("bottomTabIndicator"),
                    )
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()) {
                    barTabs.forEachIndexed { index, tab ->
                        val selected = tab.destination == destination
                        val tint = if (selected) Color(0xFF203D26) else colors.muted
                        val label = labels[index]
                        val expansion = if (compact) animateFloatAsState(
                            if (selected) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "Tab width",
                        ).value else 0f
                        val weight = 1f + expansion * (activeWidth / otherWidth - 1f)
                        val tabModifier = Modifier.weight(weight).fillMaxHeight().heightIn(min = 50.dp)
                            .clip(CircleShape)
                            .testTag("bottomTab-${tab.destination.key}")
                            .selectable(selected, role = Role.Tab) { onDestinationSelected(tab.destination) }
                        val caption = !compact || (selected && showActiveLabel)
                        val description = if (caption) null else label
                        Column(
                            tabModifier.padding(horizontal = 1.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                        ) {
                            Icon(tab.icon, description, Modifier.size(21.dp), tint = tint)
                            if (caption) Text(
                                label, Modifier.graphicsLayer { alpha = if (compact) expansion else 1f },
                                color = tint, style = if (selected) boldStyle else labelStyle,
                                textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
