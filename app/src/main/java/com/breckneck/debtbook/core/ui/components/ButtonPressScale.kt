package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale

@Composable
internal fun rememberButtonInteractions() = remember { MutableInteractionSource() }

@Composable
internal fun Modifier.buttonPressScale(interactions: InteractionSource): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) .94f else 1f,
        animationSpec = tween(if (pressed) 100 else 160),
        label = "Button press",
    )
    // Scale only the drawing so the original touch target stays active at the edges.
    return drawWithContent {
        scale(scale) { this@drawWithContent.drawContent() }
    }
}
