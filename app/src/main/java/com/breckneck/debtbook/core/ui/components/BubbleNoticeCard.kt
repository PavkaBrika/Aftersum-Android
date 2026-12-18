package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.core.ui.theme.bubbleHeading

@Composable
internal fun BubbleNoticeCard(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    containerColor: Color = bubbleColors().mint,
    contentColor: Color = bubbleColors().onMint,
    trailing: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val titleStyle = MaterialTheme.typography.titleMedium.bubbleHeading()
    val titleLineHeight = with(LocalDensity.current) { titleStyle.lineHeight.toDp() }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = containerColor, contentColor = contentColor) {
        Column(
            Modifier.padding(
                start = 16.dp,
                top = 4.dp,
                end = if (trailing == null) 16.dp else 4.dp,
                bottom = if (action == null) 12.dp else 4.dp,
            ),
        ) {
            Row {
                Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.heightIn(min = titleLineHeight), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(20.dp))
                        }
                        Text(title, Modifier.semantics { heading() }, style = titleStyle)
                    }
                    Text(description, style = MaterialTheme.typography.bodyMedium)
                }
                trailing?.invoke()
            }
            if (action != null) Box(Modifier.align(Alignment.End)) { action() }
        }
    }
}
