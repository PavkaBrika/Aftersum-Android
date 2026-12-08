package com.breckneck.debtbook.core.navigation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.breckneck.debtbook.core.onboarding.FirstRunMotionEasing
import com.breckneck.debtbook.core.onboarding.FirstRunSheetRadius

internal class FirstRunNavigationMotion {
    private val choiceTop = mutableFloatStateOf(0f)
    private var skipEntryId by mutableStateOf<String?>(null)
    val isFinishingSkip: Boolean get() = skipEntryId != null

    fun skipFrom(entryId: String) {
        skipEntryId = entryId
    }

    fun onScreenSettled(entry: NavBackStackEntry) {
        if (entry.id != skipEntryId) skipEntryId = null
    }

    fun usesPanel(from: NavBackStackEntry, to: NavBackStackEntry): Boolean = when {
        from.destination.isOnboardingRoot() -> to.destination.isFirstEntryForm() ||
            (from.id == skipEntryId && to.destination.hasRoute<Finances>())
        to.destination.isOnboardingRoot() -> from.destination.isFirstEntryForm()
        else -> false
    }

    fun updateChoiceTop(top: Float) {
        choiceTop.floatValue = top
    }

    fun sheetTop(progress: Float): Float = expandedTop(FirstRunMotionEasing.transform(progress))

    fun Modifier.moveChoice(progress: State<Float>) = graphicsLayer {
        translationY = sheetTop(progress.value) - choiceTop.floatValue
        alpha = 1f - contentAlpha(progress.value, .04f, .28f)
    }

    fun Modifier.drawPaper(progress: State<Float>, color: Color): Modifier {
        val path = Path()
        return drawBehind {
            drawPath(paperPath(path, progress.value), color)
        }
    }

    fun Modifier.moveScreen(progress: State<Float>): Modifier {
        val path = Path()
        return drawWithContent {
            clipPath(paperPath(path, progress.value)) { this@drawWithContent.drawContent() }
        }.graphicsLayer {
            translationY = sheetTop(progress.value)
            alpha = contentAlpha(progress.value, .27f, .62f)
        }
    }

    private fun expandedTop(fraction: Float) = choiceTop.floatValue * (1f - fraction)

    private fun DrawScope.paperPath(path: Path, progress: Float): Path {
        val fraction = FirstRunMotionEasing.transform(progress)
        val top = expandedTop(fraction).coerceIn(0f, size.height)
        val radius = CornerRadius(FirstRunSheetRadius.toPx() * (1f - fraction))
        path.rewind()
        path.addRoundRect(RoundRect(
            rect = Rect(0f, top, size.width, size.height),
            topLeft = radius,
            topRight = radius,
        ))
        return path
    }
}

internal val LocalFirstRunPanelProgress = staticCompositionLocalOf<State<Float>?> { null }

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

private fun contentAlpha(progress: Float, start: Float, end: Float): Float =
    RevealEasing.transform(((progress - start) / (end - start)).coerceIn(0f, 1f))
