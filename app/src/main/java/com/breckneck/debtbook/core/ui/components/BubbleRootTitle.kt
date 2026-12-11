package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.bubbleColors

internal val bubbleRootTitleTopPadding = 12.dp
internal val bubbleRootTitleMinHeight = 48.dp

@Composable
internal fun bubbleRootTitleStyle() = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.9).sp)

@Composable
internal fun BubbleRootTitle(title: String, modifier: Modifier = Modifier) {
    val colors = bubbleColors()
    Surface(
        modifier = modifier.dropShadow(CircleShape, BubbleElevation.PillShadow),
        shape = CircleShape,
        color = colors.paper,
        contentColor = colors.ink,
    ) {
        Box(Modifier.heightIn(min = bubbleRootTitleMinHeight), contentAlignment = Alignment.CenterStart) {
            Text(
                title,
                Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
                    .testTag("bubbleRootTitle").semantics { heading() },
                style = bubbleRootTitleStyle(),
            )
        }
    }
}
