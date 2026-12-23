package com.breckneck.debtbook.core.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun BubbleHint(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes description: Int,
    @StringRes dismissLabel: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    opensDestination: Boolean = true,
) {
    val colors = bubbleColors()
    BubbleNoticeCard(
        title = stringResource(title),
        description = stringResource(description),
        modifier = modifier,
        icon = icon,
        trailing = {
            IconButton(onDismiss, Modifier.size(48.dp), enabled = enabled) {
                Icon(Icons.Outlined.Close, stringResource(dismissLabel), tint = colors.onMint)
            }
        },
    ) {
        BubbleNoticeAction(action, onAction, enabled = enabled, opensDestination = opensDestination)
    }
}

@Composable
internal fun BubbleNoticeAction(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    opensDestination: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
    ) {
        Text(stringResource(label), Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold)
        if (opensDestination) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
    }
}
