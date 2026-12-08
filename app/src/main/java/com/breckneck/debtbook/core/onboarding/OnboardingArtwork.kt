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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleSparkColor
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun OnboardingArtwork(
    modifier: Modifier,
    topInset: Dp,
    arrival: WelcomeArrival,
    panelHeight: () -> Int,
    compact: () -> Float,
    shimmer: Boolean,
) {
    val colors = bubbleColors()
    val largeShimmer = starShimmer(shimmer, 4800, 0)
    val smallShimmer = starShimmer(shimmer, 6200, 2200)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxArt = minOf(maxWidth, maxHeight, 360.dp)
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val statusPx = with(density) { topInset.toPx() }
        val maxWelcomeWidth = with(density) { 340.dp.toPx() }
        val maxCompactWidth = with(density) { 300.dp.toPx() }
        // The artwork follows the space the panel covers on this frame.
        fun artworkAreaHeight() =
            (heightPx - (statusPx + panelHeight()) * arrival.panel).coerceAtLeast(1f)

        fun artworkCenterY() = statusPx * arrival.panel + artworkAreaHeight() / 2f
        fun artworkWidth(): Float = minOf(
            lerp(widthPx * .88f, widthPx * .76f, compact()),
            lerp(maxWelcomeWidth, maxCompactWidth, compact()),
            artworkAreaHeight() * .98f,
        )
        fun artworkLayer() = Modifier.size(maxArt).graphicsLayer {
            translationY = artworkCenterY() - heightPx / 2f
        }
        Canvas(artworkLayer()) {
            val step = compact()
            val artwork = artworkWidth()
            val drop = artworkCenterY() + artwork * .75f
            val stroke = Stroke(1.dp.toPx())
            fun orbit(width: Float, height: Float, angle: Float, opacity: Float, phase: Float, side: Float) {
                val scale = artwork * lerp(1.45f, 1f, phase)
                val oval = Size(scale * width, scale * height)
                val pivot = center + Offset(side * artwork * (1f - phase), -drop * (1f - phase))
                rotate(angle + 18f * (1f - phase), pivot) {
                    drawOval(
                        colors.heroMuted.copy(alpha = opacity * phase.coerceAtMost(.55f) / .55f),
                        topLeft = pivot - Offset(oval.width, oval.height) / 2f,
                        size = oval,
                        style = stroke,
                    )
                }
            }
            orbit(lerp(.94f, 1.10f, step), lerp(.57f, .365f, step), lerp(-26f, -7f, step),
                .34f, arrival.innerOrbit, -.16f)
            orbit(lerp(1.11f, 1.24f, step), lerp(.69f, .45f, step), lerp(-26f, 5f, step),
                .22f, arrival.outerOrbit, .19f)
            val dot = arrival.smallStar
            drawCircle(
                BubbleSparkColor.copy(alpha = .64f * dot),
                radius = artwork * .008f,
                center = center + Offset(
                    lerp(-.412f, -.431f, step) * artwork,
                    lerp(-.132f, -.082f, step) * artwork - drop * (1f - dot),
                ),
            )
        }
        Image(
            painter = painterResource(R.drawable.aftersum_launcher_mark),
            contentDescription = null,
            modifier = artworkLayer().graphicsLayer {
                val progress = arrival.mark
                translationY = heightPx * .22f * (1f - progress)
                alpha = (progress / .55f).coerceAtMost(1f)
                val scale = artworkWidth() * 1.16f * lerp(.57f, 1f, progress) / size.width.coerceAtLeast(1f)
                scaleX = scale
                scaleY = scale
            }.clipWelcomeMark(),
        )
        Canvas(artworkLayer()) {
            val step = compact()
            val artwork = artworkWidth()
            val drop = artworkCenterY() + artwork * .25f
            fun star(position: Offset, radius: Float, angle: Float, glow: Float, phase: Float, side: Float) {
                val arc = sin(PI * phase).toFloat() * side * artwork
                val offset = center + position * artwork + Offset(arc, -drop * (1f - phase))
                val starScale = artwork * radius * lerp(.65f, 1f, phase) * lerp(.91f, 1.07f, glow)
                withTransform({
                    translate(offset.x, offset.y)
                    rotate(angle + lerp(-12f, 12f, glow) + 24f * side * (1f - phase), pivot = Offset.Zero)
                }) {
                    drawPath(
                        bubbleSparkPath(starScale),
                        BubbleSparkColor.copy(alpha = phase.coerceAtMost(.55f) / .55f * lerp(.55f, 1f, glow)),
                    )
                }
            }
            star(Offset(lerp(.355f, .58f, step), lerp(-.275f, -.036f, step)),
                .045f, 8f, largeShimmer.value, arrival.largeStar, .23f)
            star(Offset(lerp(-.37f, -.505f, step), lerp(.29f, .056f, step)),
                .030f, -13f, smallShimmer.value, arrival.smallStar, -.26f)
        }
    }
}

// Trace the letter, ribbon, and banknotes in the launcher's 432 px artwork.
// The two openings and the tinted border are part of the launcher bitmap.
private fun Modifier.clipWelcomeMark() = drawWithCache {
    val outline = PathParser().parsePathString(
        "M 214,122 C 198,122 193,125 187,138 L 125,290 " +
            "Q 122,297 130,297 L 157,297 Q 165,297 167,287 L 168,282 " +
            "L 176.5,285.5 V 253.5 H 253 L 269,292 Q 271,297 277,297 " +
            "H 302 Q 309,297 307,291 L 242,138 C 237,124 229,122 214,122 Z " +
            "M 214.8,156.5 L 201.5,191 L 219.8,186.3 L 222,194.8 L 230.5,194 Z",
    ).toPath().apply {
        fillType = PathFillType.EvenOdd
        transform(Matrix().apply { scale(size.width / 432f, size.height / 432f) })
    }
    onDrawWithContent {
        clipPath(outline) { this@onDrawWithContent.drawContent() }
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
