package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun BubbleFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labelModifier: Modifier = Modifier,
) {
    val colors = bubbleColors()
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, modifier = labelModifier) },
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(11.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.paper, labelColor = colors.muted,
            selectedContainerColor = colors.ink,
            selectedLabelColor = colors.paper,
        ),
        border = null,
    )
}
