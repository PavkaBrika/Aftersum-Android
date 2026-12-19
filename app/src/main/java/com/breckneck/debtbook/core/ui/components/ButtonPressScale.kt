package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun rememberButtonInteractions() = remember { MutableInteractionSource() }

@Composable
internal fun Modifier.buttonPressScale(interactions: InteractionSource): Modifier {
    val scale = remember(interactions) { Animatable(1f) }
    LaunchedEffect(interactions) {
        var press: PressInteraction.Press? = null
        var shrink: Job? = null
        var restore: Job? = null
        interactions.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> {
                    press = event
                    restore?.cancel()
                    shrink = launch { scale.animateTo(.94f, tween(100)) }
                }
                is PressInteraction.Release -> if (event.press == press) {
                    // Press and release can arrive in the same frame, especially in scrollable lists.
                    restore = launch {
                        shrink?.join()
                        scale.animateTo(1f, tween(160))
                    }
                }
                is PressInteraction.Cancel -> if (event.press == press) {
                    shrink?.cancel()
                    restore = launch { scale.animateTo(1f, tween(160)) }
                }
            }
        }
    }
    // Scale only the drawing so the original touch target stays active at the edges.
    return drawWithContent {
        scale(scale.value) { this@drawWithContent.drawContent() }
    }
}
