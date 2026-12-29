package com.breckneck.debtbook.core.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.breckneck.debtbook.core.ui.theme.BubbleContainer
import com.breckneck.debtbook.core.ui.theme.LocalBubbleContainer

internal val LocalFullHeightSheet = compositionLocalOf { false }
internal data class SheetViewport(val heightPx: Int, val topInset: Dp)
internal val LocalSheetViewport = compositionLocalOf<SheetViewport?> { null }

// Restore the same viewport before measuring a saved scroll position. A shorter first
// measurement would clamp the list scroll range by the height of the status bar.
private val viewportSaver = Saver<Constraints?, IntArray>(
    save = { it?.let { c -> intArrayOf(c.minWidth, c.maxWidth, c.minHeight, c.maxHeight) } },
    restore = { Constraints(it[0], it[1], it[2], it[3]) },
)

// Compare against the dialog viewport, not the screen or the animated sheet offset.
// The viewport already excludes the IME and respects split-screen constraints.
internal fun Modifier.reportSheetHeight(
    fullViewport: Constraints? = null,
    statusBarHeight: Int = 0,
    onFullHeight: (Constraints?) -> Unit,
) = layout { measurable, constraints ->
    // Replacing the cancel row with a close icon can shorten the content. Keep the
    // full screen stable until the viewport changes or the sheet closes.
    val bounds = if (constraints == fullViewport) constraints.copy(minHeight = constraints.maxHeight) else constraints
    val sheet = measurable.measure(bounds)
    onFullHeight(constraints.takeIf { it.hasBoundedHeight && sheet.height >= it.maxHeight - statusBarHeight })
    layout(sheet.width, sheet.height) { sheet.placeRelative(0, 0) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtBookBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    hideRequested: Boolean = false,
    gesturesEnabled: Boolean = true,
    contentHandlesVerticalInsets: Boolean = false,
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    var fullViewport by rememberSaveable(stateSaver = viewportSaver) { mutableStateOf<Constraints?>(null) }
    val fullHeight = fullViewport != null
    val density = LocalDensity.current
    val statusBarHeight = WindowInsets.safeDrawing.getTop(density)
    val topInset = with(density) { statusBarHeight.toDp() }
    val hostView = LocalView.current
    val hostWindow = (hostView.parent as? DialogWindowProvider)?.window ?: LocalActivity.current?.window
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = gesturesEnabled && !hideRequested && !fullHeight,
        modifier = modifier.protectLegacyNavigationButtons(containerColor).reportSheetHeight(fullViewport, statusBarHeight) { fullViewport = it },
        shape = if (fullHeight) RectangleShape else shape,
        // Material consumes the moving sheet offset from the top inset. Never feed that
        // changing value back into the height of a draggable sheet.
        contentWindowInsets = {
            val sides = when {
                contentHandlesVerticalInsets -> WindowInsetsSides.Horizontal
                fullHeight -> WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical
                else -> WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            }
            WindowInsets.safeDrawing.only(sides)
        },
        containerColor = containerColor,
        contentColor = contentColor,
        dragHandle = null,
        properties = if (fullHeight) ModalBottomSheetProperties(
            securePolicy = properties.securePolicy,
            shouldDismissOnBackPress = properties.shouldDismissOnBackPress,
            shouldDismissOnClickOutside = false,
        ) else properties,
    ) {
        val dialogView = LocalView.current
        val window = (dialogView.parent as? DialogWindowProvider)?.window
        val lightSheet = containerColor.luminance() > .5f
        SideEffect {
            if (window != null) {
                // The modal owns a separate window. Its sheet surface already draws under the bar.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
                WindowCompat.getInsetsController(window, dialogView).apply {
                    isAppearanceLightNavigationBars = lightSheet
                    // A compact sheet leaves the host (including dark promo artwork) behind the status bar.
                    isAppearanceLightStatusBars = if (fullHeight || hostWindow == null) lightSheet
                    else WindowCompat.getInsetsController(hostWindow, hostView).isAppearanceLightStatusBars
                }
            }
        }
        // A busy form can temporarily block Back after Material registered its callback.
        BackHandler(enabled = !properties.shouldDismissOnBackPress || hideRequested) {}
        CompositionLocalProvider(
            LocalBubbleContainer provides BubbleContainer.BottomSheet,
            LocalFullHeightSheet provides fullHeight,
            LocalSheetViewport provides fullViewport?.let { SheetViewport(it.maxHeight, topInset) },
        ) {
            content()
        }
    }
    if (hideRequested) {
        val onHidden by rememberUpdatedState(onDismiss)
        LaunchedEffect(sheetState) {
            sheetState.hide()
            if (!sheetState.isVisible) onHidden()
        }
    }
}

// Material sheets have a transparent navigation bar even when the activity theme has a scrim.
// Before API 26 the system cannot switch to dark buttons on a light sheet.
@Composable
private fun Modifier.protectLegacyNavigationButtons(background: Color): Modifier {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || background.luminance() <= .5f) return this
    val bars = WindowInsets.navigationBars
    val window = LocalWindowInfo.current
    return drawWithContent {
        drawContent()
        // Material offsets the surface inside this modifier. Its local height ends
        // in the middle of a compact sheet, while the system buttons stay at the window edge.
        val viewport = window.containerSize
        val height = viewport.height.toFloat()
        val sideMargin = (viewport.width - size.width) / 2f
        val scrim = Color(0x99000000)
        val bottom = bars.getBottom(this).toFloat()
        val left = bars.getLeft(this, layoutDirection) - sideMargin
        val right = bars.getRight(this, layoutDirection) - sideMargin
        if (bottom > 0) drawRect(scrim, Offset(0f, height - bottom), Size(size.width, bottom))
        if (left > 0) drawRect(scrim, size = Size(left, height))
        if (right > 0) drawRect(scrim, Offset(size.width - right, 0f), Size(right, height))
    }
}
