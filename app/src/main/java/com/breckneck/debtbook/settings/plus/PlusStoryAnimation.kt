package com.breckneck.debtbook.settings.plus

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.breckneck.debtbook.core.planning.LocalPlanEvents
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.core.ui.theme.*

/** The ring and the scene share one clock. Only drawing and layer placement read it on every frame. */
@Composable
internal fun rememberStoryProgress(threeSteps: Boolean, moving: Boolean): State<Float> {
    if (!moving) return remember { mutableFloatStateOf(.85f) }
    val duration = if (threeSteps) 9800 else 8300
    return rememberInfiniteTransition(label = "Plus example").animateFloat(
        0f, 1f, infiniteRepeatable(tween(duration, easing = LinearEasing)), label = "Example progress",
    )
}

@Composable
internal fun StoryRing(progress: State<Float>) {
    Canvas(Modifier.size(25.dp)) {
        val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(Color.White.copy(.26f), size.width * .45f, style = stroke)
        drawArc(illustrationMint, -90f, 360f * progress.value, false, style = stroke,
            topLeft = Offset(size.width * .05f, size.height * .05f), size = size * .9f)
    }
}

@Composable
internal fun StoryAnimation(
    item: PlusBenefit,
    data: PlusStoryData,
    copy: StoryCopy,
    progress: State<Float>,
    maxWidth: Dp,
) {
    val colors = bubbleColors()
    val clock = remember(progress, copy.middle) { StoryClock(progress, copy.middle != null) }
    val step by remember(clock) { derivedStateOf { clock.step } }
    Box(
        Modifier.fillMaxWidth().background(colors.hero)
            .drawWithCache {
                val orbit = colors.onHero.copy(alpha = .15f)
                val glow = Brush.radialGradient(listOf(colors.heroBorder, colors.hero), radius = size.width * .54f)
                val spark = bubbleSparkPath(9.dp.toPx())
                onDrawBehind {
                    drawRect(glow)
                    rotate(-14f) {
                        for (scale in listOf(.99f, .81f, .63f)) {
                            val ellipse = Size(size.width * scale, size.height * scale * .79f)
                            drawOval(orbit, center - ellipse.center, ellipse, style = Stroke(1.dp.toPx()))
                        }
                    }
                    translate(size.width * .035f, size.height * .29f) { drawPath(spark, illustrationMint) }
                    translate(size.width * .965f, size.height * .67f) { drawPath(spark, illustrationMint) }
                }
            }.padding(top = 5.dp, bottom = 15.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.widthIn(max = maxWidth / .875f).fillMaxWidth(.875f).aspectRatio(1.25f)
                    .clip(RoundedCornerShape(21.dp)).background(colors.background)
                    .focusProperties { canFocus = false },
            ) {
                // Use the app's real components with no actions, live records, or nested impressions.
                CompositionLocalProvider(
                    LocalPlanEvents provides null,
                    LocalStoryClock provides clock,
                    LocalBubbleContainer provides BubbleContainer.Screen,
                    LocalDensity provides Density(LocalDensity.current.density, 1f),
                    LocalContentColor provides colors.ink,
                ) {
                    AnimatedContent(
                        step, label = "Example screen",
                        transitionSpec = {
                            val enter = when {
                                targetState == StoryStep.Start -> fadeIn(tween(380))
                                item in listOf(PlusBenefit.LIMITS, PlusBenefit.ORDERS, PlusBenefit.OFFLINE) ->
                                    slideInHorizontally(tween(380)) { it } + fadeIn(tween(200))
                                item == PlusBenefit.ADS -> fadeIn(tween(330))
                                else -> slideInVertically(tween(420)) { it } + fadeIn(tween(200))
                            }
                            enter togetherWith fadeOut(tween(320))
                        },
                    ) { phase -> StoryFrame(item, phase, progress, data) }
                }
                // Hit-test the illustration as one surface. Swipes and taps bubble up to the pager.
                Spacer(Modifier.matchParentSize().pointerInput(Unit) { })
            }
            Box(Modifier.offset(y = (-7).dp).padding(horizontal = 12.dp)) {
                StoryCaption(when (step) {
                    StoryStep.Start -> copy.before
                    StoryStep.Middle -> copy.middle ?: copy.before
                    StoryStep.Result -> copy.result
                }, step == StoryStep.Result)
            }
        }
    }
}

@Composable
private fun StoryCaption(text: String, complete: Boolean) {
    val tint by animateColorAsState(if (complete) illustrationMint else Color(0xFFEDF6E8), label = "Outcome")
    Row(
        Modifier.background(tint, CircleShape).padding(vertical = 9.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val ink = Color(0xFF1A462F)
        if (complete) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = ink)
        else Box(Modifier.size(8.dp).background(Color(0xFF43855C), CircleShape))
        Text(text, color = ink, style = MaterialTheme.typography.labelLarge.bubbleHeading(),
            fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
    }
}

/** Render at the app's 400 dp reference width. Pan tall sheets to bring the second period into view. */
@Composable
private fun StoryFrame(item: PlusBenefit, step: StoryStep, progress: State<Float>, data: PlusStoryData) {
    Layout(
        content = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { with(data) { StoryCard(item, step) } }
        },
        modifier = Modifier.fillMaxSize().background(bubbleColors().background),
    ) { children, bounds ->
        val page = children.single().measure(Constraints.fixedWidth(400.dp.roundToPx()))
        val widthScale = bounds.maxWidth.toFloat() / page.width
        val scale = minOf(widthScale, (bounds.maxHeight.toFloat() / page.height).coerceAtLeast(widthScale * .95f))
        val spare = bounds.maxHeight - page.height * scale
        layout(bounds.maxWidth, bounds.maxHeight) {
            page.placeWithLayer(((bounds.maxWidth - page.width * scale) / 2f).toInt(), 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                translationY = if (spare >= 0) spare / 2f else {
                    val fraction = ((progress.value - .51f) / .15f).coerceIn(0f, 1f)
                    spare * FastOutSlowInEasing.transform(fraction)
                }
            }
        }
    }
}
