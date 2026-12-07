package com.breckneck.debtbook.core.onboarding

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirstAddTip(
    claimTip: () -> Boolean,
    content: @Composable (tipVisible: Boolean) -> Unit,
) {
    val tooltip = rememberTooltipState(isPersistent = true)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED
    val claim by rememberUpdatedState(claimTip)
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = 4_500,
        containsText = true,
    ) ?: 4_500

    LaunchedEffect(active, timeout) {
        if (active && claim()) withTimeoutOrNull(timeout) { tooltip.show() }
    }

    val spacing = 8.dp
    val start = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Start, spacing)
    val above = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, spacing)
    val spacingPx = with(LocalDensity.current) { spacing.roundToPx() }
    val position = remember(start, above, spacingPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ) = (if (startSpace(anchorBounds, windowSize, layoutDirection) >= popupContentSize.width + spacingPx) {
                start
            } else {
                above
            }).calculatePosition(anchorBounds, windowSize, layoutDirection, popupContentSize)
        }
    }
    TooltipBox(
        positionProvider = position,
        tooltip = {
            val colors = bubbleColors()
            PlainTooltip(maxWidth = 132.dp, containerColor = colors.ink, contentColor = colors.paper) {
                Text(stringResource(R.string.first_entry_add_tip))
            }
        },
        state = tooltip,
        focusable = false,
        enableUserInput = false,
    ) {
        content(tooltip.isVisible)
    }
}

private fun startSpace(anchor: IntRect, window: IntSize, direction: LayoutDirection): Int =
    if (direction == LayoutDirection.Ltr) anchor.left else window.width - anchor.right
