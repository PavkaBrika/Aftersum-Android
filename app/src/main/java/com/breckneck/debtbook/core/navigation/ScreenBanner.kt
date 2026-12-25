package com.breckneck.debtbook.core.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.InlineAdExperiment
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.LocalBubbleFooterInset
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerSize
import kotlin.math.roundToInt

private val inlineHeight = 100.dp

/** Only the active route may own an additional inline ad. */
internal class ScreenBanner(val activity: MainActivity, val screen: AdScreen) {
    var format by mutableStateOf<AdFormat?>(null)
        private set

    suspend fun enroll() {
        if (format != null) return
        val assigned = InlineAdExperiment.assign(activity.applicationContext) ?: return
        if (format != null || !activity.inlineAllowed(screen) ||
            activity.lifecycle.currentState != Lifecycle.State.RESUMED) return
        activity.adAnalytics.eligible(assigned, screen)
        format = assigned
    }
}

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
    val width = available - padding.calculateLeftPadding(direction) -
        padding.calculateRightPadding(direction) - inlineInset * 2
    val footer = LocalBubbleFooterInset.current
    val fits = with(density) {
        // Count the space between panels independently of the trailing scroll padding.
        val height = window.height.toDp()
        val room = height - padding.calculateTopPadding() - topOverlay - footer
        InlinePlacement.fits(width.value, height.value, room.value)
    }
    // A collapsing header can cross this threshold several times on the same screen.
    // Keep the SDK state while it is hidden so that scrolling never reloads a banner.
    if (width <= 0.dp) return null
    val resumed = host.activity.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val enabled = eligible && fits
    LaunchedEffect(host, enabled, resumed) {
        if (enabled && resumed) host.enroll()
    }
    val gap = if (screen == AdScreen.Goal || screen == AdScreen.Analytics) stickyMargin else footerGap
    val format = host.format ?: return null
    if (format == AdFormat.InlineNative) {
        return rememberNativeRow(host, width, enabled, gap)
    }
    val state = rememberNetworkBanner(
        host.activity,
        BannerSize.Inline(width = width, maxHeight = inlineHeight),
        AdFormat.InlineBanner,
        enabled = enabled,
        inlineHost = host,
    ) ?: return null
    val entrance = rememberInlineEntrance(state)
    return {
        InlineBannerRow(footerGap = gap, modifier = entrance) {
            BannerFrame(radius = 20.dp, inset = inlineInset) {
                Banner(state, Modifier.testTag("inlineBanner-${screen.value}"))
            }
        }
    }
}

// Run from load time, outside the lazy item. Scrolling an already loaded ad back into
// view never replays the animation or changes the measured size of the SDK view.
@Composable
internal fun rememberInlineEntrance(creative: Any, animate: Boolean = LocalContext.current.screenAnimationsEnabled()): Modifier {
    if (!animate) return Modifier
    val progress = remember(creative) { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(280, easing = LinearOutSlowInEasing)) }
    return Modifier.clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        layout(child.width, (child.height * progress.value).roundToInt()) { child.place(0, 0) }
    }
}

// Only the fixed footer bounds the viewport. Floating actions draw above the
// list and receive taps in their own bounds, just as they do over other rows.
@Composable
internal fun InlineBannerRow(
    footerGap: Dp = 0.dp,
    rowHeight: Dp = inlineHeight + inlineInset * 2,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val footer = LocalBubbleFooterInset.current
    val clearancePx = with(LocalDensity.current) { (footer - footerGap).roundToPx().coerceAtLeast(0) }
    var visibleHeight by remember { mutableIntStateOf(0) }
    val visible by remember { derivedStateOf { visibleHeight > 0 } }
    Box(
        modifier.fillMaxWidth().height(rowHeight)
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
