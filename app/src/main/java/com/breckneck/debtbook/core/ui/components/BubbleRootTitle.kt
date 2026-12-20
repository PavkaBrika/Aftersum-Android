package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

internal val bubbleRootTitleTopPadding = 12.dp
internal val bubbleRootTitleMinHeight = 48.dp

@Composable
internal fun bubbleRootTitleStyle() = MaterialTheme.typography.headlineLarge.copy(
    fontSize = 32.sp, lineHeight = 42.sp, letterSpacing = (-0.9).sp,
)

@Composable
internal fun BubbleRootTitle(title: String, modifier: Modifier = Modifier, fitWidth: Boolean = false) {
    Box(modifier.heightIn(min = bubbleRootTitleMinHeight), contentAlignment = Alignment.CenterStart) {
        Text(title, Modifier.testTag("bubbleRootTitle").semantics { heading() },
            color = bubbleColors().ink, style = bubbleRootTitleStyle(),
            maxLines = if (fitWidth) 1 else Int.MAX_VALUE,
            autoSize = if (fitWidth) TextAutoSize.StepBased(16.sp, 32.sp) else null,
        )
    }
}

@Composable
internal fun BubbleRootTitleWithMenu(title: String, actions: @Composable () -> Unit) {
    val menu = remember { mutableStateOf<BubbleMenuMotion?>(null) }
    val width = remember { mutableIntStateOf(0) }
    Row(
        Modifier.fillMaxWidth().onSizeChanged { width.intValue = it.width },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BubbleRootTitle(
            title,
            Modifier.weight(1f, fill = false).graphicsLayer {
                val available = width.intValue - size.width.toInt() - 8.dp.roundToPx()
                alpha = menu.value?.headingAlpha(available) ?: 1f
            },
            fitWidth = true,
        )
        CompositionLocalProvider(LocalBubbleBarMenu provides menu) { actions() }
    }
}
