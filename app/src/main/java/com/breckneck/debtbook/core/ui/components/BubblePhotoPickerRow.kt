package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun BubblePhotoPickerRow(
    label: String,
    removeLabel: String,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    thumbnail: (@Composable () -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val colors = bubbleColors()
    BubbleListRow(
        modifier.clickable(enabled = enabled, role = Role.Button, onClick = onPick)
            .heightIn(min = 52.dp)
            .padding(start = 14.dp, end = 8.dp),
        leading = thumbnail ?: {
            Icon(Icons.Outlined.AddAPhoto, null, Modifier.padding(6.dp), tint = colors.muted)
        },
        trailing = onRemove?.let { remove ->
            {
                IconButton(onClick = remove, enabled = enabled) {
                    Icon(Icons.Outlined.Close, removeLabel)
                }
            }
        },
    ) {
        Text(label, color = colors.action, style = MaterialTheme.typography.bodyMedium)
    }
}
