package com.breckneck.debtbook.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// M3 shape spec: extraSmall 4dp, small 8dp, medium 12dp, large 16dp, extraLarge 28dp
val Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// Keep the 12 dp corners of a 38 dp badge proportional in headers and photo previews.
internal val bubbleBadgeShape = RoundedCornerShape(percent = 32)
