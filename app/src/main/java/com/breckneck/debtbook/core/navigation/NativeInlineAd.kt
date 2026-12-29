package com.breckneck.debtbook.core.navigation

import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.AdLoads
import com.breckneck.debtbook.core.ui.theme.BubbleColors
import com.breckneck.debtbook.core.ui.theme.LocalDebtBookDarkTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.yandexAdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.nativeads.NativeAd
import com.yandex.mobile.ads.nativeads.NativeAdEventListener
import com.yandex.mobile.ads.nativeads.NativeAdLoadListener
import com.yandex.mobile.ads.nativeads.NativeAdLoader
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun rememberNativeRow(
    host: ScreenBanner,
    width: Dp,
    enabled: Boolean,
    gap: Dp,
): (@Composable () -> Unit)? {
    val density = LocalDensity.current
    val widthPx = with(density) { width.roundToPx() }
    val dark = LocalDebtBookDarkTheme.current
    val colors = bubbleColors()
    val scope = rememberCoroutineScope()
    val resumed = host.activity.lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val slot = remember(host, widthPx, density, dark) { NativeSlot(host, scope, widthPx, colors, dark) }
    DisposableEffect(slot) { onDispose { slot.dispose() } }
    DisposableEffect(slot, enabled, resumed) {
        slot.foreground(enabled && resumed)
        onDispose { slot.foreground(false) }
    }
    val card = slot.card?.takeIf { enabled } ?: return null
    val height = with(density) { card.measuredHeight.toDp() }
    val entrance = Modifier.inlineEntrance(card)
    return {
        InlineBannerRow(entrance, footerGap = gap, rowHeight = height + inlineInset * 2) {
            BannerFrame(radius = 20.dp, inset = inlineInset) {
                // The SDK binds once per creative. Lazy disposal only detaches its view.
                key(card) {
                    AndroidView(
                        factory = { context -> FrameLayout(context).apply { addView(card) } },
                        modifier = Modifier.fillMaxWidth().testTag("inlineNative-${host.screen.value}"),
                        onRelease = { it.removeAllViews() },
                    )
                }
            }
        }
    }
}

private class NativeSlot(
    private val host: ScreenBanner,
    scope: CoroutineScope,
    private val width: Int,
    private val colors: BubbleColors,
    private val dark: Boolean,
) : NativeAdEventListener {
    private val activity = host.activity
    private val loader = NativeAdLoader(activity.applicationContext)
    private val format = AdFormat.InlineNative
    private var started = false
    private var active = false
    private var impressed = false
    private var creative: NativeAd? = null
    var card by mutableStateOf<View?>(null)
        private set

    private val loads = AdLoads(scope, activity.adAnalytics, format, allowed = {
        creative == null && activity.inlineAllowed(host.screen)
    }) { request ->
        loader.loadAd(yandexAdRequest(BuildConfig.INLINE_NATIVE_ID, dark), object : NativeAdLoadListener {
            override fun onAdFailedToLoad(error: AdRequestError) = request.failed(error.code)

            override fun onAdLoaded(nativeAd: NativeAd) {
                if (!request.loaded()) return
                val view = try {
                    bindNativeCard(activity, nativeAd, width, colors)
                } catch (_: RuntimeException) {
                    null
                }
                if (view == null) {
                    activity.adAnalytics.bindFailed(host.screen)
                    return
                }
                creative = nativeAd
                nativeAd.setNativeAdEventListener(this@NativeSlot)
                card = view
            }
        })
    }

    fun foreground(visible: Boolean) {
        active = visible
        loads.foreground(visible)
        if (visible && !started) {
            started = true
            loads.request()
        }
    }

    override fun onImpression(impressionData: ImpressionData?) {
        if (active && !impressed && activity.inlineAllowed(host.screen)) {
            impressed = true
            activity.adAnalytics.impression(format, host.screen)
        }
    }

    override fun onAdClicked() {
        if (active && activity.inlineAllowed(host.screen)) activity.adAnalytics.clicked(format, host.screen)
    }

    fun dispose() {
        active = false
        loads.cancel()
        loader.cancelLoading()
        creative?.setNativeAdEventListener(null)
        creative = null
    }
}
