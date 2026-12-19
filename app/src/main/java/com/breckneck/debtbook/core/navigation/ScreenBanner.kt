package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerSize
import kotlin.math.roundToInt

private val inlineHeight = 100.dp

/** Only the active route may own an additional inline ad. */
internal class ScreenBanner(val activity: MainActivity, val screen: AdScreen)

internal val LocalScreenBanner = compositionLocalOf<ScreenBanner?> { null }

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
    val width = available - padding.calculateLeftPadding(direction) -
        padding.calculateRightPadding(direction) - inlineInset * 2
    val footer = LocalBubbleFooterInset.current
    val clearance = when {
        hasFab -> padding.calculateBottomPadding()
        screen == AdScreen.Goal || screen == AdScreen.Analytics -> footer - stickyMargin
        else -> footer - footerGap
    }
    val fits = with(density) {
        // Count the space between panels independently of the trailing scroll padding.
        val height = window.height.toDp()
        val room = height - padding.calculateTopPadding() - topOverlay - footer
        InlinePlacement.fits(width.value, height.value, room.value)
    }
    // A collapsing header can cross this threshold several times on the same screen.
    // Keep the SDK state while it is hidden so that scrolling never reloads a banner.
    if (width <= 0.dp) return null
    val state = rememberNetworkBanner(
        host.activity,
        BannerSize.Inline(width = width, maxHeight = inlineHeight),
        AdFormat.InlineBanner,
        enabled = eligible && fits,
    ) ?: return null
    return {
        InlineBannerRow(clearance) {
            BannerFrame(radius = 20.dp, inset = inlineInset) {
                Banner(state, Modifier.testTag("inlineBanner-${screen.value}"))
            }
        }
    }
}

// Reserve the full row so the records never move as the ad enters the viewport.
// Keep scrolling and hit testing out of the docked controls, even with two actions.
@Composable
internal fun InlineBannerRow(bottomClearance: Dp, content: @Composable () -> Unit) {
    val clearancePx = with(LocalDensity.current) { bottomClearance.roundToPx() }
    var visibleHeight by remember { mutableIntStateOf(0) }
    val visible by remember { derivedStateOf { visibleHeight > 0 } }
    Box(
        Modifier.fillMaxWidth().height(inlineHeight + inlineInset * 2)
            .onGloballyPositioned {
                val bottom = it.findRootCoordinates().size.height - clearancePx
                visibleHeight = (bottom - it.positionInRoot().y.roundToInt()).coerceIn(0, it.size.height)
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
