package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.components.LocalBubbleFooterInset
import com.breckneck.debtbook.core.ui.components.bubbleAddFabSize
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerSize
import kotlin.math.roundToInt

private val inlineHeight = 100.dp
private val fabGutter = bubbleAddFabSize + 8.dp

/** Only the active route may own an additional inline ad. */
internal class ScreenBanner(val activity: MainActivity, val screen: AdScreen) {
    var besideFab by mutableStateOf(false)
}

internal val LocalScreenBanner = compositionLocalOf<ScreenBanner?> { null }

@Composable
internal fun showFabLabel() = LocalScreenBanner.current?.besideFab != true

/** Keep the SDK state outside lazy items and pagers, including while filtering. */
@Composable
internal fun rememberInlineBanner(
    screen: AdScreen,
    padding: PaddingValues,
    eligible: Boolean,
    topOverlay: Dp = 0.dp,
    footerGap: Dp = 0.dp,
): (@Composable () -> Unit)? {
    val host = LocalScreenBanner.current ?: return null
    if (host.screen != screen || !LocalRouteActive.current) return null
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val available = with(density) { window.width.toDp() }
    val hasFab = screen == AdScreen.Debts || screen == AdScreen.Finances || screen == AdScreen.Goals
    val gutter = if (hasFab) fabGutter else 0.dp
    val slotWidth = available - padding.calculateLeftPadding(direction) -
        padding.calculateRightPadding(direction) - inlineInset * 2
    val footer = LocalBubbleFooterInset.current
    val fits = with(density) {
        // Padding reserves room at the ends of the scroll range. It is not a clip
        // rectangle: the entries between those ends can use the full list viewport.
        val height = window.height.toDp()
        val room = height - padding.calculateTopPadding() - topOverlay - footer
        InlinePlacement.fits(slotWidth.value, height.value, room.value)
    }
    // A collapsing header can cross this threshold several times on the same screen.
    // Keep the SDK state while it is hidden so that scrolling never reloads a banner.
    val width = slotWidth - gutter
    if (width <= 0.dp) return null
    val state = rememberNetworkBanner(
        host.activity,
        BannerSize.Inline(width = width, maxHeight = inlineHeight),
        AdFormat.InlineBanner,
        enabled = eligible && fits,
    ) ?: return null
    return {
        InlineBannerRow(
            fabClearance = if (hasFab) padding.calculateBottomPadding() else 0.dp,
            onBesideFab = { host.besideFab = it },
            footerGap = if (screen == AdScreen.Goal || screen == AdScreen.Analytics) stickyMargin else footerGap,
        ) {
            BannerFrame(radius = 20.dp, inset = inlineInset) {
                Banner(state, Modifier.testTag("inlineBanner-${screen.value}"))
            }
        }
    }
}

// The scroll range extends to the system bars, but a second ad must not count an
// impression behind the tabs or the sticky banner. Only the actual footer is a
// viewport boundary. The FAB has a separate horizontal lane, never a horizontal cut.
@Composable
internal fun InlineBannerRow(
    fabClearance: Dp,
    onBesideFab: (Boolean) -> Unit,
    footerGap: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val bottomBar = LocalBubbleFooterInset.current
    val density = LocalDensity.current
    val footerPx = with(density) { (bottomBar - footerGap).roundToPx().coerceAtLeast(0) }
    val clearancePx = with(density) { fabClearance.roundToPx() }
    // Start collapsing before the ad reaches the expanded button, in either direction.
    val approach = with(density) { 40.dp.roundToPx() }
    val hasFab = fabClearance > 0.dp
    var visibleHeight by remember { mutableIntStateOf(0) }
    val visible by remember { derivedStateOf { visibleHeight > 0 } }
    DisposableEffect(Unit) { onDispose { onBesideFab(false) } }
    Box(
        Modifier.fillMaxWidth().height(inlineHeight + inlineInset * 2)
            .padding(end = if (hasFab) fabGutter else 0.dp)
            .onGloballyPositioned {
                val height = it.findRootCoordinates().size.height
                val footerTop = height - footerPx
                val fabTop = height - clearancePx
                val y = it.positionInRoot().y.roundToInt()
                visibleHeight = (footerTop - y).coerceIn(0, it.size.height)
                onBesideFab(hasFab && y + it.size.height > fabTop - approach && y < footerTop + approach)
            },
    ) {
        if (visible) {
            Box(
                Modifier.clipToBounds().layout { measurable, constraints ->
                    val child = measurable.measure(constraints)
                    layout(child.width, visibleHeight.coerceAtMost(child.height)) { child.place(0, 0) }
                },
                contentAlignment = Alignment.Center,
            ) { content() }
        }
    }
}

internal fun LazyListScope.inlineAd(banner: @Composable () -> Unit, gap: Dp = 0.dp) {
    item(key = "inlineAd", contentType = "inlineAd") {
        Box(Modifier.fillMaxWidth().padding(vertical = gap)) { banner() }
    }
}

/** Keep the original record keys and round both halves of a Bubble group independently. */
internal fun LazyListScope.adSections(
    count: Int,
    after: Int?,
    banner: (@Composable () -> Unit)?,
    gap: Dp = 12.dp,
    rows: LazyListScope.(start: Int, count: Int) -> Unit,
) {
    if (banner == null || after == null || after !in 1..count) {
        rows(0, count)
        return
    }
    rows(0, after)
    inlineAd(banner, gap)
    if (after < count) rows(after, count - after)
}
