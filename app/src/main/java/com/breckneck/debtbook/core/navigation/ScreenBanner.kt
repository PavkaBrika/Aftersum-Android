package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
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
import com.yandex.mobile.ads.compose.Banner
import com.yandex.mobile.ads.compose.BannerSize
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private val inlineHeight = 100.dp

/** Only the current screen can fall back to a bottom banner. A covered list never claims its slot. */
internal class ScreenBanner(val activity: MainActivity, val screen: AdScreen) {
    var bottom by mutableStateOf(false)
}

internal val LocalScreenBanner = compositionLocalOf<ScreenBanner?> { null }

/**
 * The SDK state belongs to the screen, outside both the lazy items and the finance pager.
 * A null decision means loading or searching. No banner may start during that time.
 */
@Composable
internal fun rememberInlineBanner(
    screen: AdScreen,
    padding: PaddingValues,
    eligible: Boolean?,
    topOverlay: Dp = 0.dp,
): (@Composable () -> Unit)? {
    val host = LocalScreenBanner.current ?: return null
    if (host.screen != screen || !LocalRouteActive.current) return null
    val direction = LocalLayoutDirection.current
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val available = with(density) { window.width.toDp() }
    val width = available -
        padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction)
    val inline = eligible == true && width >= 200.dp
    if (eligible != null && !inline) {
        LaunchedEffect(host) {
            // Restored tabs can emit a stale empty collection before refreshing their rows.
            delay(400)
            host.bottom = true
            try {
                awaitCancellation()
            } finally {
                host.bottom = false
            }
        }
    }
    if (width < 200.dp) return null
    val state = rememberNetworkBanner(
        host.activity,
        BannerSize.Inline(width = width, maxHeight = inlineHeight),
        AdFormat.InlineBanner,
        enabled = inline,
    ) ?: return null
    val top = with(density) { (padding.calculateTopPadding() + topOverlay).roundToPx() }
    val bottom = window.height - with(density) { padding.calculateBottomPadding().roundToPx() }
    return {
        InlineBannerViewport(top, bottom) {
            Banner(state, Modifier.testTag("inlineBanner-${screen.value}"))
        }
    }
}

// The feed scrolls behind floating controls. Clip this item's drawing and hit area to
// the unobstructed viewport. Scrolling updates only the layer until the threshold changes.
@Composable
internal fun InlineBannerViewport(top: Int, bottom: Int, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(IntRange.EMPTY) }
    var attached by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(inlineHeight)
            .onGloballyPositioned {
                val y = it.positionInRoot().y.roundToInt()
                val height = it.size.height
                val start = (top - y).coerceIn(0, height)
                val end = (bottom - y).coerceIn(0, height)
                visible = start until end
                // The SDK cannot see the floating Compose controls. Don't let a sliver
                // at the edge trigger an impression before half of the slot is visible.
                attached = height > 0 && (end - start) * 2 >= height
            }
            .graphicsLayer {
                val rows = visible
                clip = true
                shape = if (rows.first == 0 && rows.last + 1 >= size.height) {
                    RectangleShape
                } else GenericShape { size, _ ->
                    if (!rows.isEmpty()) addRect(Rect(0f, rows.first.toFloat(), size.width, rows.last + 1f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (attached) content()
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
