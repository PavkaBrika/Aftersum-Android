package com.breckneck.debtbook.core.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

internal val BubbleSparkColor = Color(0xFFD9F3AD)

internal fun bubbleSparkPath(radius: Float): Path {
    val inner = radius * .13f
    val outer = radius * .34f
    return Path().apply {
        moveTo(0f, -radius)
        cubicTo(inner, -outer, outer, -inner, radius, 0f)
        cubicTo(outer, inner, inner, outer, 0f, radius)
        cubicTo(-inner, outer, -outer, inner, -radius, 0f)
        cubicTo(-outer, -inner, -inner, -outer, 0f, -radius)
        close()
    }
}
