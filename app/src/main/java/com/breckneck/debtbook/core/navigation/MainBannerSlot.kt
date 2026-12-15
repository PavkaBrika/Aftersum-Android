package com.breckneck.debtbook.core.navigation

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.AdLoads
import com.breckneck.debtbook.core.SkipReason
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.BannerPlacement
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.settings.ads.AdRemovalBanner
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerEvents
import com.yandex.mobile.ads.compose.BannerSize
import com.yandex.mobile.ads.compose.rememberBannerAdState

@Composable
internal fun MainBannerSlot(activity: MainActivity, inAdRemoval: Boolean, onSize: (Int) -> Unit) {
    val scheduledPlacement by activity.bannerPlacement.collectAsStateWithLifecycle()
    val preview = if (BuildConfig.DEBUG) {
        val enabled by (activity.application as App).debugAdRemovalBannerEnabled.collectAsStateWithLifecycle()
        enabled
    } else {
        false
    }
    val placement = if (preview) BannerPlacement.Promotion else scheduledPlacement
    val lifecycle by activity.lifecycle.currentStateAsState()
    var visible by remember(placement, inAdRemoval) { mutableStateOf(false) }
    LaunchedEffect(visible, placement, preview, lifecycle) {
        if (visible && placement == BannerPlacement.Promotion && !preview && lifecycle == Lifecycle.State.RESUMED) {
            activity.recordPromoBannerShown()
        }
    }
    LaunchedEffect(inAdRemoval, placement) {
        if (inAdRemoval && placement == BannerPlacement.Ad) {
            activity.adAnalytics.skipped(SkipReason.Screen, activity.adScreen(), AdFormat.Banner)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { onSize(it.height) }) {
        if (inAdRemoval || maxWidth < 1.dp) return@BoxWithConstraints
        if (placement == BannerPlacement.Ad) {
            NetworkBanner(maxWidth, activity, lifecycle == Lifecycle.State.RESUMED)
        }
        AnimatedVisibility(
            modifier = Modifier.onSizeChanged { visible = it.height > 0 && it.width > 0 },
            visible = placement == BannerPlacement.Promotion,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        ) {
            AdRemovalBanner(
                onClick = { activity.openAdRemovalPromotion(preview = preview, fromBanner = true) },
            )
        }
    }
}

@Composable
private fun NetworkBanner(width: Dp, activity: MainActivity, resumed: Boolean) {
    key(width) {
        val scope = rememberCoroutineScope()
        val analytics = activity.adAnalytics
        val callbacks = remember { BannerCallbacks(activity) }
        val state = rememberBannerAdState(adSize = BannerSize.Sticky(width), events = callbacks.events)
        val loads = remember(state) {
            AdLoads(scope, analytics, AdFormat.Banner, allowed = {
                !callbacks.loaded && activity.bannerPlacement.value == BannerPlacement.Ad
            }) { request ->
                callbacks.pending = request
                val id = if (BuildConfig.DEBUG) "demo-banner-yandex" else "R-M-1753297-1"
                state.loadAd(AdRequest.Builder(id).build())
            }
        }
        DisposableEffect(loads) {
            callbacks.active = true
            loads.request()
            onDispose {
                callbacks.active = false
                loads.cancel()
            }
        }
        LaunchedEffect(resumed, loads) { loads.foreground(resumed) }
        Banner(state, Modifier.layout { measurable, constraints ->
            val banner = measurable.measure(constraints)
            layout(banner.width, if (callbacks.loaded) banner.height else 0) {
                if (callbacks.loaded) banner.placeRelative(0, 0)
            }
        })
    }
}

// After the first successful load only the SDK owns refreshes.
private class BannerCallbacks(activity: MainActivity) {
    var loaded by mutableStateOf(false)
    var active = false
    var pending: AdLoads.Request? = null
    private var impressed = false
    private val analytics = activity.adAnalytics
    val events = BannerEvents(
        onAdLoaded = {
            if (active) {
                if (loaded) analytics.loaded(AdFormat.Banner, null)
                else loaded = pending?.loaded() == true
                pending = null
                impressed = false
            }
        },
        onAdFailedToLoad = { error ->
            if (active) {
                if (loaded) analytics.failed(AdFormat.Banner, null, error.code, retry = false)
                else pending?.failed(error.code)
                pending = null
            }
        },
        onImpression = {
            if (active && loaded && !impressed) {
                impressed = true
                analytics.impression(AdFormat.Banner, activity.adScreen())
            }
        },
    )
}
