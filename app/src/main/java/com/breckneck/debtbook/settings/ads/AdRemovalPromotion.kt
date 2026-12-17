package com.breckneck.debtbook.settings.ads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleSparkColor
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleIconButton
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import java.text.NumberFormat

@Composable
internal fun AdRemovalPaywall(
    viewModel: RemoveAdsViewModel,
    openingBrowser: Boolean,
    close: () -> Unit,
    buy: (Int) -> Unit,
    restore: () -> Unit,
    checkStatus: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val price = state.purchase?.priceKopecks ?: DEFAULT_REMOVE_ADS_PRICE_KOPECKS
    AdRemovalPaywallContent(
        priceKopecks = price,
        busy = state.busy || openingBrowser,
        message = state.message ?: when (state.purchase?.state) {
            PurchaseState.Owned -> R.string.remove_ads_owned
            PurchaseState.Moved -> R.string.remove_ads_moved
            else -> null
        },
        canBuy = state.purchase?.state != PurchaseState.Owned && viewModel.available,
        close = close,
        buy = { buy(price) },
        restore = restore,
        checkStatus = checkStatus.takeIf { state.purchase?.state == PurchaseState.Pending },
    )
}

@Composable
private fun AdRemovalPaywallContent(
    priceKopecks: Int,
    busy: Boolean,
    message: Int?,
    canBuy: Boolean,
    close: () -> Unit,
    buy: () -> Unit,
    restore: () -> Unit,
    checkStatus: (() -> Unit)? = null,
) {
    val colors = bubbleColors()
    val safeArea = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Surface(Modifier.fillMaxSize(), color = colors.hero, contentColor = colors.ink) {
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(safeArea.only(WindowInsetsSides.Top)),
        ) {
            val viewportHeight = maxHeight
            Layout(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                content = {
                    PaywallIllustration()
                    PaywallOfferPanel(
                        priceKopecks, busy, message, canBuy, buy, restore, checkStatus,
                        insets = safeArea.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                },
            ) { measurables, constraints ->
                val offer = measurables[1].measure(constraints.copy(minHeight = 0))
                val overlap = 18.dp.roundToPx()
                // Give the purchase panel its natural height and let short screens scroll.
                val heroHeight = (viewportHeight.roundToPx() - offer.height + overlap)
                    .coerceAtLeast(124.dp.roundToPx())
                val illustration = measurables[0].measure(Constraints.fixed(constraints.maxWidth, heroHeight))
                layout(constraints.maxWidth, heroHeight + offer.height - overlap) {
                    illustration.placeRelative(0, 0)
                    offer.placeRelative(0, heroHeight - overlap)
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd)
                    .windowInsetsPadding(safeArea.only(WindowInsetsSides.Horizontal))
                    .padding(top = 4.dp, end = 10.dp),
            ) {
                BubbleIconButton(onClick = close, containerColor = colors.heroBorder) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.remove_ads_promo_close),
                        tint = colors.onHero,
                    )
                }
            }
        }
    }
}

@Composable
private fun PaywallOfferPanel(
    priceKopecks: Int,
    busy: Boolean,
    message: Int?,
    canBuy: Boolean,
    buy: () -> Unit,
    restore: () -> Unit,
    checkStatus: (() -> Unit)?,
    insets: WindowInsets,
) {
    val colors = bubbleColors()
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = colors.background,
        contentColor = colors.ink,
    ) {
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(insets),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            ) {
                Text(
                    stringResource(R.string.remove_ads_promo_title, " "),
                    Modifier.padding(top = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.remove_ads_promo_description),
                    Modifier.padding(top = 8.dp, bottom = 16.dp),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.mint,
                    contentColor = colors.onMint,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.remove_ads_promo_one_time),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.remove_ads_promo_no_subscription),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            formattedOfferPrice(priceKopecks),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                AnimatedVisibility(busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = colors.action)
                }
                val note = message ?: R.string.remove_ads_test_mode.takeIf { BuildConfig.DEBUG }
                if (note != null) {
                    Text(
                        stringResource(note),
                        Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                BubbleButton(
                    buy, Modifier.fillMaxWidth().padding(top = 10.dp), enabled = canBuy && !busy,
                ) {
                    Text(stringResource(R.string.remove_ads), textAlign = TextAlign.Center)
                }
                if (checkStatus != null) {
                    TextButton(
                        checkStatus, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.action),
                    ) {
                        Text(stringResource(R.string.remove_ads_check), textAlign = TextAlign.Center)
                    }
                }
                TextButton(
                    restore, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = canBuy && !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.action),
                ) {
                    Text(stringResource(R.string.remove_ads_restore), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

private val PaywallMotionEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

private fun paywallShimmer(startOffsetMillis: Int = 0) = infiniteRepeatable(
    animation = tween<Float>(2900, easing = PaywallMotionEasing),
    repeatMode = RepeatMode.Reverse,
    initialStartOffset = StartOffset(startOffsetMillis, StartOffsetType.FastForward),
)

@Composable
private fun PaywallIllustration() {
    val colors = bubbleColors()
    val motion = rememberInfiniteTransition(label = "Paywall illustration")
    val screenOffset by motion.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = PaywallMotionEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Card sway",
    )
    val firstStar by motion.animateFloat(0f, 1f, paywallShimmer(), label = "First star shimmer")
    val secondStar by motion.animateFloat(0f, 1f, paywallShimmer(1400), label = "Second star shimmer")
    val dotShimmer by motion.animateFloat(0f, 1f, paywallShimmer(2100), label = "Dot shimmer")

    Canvas(
        Modifier.fillMaxSize()
            .drawWithCache {
                val artScale = size.paywallArtScale
                val largeStar = bubbleSparkPath(12f * artScale)
                val smallStar = bubbleSparkPath(8f * artScale)
                val glow = Brush.radialGradient(
                    listOf(colors.heroBorder, colors.hero),
                    radius = minOf(size.width * .65f, size.height / 2f).coerceAtLeast(1f),
                )
                val orbits = listOf(.70f, .91f, 1.12f).map { fraction ->
                    Size(size.width * fraction, size.height * fraction * .83f)
                }
                val orbitColor = colors.heroMuted.copy(alpha = .24f)
                val orbitStroke = Stroke(1.dp.toPx())
                onDrawWithContent {
                    drawRect(glow)
                    rotate(-27f) {
                        for (orbit in orbits) {
                            drawOval(
                                orbitColor,
                                topLeft = center - Offset(orbit.width / 2, orbit.height / 2),
                                size = orbit,
                                style = orbitStroke,
                            )
                        }
                    }
                    drawContent()
                    drawPaywallStar(largeStar, center + Offset(86f, -59f) * artScale, firstStar)
                    drawPaywallStar(smallStar, center + Offset(-102f, 53f) * artScale, secondStar)
                    val dot = dotShimmer
                    drawCircle(
                        color = BubbleSparkColor.copy(alpha = lerp(.45f, 1f, dot)),
                        radius = artScale * lerp(1.5f, 1.8f, dot),
                        center = Offset(size.width * .81f, size.height * .78f),
                    )
                }
            },
    ) {
        val artScale = size.paywallArtScale
        scale(artScale, pivot = center) {
            translate(center.x, center.y) {
                val offset = screenOffset
                withTransform({
                    translate(left = offset)
                    rotate(-12f, pivot = Offset.Zero)
                }) {
                    val phone = Size(105f, 142f)
                    drawRoundRect(colors.ink.copy(alpha = .5f), Offset(-52f, -61f), phone, CornerRadius(20f))
                    drawRoundRect(colors.selectedTab, Offset(-58f, -71f), phone, CornerRadius(20f))
                    drawRoundRect(colors.onHero, Offset(-55f, -68f), Size(99f, 136f), CornerRadius(18f))
                    drawRoundRect(colors.heroMuted, Offset(-20f, -59f), Size(29f, 4f), CornerRadius(3f))
                    drawRoundRect(colors.hero, Offset(-45f, -45f), Size(79f, 43f), CornerRadius(9f))
                    drawLine(colors.heroMuted, Offset(-34f, -34f), Offset(-10f, -34f), 3f, StrokeCap.Round)
                    drawLine(colors.onHero, Offset(-34f, -21f), Offset(5f, -21f), 5f, StrokeCap.Round)
                    for (y in listOf(5f, 32f)) {
                        drawRoundRect(colors.heroMuted.copy(alpha = .32f), Offset(-45f, y), Size(79f, 21f), CornerRadius(7f))
                        drawCircle(colors.heroMuted, 5f, Offset(-34f, y + 10f))
                        drawLine(colors.heroBorder, Offset(-23f, y + 10f), Offset(10f, y + 10f), 3f, StrokeCap.Round)
                    }
                }
                withTransform({
                    translate(left = -offset)
                    rotate(11f, pivot = Offset(53f, 23f))
                }) {
                    val badge = Size(65f, 65f)
                    drawRoundRect(colors.heroBorder, Offset(20f, -4f), badge, CornerRadius(20f))
                    drawRoundRect(colors.selectedTab, Offset(20f, -10f), badge, CornerRadius(20f))
                    drawLine(colors.hero, Offset(37f, 20f), Offset(49f, 32f), 3f, StrokeCap.Round)
                    drawLine(colors.hero, Offset(49f, 32f), Offset(69f, 12f), 3f, StrokeCap.Round)
                }
            }
        }
    }
}

private val Size.paywallArtScale get() = minOf(width / 255f, height / 218f)

private fun DrawScope.drawPaywallStar(path: Path, center: Offset, shimmer: Float) {
    val tint = BubbleSparkColor.copy(alpha = lerp(.45f, 1f, shimmer))
    val starScale = lerp(.90f, 1.07f, shimmer)
    withTransform({
        translate(center.x, center.y)
        rotate(lerp(-12f, 12f, shimmer), pivot = Offset.Zero)
        scale(starScale, starScale, pivot = Offset.Zero)
    }) {
        drawPath(path, tint)
    }
}

@Composable
internal fun AdRemovalBanner(onClick: () -> Unit) {
    val colors = bubbleColors()
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            .semantics { role = Role.Button },
        shape = RoundedCornerShape(16.dp),
        color = colors.mint,
        contentColor = colors.onMint,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val showMark = maxWidth >= 326.dp && LocalDensity.current.fontScale <= 1.3f
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showMark) {
                    Box(
                        Modifier.size(33.dp).clip(RoundedCornerShape(11.dp)).background(colors.action),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = colors.onAction)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.remove_ads_promo_title, " "),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.remove_ads_promo_banner_price,
                            formattedOfferPrice(DEFAULT_REMOVE_ADS_PRICE_KOPECKS)),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.remove_ads_promo_details),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun formattedOfferPrice(priceKopecks: Int): String = stringResource(
    R.string.remove_ads_promo_price,
    NumberFormat.getNumberInstance().format(priceKopecks / 100.0),
)

@Preview
@Composable
private fun AdRemovalPaywallPreview() {
    DebtBookTheme {
        AdRemovalPaywallContent(DEFAULT_REMOVE_ADS_PRICE_KOPECKS, false, null, true, {}, {}, {})
    }
}
