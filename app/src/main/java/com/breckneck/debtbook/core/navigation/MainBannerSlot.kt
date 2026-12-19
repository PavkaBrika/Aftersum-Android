package com.breckneck.debtbook.core.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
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
import com.breckneck.debtbook.settings.ads.AdRemovalBanner
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerAdState
import com.yandex.mobile.ads.compose.BannerEvents
import com.yandex.mobile.ads.compose.BannerSize
import com.yandex.mobile.ads.compose.rememberBannerAdState

@Composable
internal fun MainBannerSlot(
    activity: MainActivity,
    inAdRemoval: Boolean,
    placement: BannerPlacement,
    preview: Boolean,
    screenBanner: ScreenBanner?,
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
        if (inAdRemoval && (placement == BannerPlacement.Ad || placement == BannerPlacement.Adaptive)) {
            activity.adAnalytics.skipped(SkipReason.Screen, activity.adScreen(), AdFormat.Banner)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { onSize(it.height) }) {
        if (inAdRemoval || maxWidth < 1.dp) return@BoxWithConstraints
        if (placement == BannerPlacement.Ad || (placement == BannerPlacement.Adaptive && screenBanner?.bottom != false)) {
            val banner = rememberNetworkBanner(activity, BannerSize.Sticky(maxWidth), AdFormat.Banner)
            if (banner != null) Banner(banner, Modifier.fillMaxWidth())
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

@Composable
internal fun rememberNetworkBanner(
    activity: MainActivity,
    size: BannerSize,
    format: AdFormat,
    enabled: Boolean = true,
): BannerAdState? = key(activity, size, format) {
    val scope = rememberCoroutineScope()
    val analytics = activity.adAnalytics
    val lifecycle by activity.lifecycle.currentStateAsState()
    val callbacks = remember(activity, format) { BannerCallbacks(activity, format) }
    val state = rememberBannerAdState(adSize = size, events = callbacks.events)
    val loads = remember(state, callbacks, scope) {
        AdLoads(scope, analytics, format, allowed = {
            val placement = activity.bannerPlacement.value
            !activity.fullscreenReserved && !callbacks.loaded && (placement == BannerPlacement.Adaptive ||
                (format == AdFormat.Banner && placement == BannerPlacement.Ad))
        }) { request ->
            callbacks.pending = request
            val id = if (BuildConfig.DEBUG) "demo-banner-yandex" else "R-M-1753297-1"
            state.loadAd(AdRequest.Builder(id).build())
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
private class BannerCallbacks(activity: MainActivity, format: AdFormat) {
    var started = false
    var loaded by mutableStateOf(false)
    var active = false
    var pending: AdLoads.Request? = null
    private var impressed = false
    private val analytics = activity.adAnalytics
    val events = BannerEvents(
        onAdLoaded = {
            if (active) {
                if (loaded) analytics.loaded(format, null)
                else loaded = pending?.loaded() == true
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
        onImpression = {
            if (active && loaded && !impressed && !activity.fullscreenReserved) {
                impressed = true
                analytics.impression(format, activity.adScreen())
            }
        },
    )
}
