package com.breckneck.debtbook.settings.plus

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.planning.PlusPlace
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.theme.illustrationMint
import com.breckneck.debtbook.core.ui.components.bubbleSparkPath
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading

/** A compact ledger with an illustration for the action that led here. */
@Composable
internal fun PlusIllustration(place: PlusPlace, modifier: Modifier) {
    val c = bubbleColors()
    val move = LocalRouteActive.current && LocalContext.current.screenAnimationsEnabled()
    val drift = if (move) rememberInfiniteTransition(label = "Plus").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(2650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floating card",
    ) else remember { mutableFloatStateOf(0f) }
    val star = remember { bubbleSparkPath(10f) }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val s = minOf(size.width / 300f, size.height / 178f)
            if (s <= 0f) return@Canvas
            drawRect(Brush.radialGradient(listOf(c.heroBorder, c.hero), radius = size.width * .58f))
            translate(center.x, center.y - 7f * s) {
                scale(s, pivot = Offset.Zero) {
                    rotate(-14f, Offset.Zero) {
                        for (i in 0..2) {
                            val x = 119f + 36 * i
                            val y = 52f + 15 * i
                            drawOval(c.heroMuted.copy(alpha = .24f), Offset(-x, -y), Size(x * 2, y * 2), style = Stroke(.85f))
                        }
                    }
                    val t = drift.value
                    for ((x, y, scale) in listOf(Triple(-106f, -23f, .8f), Triple(93f, -39f, 1.08f),
                        Triple(-94f, 48f, .55f), Triple(108f, 33f, .44f))) {
                        translate(x, y) {
                            scale(scale * (1f + .15f * t), pivot = Offset.Zero) { drawPath(star, illustrationMint) }
                        }
                    }
                    translate(-9f, -2f + 3f * t) {
                        rotate(-10f + t, Offset.Zero) {
                            drawRoundRect(c.hero.copy(alpha = .55f), Offset(-68f, -38f), Size(136f, 99f), CornerRadius(17f))
                            drawRoundRect(c.selectedTab, Offset(-70f, -50f), Size(140f, 103f), CornerRadius(17f))
                            drawRoundRect(c.onHero, Offset(-67f, -48f), Size(134f, 98f), CornerRadius(15f))
                            drawCircle(c.hero, 5f, Offset(-51f, -32f))
                            stripe(c.heroBorder, -39f, -32f, 28f, 5f)
                            stripe(c.heroMuted, 21f, -32f, 27f, 4f)
                            when (place) {
                                PlusPlace.CHECKS, PlusPlace.ORDERS, PlusPlace.OVERVIEW -> {
                                    for (i in 0..2) {
                                        val y = -10f + i * 19f
                                        drawCircle(if (i == 0) c.heroBorder else c.selectedTab, 6f, Offset(-50f, y))
                                        stripe(c.hero, -36f, y, if (i == 1) 39f else 24f, 5f)
                                        stripe(c.heroMuted, 17f, y, 24f, 4f)
                                    }
                                }
                                PlusPlace.LIMITS, PlusPlace.PURCHASE -> {
                                    drawArc(c.heroMuted.copy(alpha = .35f), 154f, 232f, false,
                                        Offset(-49f, -12f), Size(78f, 78f), style = Stroke(11f, cap = StrokeCap.Round))
                                    drawArc(c.hero, 154f, 162f, false, Offset(-49f, -12f), Size(78f, 78f),
                                        style = Stroke(11f, cap = StrokeCap.Round))
                                    stripe(c.hero, -23f, 26f, 24f, 6f)
                                }
                                PlusPlace.SPLIT -> {
                                    for (i in 0..1) {
                                        val x = -51f + i * 18f
                                        val w = 67f - i * 21f
                                        stripe(c.heroMuted.copy(alpha = .35f), x, -6f + i * 25, w, 14f)
                                        stripe(c.hero, x, -6f + i * 25, w * (if (i == 0) .72f else .38f), 14f)
                                    }
                                }
                                else -> listOf(16f, 31f, 24f, 43f, 51f).forEachIndexed { index, h ->
                                    drawRoundRect(if (index % 2 == 0) c.hero else c.heroBorder,
                                        Offset(-53f + 19f * index, 34f - h), Size(13f, h), CornerRadius(5f))
                                }
                            }
                        }
                    }
                    translate(53f, 26f - 3f * t) {
                        rotate(10f - 2f * t, Offset.Zero) {
                            drawRoundRect(c.heroBorder, Offset(-28f, -24f), Size(56f, 56f), CornerRadius(17f))
                            drawRoundRect(illustrationMint, Offset(-28f, -29f), Size(56f, 56f), CornerRadius(17f))
                            if (place == PlusPlace.CHECKS || place == PlusPlace.ORDERS || place == PlusPlace.OVERVIEW) {
                                drawLine(c.hero, Offset(-12f, -1f), Offset(-3f, 8f), 5f, StrokeCap.Round)
                                drawLine(c.hero, Offset(-3f, 8f), Offset(13f, -10f), 5f, StrokeCap.Round)
                            } else {
                                stripe(c.hero, -12f, -1f, 24f, 6f)
                                drawLine(c.hero, Offset(0f, -13f), Offset(0f, 11f), 6f, StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
        Text("Aftersum Plus", Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 14.dp),
            color = c.onHero, style = MaterialTheme.typography.titleMedium.bubbleHeading(), fontSize = 15.sp)
    }
}

private fun DrawScope.stripe(color: Color, x: Float, y: Float, width: Float, thickness: Float) =
    drawLine(color, Offset(x, y), Offset(x + width, y), thickness, StrokeCap.Round)
