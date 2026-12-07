package com.breckneck.debtbook.core.navigation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.breckneck.debtbook.core.onboarding.FirstRunMotionEasing
import com.breckneck.debtbook.core.onboarding.FirstRunSheetRadius

internal class FirstRunNavigationMotion {
    private val sheetTop = mutableFloatStateOf(0f)
    private var choiceLayer: GraphicsLayer? = null
    var choicePosition = Offset.Zero

    fun recordChoice(layer: GraphicsLayer) {
        choiceLayer = layer
    }

    fun forgetChoice(layer: GraphicsLayer) {
        if (choiceLayer === layer) choiceLayer = null
    }

    fun updateSheetTop(top: Float) {
        sheetTop.floatValue = top
    }

    fun Modifier.revealForm(progress: State<Float>): Modifier {
        val path = Path()
        return drawWithContent {
            val fraction = FirstRunMotionEasing.transform(progress.value)
            val top = (sheetTop.floatValue * (1f - fraction)).coerceIn(0f, size.height)
            val radius = CornerRadius(FirstRunSheetRadius.toPx() * (1f - fraction))
            path.rewind()
            path.addRoundRect(RoundRect(
                rect = Rect(0f, top, size.width, size.height),
                topLeft = radius,
                topRight = radius,
            ))
            clipPath(path) {
                this@drawWithContent.drawContent()
                // The new paper covers the old screen. Draw the departing rows above it.
                val layer = choiceLayer
                if (layer != null && progress.value < .33f) {
                    layer.alpha = 1f - progress.value / .33f
                    translate(choicePosition.x, choicePosition.y) { drawLayer(layer) }
                }
            }
        }
    }
}

internal val LocalFirstRunFormReveal = staticCompositionLocalOf<State<Float>?> { null }

internal fun NavDestination.isFirstEntryForm() =
    hasRoute<FinanceForm>() || hasRoute<DebtForm>() || hasRoute<GoalForm>()

internal fun Modifier.blockDuringFirstRunReveal() = focusProperties { canFocus = false }
    .semantics { hideFromAccessibility() }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }

private val RevealEasing = CubicBezierEasing(0f, 0f, .58f, 1f)

internal fun firstRunFormAlpha(progress: Float, header: Boolean): Float {
    val start = if (header) .49f else .33f
    val end = if (header) .76f else .67f
    return RevealEasing.transform(((progress - start) / (end - start)).coerceIn(0f, 1f))
}
