package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The diagonal crease is centred on the value, like the ribbon on the app icon. */
@Composable
internal fun RibbonProgress(
    progress: State<Float>,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier.fillMaxWidth().height(8.dp)
            .progressSemantics(progress.value)
            .ribbon(color, trackColor, progress),
    )
}

internal fun Modifier.ribbon(
    start: Color,
    track: Color,
    progress: State<Float>,
    end: Color = track,
    endProgress: State<Float>? = null,
): Modifier =
    clip(RoundedCornerShape(3.dp)).drawWithCache {
        val face = Path()
        val fold = Path()
        val shade = lerp(start, Color.Black, .28f)
        val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        onDrawBehind {
            val x = size.width * progress.value
            val h = size.height
            val crease = minOf(h * .48f, x / 3, size.width - x)
            scale(direction, 1f) {
                drawRect(track)
                if (endProgress != null) {
                    val width = size.width * endProgress.value + crease
                    drawRect(end, Offset(size.width - width, 0f), Size(width, h))
                }
                face.rewind()
                face.moveTo(0f, 0f)
                face.lineTo(x + crease, 0f)
                face.lineTo(x - crease, h)
                face.lineTo(0f, h)
                face.close()
                drawPath(face, start)
                fold.rewind()
                fold.moveTo(x - 3 * crease, 0f)
                fold.lineTo(x + crease, 0f)
                fold.lineTo(x - crease, h)
                fold.close()
                drawPath(fold, shade)
            }
        }
    }
