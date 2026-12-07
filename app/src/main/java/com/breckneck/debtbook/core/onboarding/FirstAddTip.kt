package com.breckneck.debtbook.core.onboarding

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirstAddTip(
    claimTip: () -> Boolean,
    sectionReady: Boolean,
    highlightWhileEmpty: Boolean,
    besideButton: Boolean = false,
    content: @Composable (highlighted: Boolean) -> Unit,
) {
    val tooltip = rememberTooltipState(isPersistent = true)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = sectionReady && LocalRouteActive.current && lifecycle == Lifecycle.State.RESUMED
    var highlightReady by remember(active) { mutableStateOf(false) }
    val claim by rememberUpdatedState(claimTip)
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = 4_500,
        containsText = true,
    ) ?: 4_500

    LaunchedEffect(active, timeout) {
        if (!active) return@LaunchedEffect
        delay(3_500)
        highlightReady = true
        if (claim()) withTimeoutOrNull(timeout) { tooltip.show() }
    }

    val placement = if (besideButton) TooltipAnchorPosition.Start else TooltipAnchorPosition.Above
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            placement,
            spacingBetweenTooltipAndAnchor = 10.dp,
        ),
        tooltip = {
            val colors = bubbleColors()
            PlainTooltip(
                caretShape = TooltipDefaults.caretShape(DpSize(14.dp, 8.dp)),
                maxWidth = if (besideButton) 108.dp else 208.dp,
                shape = RoundedCornerShape(14.dp),
                containerColor = colors.ink,
                contentColor = colors.paper,
            ) {
                Text(stringResource(R.string.first_entry_add_tip), Modifier.padding(horizontal = 5.dp, vertical = 4.dp))
            }
        },
        state = tooltip,
        focusable = false,
        enableUserInput = false,
    ) {
        content(tooltip.isVisible || (highlightReady && highlightWhileEmpty))
    }
}
