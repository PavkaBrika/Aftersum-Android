package com.breckneck.debtbook.core.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleSparkColor
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun OnboardingArtwork(
    modifier: Modifier,
    topInset: Dp,
    launchMarkSize: Dp,
    panelHeight: () -> Int,
    lift: () -> Float,
    mark: () -> Float,
    aura: () -> Float,
    compact: () -> Float,
    shimmer: Boolean,
) {
    val colors = bubbleColors()
    val largeShimmer = starShimmer(shimmer, 4800, 0)
    val smallShimmer = starShimmer(shimmer, 6200, 2200)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxArt = minOf(maxWidth, maxHeight, 360.dp)
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val statusPx = with(LocalDensity.current) { topInset.toPx() }
        val maxWelcomeWidth = with(LocalDensity.current) { 340.dp.toPx() }
        val maxCompactWidth = with(LocalDensity.current) { 300.dp.toPx() }
        fun freeHeight() = (heightPx - statusPx - panelHeight()).coerceAtLeast(1f)
        fun artworkWidth(): Float = minOf(
            lerp(widthPx * .88f, widthPx * .76f, compact()),
            lerp(maxWelcomeWidth, maxCompactWidth, compact()),
            freeHeight() * .98f,
        )
        fun verticalOffset() = (statusPx + freeHeight() / 2f - heightPx / 2f) * lift()
        Canvas(Modifier.size(maxArt).graphicsLayer { translationY = verticalOffset() }) {
            val step = compact()
            val artwork = artworkWidth() * lerp(.84f, 1f, aura())
            val stroke = Stroke(1.dp.toPx())
            fun orbit(width: Float, height: Float, angle: Float, opacity: Float) {
                val oval = Size(artwork * width, artwork * height)
                rotate(angle) {
                    drawOval(colors.heroMuted.copy(alpha = opacity * aura()),
                        topLeft = center - Offset(oval.width, oval.height) / 2f, size = oval, style = stroke)
                }
            }
            orbit(lerp(.94f, 1.10f, step), lerp(.57f, .365f, step), lerp(-26f, -7f, step), .34f)
            orbit(lerp(1.11f, 1.24f, step), lerp(.69f, .45f, step), lerp(-26f, 5f, step), .22f)
            drawCircle(
                BubbleSparkColor.copy(alpha = .64f * aura()),
                radius = artwork * .008f,
                center = center + Offset(lerp(-.412f, -.431f, step), lerp(-.132f, -.082f, step)) * artwork,
            )
        }
        Image(
            painter = painterResource(R.drawable.aftersum_launcher_mark),
            contentDescription = null,
            modifier = Modifier.size(maxArt).graphicsLayer {
                translationY = verticalOffset()
                val scale = lerp(launchMarkSize.toPx(), artworkWidth() * 1.16f, mark()) / size.width.coerceAtLeast(1f)
                scaleX = scale
                scaleY = scale
            },
        )
        Canvas(Modifier.size(maxArt).graphicsLayer { translationY = verticalOffset() }) {
            val step = compact()
            val artwork = artworkWidth() * lerp(.84f, 1f, aura())
            fun star(position: Offset, radius: Float, angle: Float, glow: Float) {
                val offset = center + position * artwork
                val starScale = artwork * radius * lerp(.91f, 1.07f, glow)
                withTransform({
                    translate(offset.x, offset.y)
                    rotate(angle + lerp(-12f, 12f, glow), pivot = Offset.Zero)
                }) {
                    drawPath(bubbleSparkPath(starScale), BubbleSparkColor.copy(alpha = aura() * lerp(.55f, 1f, glow)))
                }
            }
            star(Offset(lerp(.355f, .58f, step), lerp(-.275f, -.036f, step)), .045f, 8f, largeShimmer.value)
            star(Offset(lerp(-.37f, -.505f, step), lerp(.29f, .056f, step)), .030f, -13f, smallShimmer.value)
        }
    }
}

@Composable
private fun starShimmer(enabled: Boolean, duration: Int, offset: Int): State<Float> =
    if (enabled) {
        rememberInfiniteTransition(label = "Onboarding star").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(duration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
                initialStartOffset = StartOffset(offset, StartOffsetType.FastForward),
            ),
            label = "Star shimmer",
        )
    } else {
        rememberUpdatedState(1f)
    }
