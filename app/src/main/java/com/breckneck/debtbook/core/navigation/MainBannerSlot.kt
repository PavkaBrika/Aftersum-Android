package com.breckneck.debtbook.core.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.AdLoads
import com.breckneck.debtbook.core.BannerPlacement
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.SkipReason
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.yandexAdRequest
import com.breckneck.debtbook.settings.ads.AdRemovalBanner
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerAdState
import com.yandex.mobile.ads.compose.BannerEvents
import com.yandex.mobile.ads.compose.BannerSize
import com.yandex.mobile.ads.compose.rememberBannerAdState
import kotlinx.coroutines.delay

@Composable
internal fun MainBannerSlot(
    activity: MainActivity,
    inAdRemoval: Boolean,
    placement: BannerPlacement,
    preview: Boolean,
    onSize: (Int) -> Unit,
) {
    val lifecycle by activity.lifecycle.currentStateAsState()
    var visible by remember(placement, inAdRemoval) { mutableStateOf(false) }
    LaunchedEffect(visible, placement, preview, lifecycle) {
        if (visible && placement == BannerPlacement.Promotion && !preview && lifecycle == Lifecycle.State.RESUMED) {
            activity.recordPromoBannerShown()
        }
    }
    LaunchedEffect(inAdRemoval, placement) {
        if (inAdRemoval && placement.hasBottomAd) {
            activity.adAnalytics.skipped(SkipReason.Screen, activity.adScreen(), AdFormat.Banner)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { onSize(it.height) }) {
        if (inAdRemoval || maxWidth < 1.dp) return@BoxWithConstraints
        if (placement.hasBottomAd) {
            // Keep one sticky state across tabs, independent of the feed's eligibility or load result.
            val margin = if (maxWidth >= 356.dp) 12.dp else 4.dp
            val width = maxWidth - (margin + bottomInset) * 2
            val framed = width >= 300.dp
            var refresh by remember { mutableIntStateOf(0) }
            val banner = rememberNetworkBanner(
                activity, BannerSize.Sticky(if (framed) width else maxWidth), AdFormat.Banner,
                onRefresh = { refresh++ },
            )
            if (banner != null) key(banner) {
                StickyBannerCard(margin, framed, refresh) {
                    Banner(banner, Modifier.fillMaxWidth().testTag("bottomBanner"))
                }
            }
        }
        AnimatedVisibility(
            modifier = Modifier.onSizeChanged { visible = it.height > 0 && it.width > 0 },
            visible = placement == BannerPlacement.Promotion,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        ) {
            val price by activity.removeAdsPurchase.offerPrice.collectAsStateWithLifecycle()
            AdRemovalBanner(
                priceKopecks = price,
                onClick = { activity.openAdRemovalPromotion(preview = preview, fromBanner = true) },
            )
        }
    }
}

internal val stickyMargin = 3.dp
internal val bottomInset = 6.dp
internal val inlineInset = 8.dp

@Composable
internal fun StickyBannerCard(
    margin: Dp,
    framed: Boolean,
    refresh: Int = 0,
    animate: Boolean = LocalContext.current.screenAnimationsEnabled(),
    content: @Composable () -> Unit,
) {
    val entry = remember { MutableTransitionState(!animate).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = entry,
        enter = expandVertically(tween(280, easing = LinearOutSlowInEasing), expandFrom = Alignment.Top) +
            fadeIn(tween(180)),
    ) {
        if (framed) {
            BannerFrame(
                Modifier.padding(horizontal = margin, vertical = stickyMargin)
                    .dropShadow(RoundedCornerShape(16.dp), BubbleElevation.PillShadow),
                radius = 16.dp,
                inset = bottomInset,
            ) {
                if (animate) key(refresh) { BannerLoadingLine() }
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
private fun BannerLoadingLine() {
    // Both SDK callbacks can precede the first painted frame. The creative draws
    // over this non-interactive placeholder as soon as it can, without waiting
    // for a timer. Stop animating underneath it even if the SDK stays silent.
    var starting by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(8_000)
        starting = false
    }
    if (starting) {
        val colors = bubbleColors()
        LinearProgressIndicator(
            modifier = Modifier.width(100.dp).height(3.dp).testTag("bannerLoading").clearAndSetSemantics { },
            color = colors.action,
            trackColor = colors.mint,
        )
    }
}

// Only the background is rounded. The SDK owns the entire rectangular creative,
// including its disclosure, menu and hit targets. Never clip or scale its corners.
@Composable
internal fun BannerFrame(
    modifier: Modifier = Modifier,
    radius: Dp,
    inset: Dp,
    content: @Composable () -> Unit,
) {
    // Match the Yandex template so the inset and the ad read as one rounded card.
    val background = if (LocalDebtBookDarkTheme.current) Color(0xFF181818) else Color.White
    Box(
        modifier.fillMaxWidth()
            .background(background, RoundedCornerShape(radius))
            .padding(inset),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
internal fun rememberNetworkBanner(
    activity: MainActivity,
    size: BannerSize,
    format: AdFormat,
    enabled: Boolean = true,
    inlineHost: ScreenBanner? = null,
    darkTheme: Boolean = LocalDebtBookDarkTheme.current,
    onRefresh: () -> Unit = {},
): BannerAdState? = key(activity, size, format, darkTheme, inlineHost) {
    val scope = rememberCoroutineScope()
    val analytics = activity.adAnalytics
    val lifecycle by activity.lifecycle.currentStateAsState()
    val callbacks = remember(activity, format) { BannerCallbacks(activity, format, inlineHost, onRefresh) }
    val state = rememberBannerAdState(adSize = size, events = callbacks.events)
    val loads = remember(state, callbacks, scope) {
        AdLoads(scope, analytics, format, allowed = {
            val placement = activity.bannerPlacement.value
            !activity.fullscreenReserved && !callbacks.loaded && when (format) {
                AdFormat.Banner -> placement.hasBottomAd
                AdFormat.InlineBanner -> inlineHost != null && activity.inlineAllowed(inlineHost.screen)
                AdFormat.InlineNative, AdFormat.Interstitial -> false
            }
        }) { request ->
            callbacks.pending = request
            val id = when {
                format == AdFormat.InlineBanner -> BuildConfig.INLINE_BANNER_ID
                BuildConfig.DEBUG -> "demo-banner-yandex"
                else -> "R-M-1753297-1"
            }
            state.loadAd(yandexAdRequest(id, darkTheme))
        }
    }
    DisposableEffect(loads) {
        callbacks.active = true
        onDispose {
            callbacks.active = false
            loads.cancel()
        }
    }
    DisposableEffect(loads, lifecycle, enabled) {
        val foreground = enabled && lifecycle == Lifecycle.State.RESUMED
        loads.foreground(foreground)
        if (foreground && !callbacks.started) {
            callbacks.started = true
            loads.request()
        }
        onDispose { loads.foreground(false) }
    }
    state.takeIf { enabled && callbacks.loaded }
}

// After the first successful load only the SDK owns refreshes.
private class BannerCallbacks(
    activity: MainActivity,
    format: AdFormat,
    inlineHost: ScreenBanner?,
    onRefresh: () -> Unit,
) {
    var started = false
    var loaded by mutableStateOf(false)
    var active = false
    var pending: AdLoads.Request? = null
    private var impressed = false
    private val analytics = activity.adAnalytics
    val events = BannerEvents(
        onAdLoaded = {
            if (active) {
                if (loaded) {
                    onRefresh()
                    analytics.loaded(format, null)
                } else {
                    loaded = pending?.loaded() == true
                }
                pending = null
                impressed = false
            }
        },
        onAdFailedToLoad = { error ->
            if (active) {
                if (loaded) analytics.failed(format, null, error.code, retry = false)
                else pending?.failed(error.code)
                pending = null
            }
        },
        onAdClicked = {
            if (active && loaded && inlineHost != null && activity.inlineAllowed(inlineHost.screen)) {
                analytics.clicked(format, inlineHost.screen)
            }
        },
        onImpression = {
            if (active && loaded && !impressed && !activity.fullscreenReserved &&
                (inlineHost == null || activity.inlineAllowed(inlineHost.screen))) {
                impressed = true
                analytics.impression(format, activity.adScreen())
            }
        },
    )
}
