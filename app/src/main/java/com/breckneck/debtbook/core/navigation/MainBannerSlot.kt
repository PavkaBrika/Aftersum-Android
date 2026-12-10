package com.breckneck.debtbook.core.navigation

import android.util.Log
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
    LaunchedEffect(inAdRemoval, placement, preview, lifecycle) {
        if (!inAdRemoval && placement == BannerPlacement.Promotion && !preview && lifecycle == Lifecycle.State.RESUMED) {
            activity.recordPromoBannerShown()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().onSizeChanged { onSize(it.height) }) {
        if (inAdRemoval || maxWidth < 1.dp) return@BoxWithConstraints
        if (placement == BannerPlacement.Ad) {
            NetworkBanner(maxWidth)
        }
        AnimatedVisibility(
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
private fun NetworkBanner(width: Dp) {
    key(width) {
        var loaded by remember { mutableStateOf(false) }
        val state = rememberBannerAdState(
            adSize = BannerSize.Sticky(width),
            events = BannerEvents(
                onAdLoaded = {
                    loaded = true
                    Log.i("BANNER AD", "Banner loaded")
                },
                onAdFailedToLoad = { error ->
                    Log.e("BANNER AD", "Banner load failed: ${error.description}")
                },
                onAdClicked = { Log.i("BANNER AD", "Banner clicked") },
                onImpression = { Log.i("BANNER AD", "Banner impression") },
            ),
        )
        LaunchedEffect(state) {
            val id = if (BuildConfig.DEBUG) "demo-banner-yandex" else "R-M-1753297-1"
            state.loadAd(AdRequest.Builder(id).build())
        }
        Banner(state, Modifier.layout { measurable, constraints ->
            val banner = measurable.measure(constraints)
            layout(banner.width, if (loaded) banner.height else 0) {
                if (loaded) banner.placeRelative(0, 0)
            }
        })
    }
}
