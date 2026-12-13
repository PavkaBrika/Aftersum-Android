package com.breckneck.debtbook.core.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    val titleStyle = MaterialTheme.typography.titleMedium
    val titleLineHeight = with(LocalDensity.current) { titleStyle.lineHeight.toDp() }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.mint, contentColor = colors.onMint) {
        Column(Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)) {
            Row {
                Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.heightIn(min = titleLineHeight), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(20.dp))
                        }
                        Text(stringResource(title), Modifier.semantics { heading() }, style = titleStyle, fontWeight = FontWeight.Bold)
                    }
                    Text(stringResource(description), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onDismiss, Modifier.size(48.dp), enabled = enabled) {
                    Icon(Icons.Outlined.Close, stringResource(dismissLabel), tint = colors.onMint)
                }
            }
            TextButton(
                onClick = onAction,
                modifier = Modifier.align(Alignment.End),
                enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onMint),
            ) {
                Text(stringResource(action), Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold)
                if (opensDestination) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
            }
        }
    }
}
