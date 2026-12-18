package com.breckneck.debtbook.settings.plus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.illustrationMint

/** A tap lands just before the next frame. The result remains marked while the user reads it. */
internal class StoryClock(val progress: State<Float>, val hasMiddle: Boolean) {
    val firstChange = if (hasMiddle) .18f else .265f
    val result = if (hasMiddle) .39f else firstChange
    val step: StoryStep get() = when {
        progress.value >= result -> StoryStep.Result
        progress.value >= firstChange -> StoryStep.Middle
        else -> StoryStep.Start
    }
}

internal val LocalStoryClock = staticCompositionLocalOf<StoryClock> { error("Missing Plus example") }

@Composable
internal fun Modifier.storyTap(x: Float = .5f, y: Float = .5f, middle: Boolean = false): Modifier {
    val clock = LocalStoryClock.current
    val end = if (middle) clock.result else clock.firstChange
    return drawWithContent {
        drawContent()
        val t = 1f - (end - clock.progress.value) / .1f
        if (t !in 0f..1f) return@drawWithContent
        val spot = Offset(size.width * x, size.height * y)
        val radius = (8f + 23f * t).dp.toPx()
        val ink = Color(0xFF16885B)
        drawCircle(ink.copy(.23f * (1 - t)), radius, spot)
        drawCircle(ink.copy(.95f * (1 - t)), radius, spot, style = Stroke(2.dp.toPx()))
        drawCircle(ink, 9.dp.toPx(), spot)
        drawCircle(Color.White, 8.dp.toPx(), spot, style = Stroke(2.dp.toPx()))
    }
}

/** Bounds are fractions of the actual row or card, independent of stage size and safe insets. */
@Composable
internal fun Modifier.storyHighlight(
    x: Float, y: Float, width: Float, height: Float, onHero: Boolean = false,
): Modifier {
    val clock = LocalStoryClock.current
    val color = if (onHero) illustrationMint else bubbleColors().action
    return drawWithContent {
        drawContent()
        val t = ((clock.progress.value - clock.result - .05f) / .07f).coerceIn(0f, 1f)
        if (t <= 0f) return@drawWithContent
        val origin = Offset(x * size.width, y * size.height)
        val bounds = Size(width * size.width, height * size.height)
        val corner = CornerRadius(9.dp.toPx())
        drawRoundRect(color.copy(.10f * t), origin, bounds, corner)
        drawRoundRect(color.copy(.90f * t), origin, bounds, corner, style = Stroke(2.dp.toPx()))
    }
}
