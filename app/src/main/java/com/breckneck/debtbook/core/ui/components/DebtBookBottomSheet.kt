package com.breckneck.debtbook.core.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.breckneck.debtbook.core.ui.theme.BubbleContainer
import com.breckneck.debtbook.core.ui.theme.LocalBubbleContainer

internal val LocalFullHeightSheet = compositionLocalOf { false }

// Compare against the dialog viewport, not the screen or the animated sheet offset.
// The viewport already excludes the IME and respects split-screen constraints.
internal fun Modifier.reportSheetHeight(
    fullViewport: Constraints? = null,
    onFullHeight: (Constraints?) -> Unit,
) = layout { measurable, constraints ->
    // Replacing the cancel row with a close icon can shorten the content. Keep the
    // full screen stable until the viewport changes or the sheet closes.
    val bounds = if (constraints == fullViewport) constraints.copy(minHeight = constraints.maxHeight) else constraints
    val sheet = measurable.measure(bounds)
    onFullHeight(constraints.takeIf { it.hasBoundedHeight && sheet.height == it.maxHeight })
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
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    var fullViewport by remember { mutableStateOf<Constraints?>(null) }
    val fullHeight = fullViewport != null
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = gesturesEnabled && !hideRequested && !fullHeight,
        modifier = modifier.reportSheetHeight(fullViewport) { fullViewport = it },
        shape = if (fullHeight) RectangleShape else shape,
        contentWindowInsets = { WindowInsets.safeDrawing },
        containerColor = containerColor,
        contentColor = contentColor,
        dragHandle = null,
        properties = if (fullHeight) ModalBottomSheetProperties(
            securePolicy = properties.securePolicy,
            shouldDismissOnBackPress = false,
            shouldDismissOnClickOutside = false,
        ) else properties,
    ) {
        val dialogView = LocalView.current
        val window = (dialogView.parent as? DialogWindowProvider)?.window
        val lightSheet = containerColor.luminance() > .5f
        SideEffect {
            if (window != null) {
                // The modal owns a separate window. Its sheet surface already draws under the bar.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && lightSheet) {
                        0x99000000.toInt()
                    } else {
                        android.graphics.Color.TRANSPARENT
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
                WindowCompat.getInsetsController(window, dialogView)
                    .isAppearanceLightNavigationBars = lightSheet
            }
        }
        // Material registers its back callback before the first measurement.
        // Consume Back here too, including after a change of window size.
        BackHandler(enabled = fullHeight || !properties.shouldDismissOnBackPress) {}
        CompositionLocalProvider(
            LocalBubbleContainer provides BubbleContainer.BottomSheet,
            LocalFullHeightSheet provides fullHeight,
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
