package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors

/** Pass a null [scrollState] for a [BubbleSheetLayout] that owns scrolling and padding. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BubbleBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
    hideRequested: Boolean = false,
    scrollState: ScrollState? = rememberScrollState(),
    content: @Composable (enabled: Boolean, close: () -> Unit) -> Unit,
) {
    val colors = bubbleColors()
    var closeRequested by remember { mutableStateOf(false) }
    val closing = closeRequested || hideRequested
    val canDismiss by rememberUpdatedState(dismissEnabled || hideRequested)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || canDismiss },
    )
    DebtBookBottomSheet(
        onDismiss = { if (canDismiss) onDismiss() },
        hideRequested = closing,
        modifier = modifier,
        sheetState = sheetState,
        gesturesEnabled = dismissEnabled,
        contentHandlesVerticalInsets = true,
        shape = shape,
        containerColor = colors.background,
        contentColor = colors.ink,
    ) {
        val enabled = dismissEnabled && !closing
        val close = { closeRequested = true }
        if (scrollState == null) {
            content(enabled, close)
        } else {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .verticalScroll(scrollState, enabled = LocalFullHeightSheet.current)
                    .sheetVerticalInsets()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content(enabled, close) }
        }
    }
}

@Composable
internal fun BubbleSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    closeModifier: Modifier = Modifier,
    floating: Boolean = false,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val colors = bubbleColors()
        val label = Modifier.weight(1f).wrapContentWidth(Alignment.Start)
        Text(
            title,
            modifier = (if (floating) label
                .dropShadow(CircleShape, BubbleElevation.PillShadow)
                .background(colors.headerBubble, CircleShape)
                .border(1.dp, colors.border, CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp)
            else label).semantics { heading() },
            style = if (floating) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        BubbleSheetCloseButton(onClose, closeModifier, enabled)
    }
}

@Composable
internal fun BubbleSheetCloseButton(onClose: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    BubbleIconButton(onClick = onClose, modifier = modifier, enabled = enabled, diameter = 42.dp) {
        Icon(Icons.Outlined.Close, stringResource(R.string.cancel), Modifier.size(20.dp))
    }
}

// Sheet actions stop accepting taps during submission and dismissal, but keep their color as they slide out.
internal fun sheetActionColors(containerColor: Color, contentColor: Color) = ButtonColors(
    containerColor = containerColor,
    contentColor = contentColor,
    disabledContainerColor = containerColor,
    disabledContentColor = contentColor,
)
