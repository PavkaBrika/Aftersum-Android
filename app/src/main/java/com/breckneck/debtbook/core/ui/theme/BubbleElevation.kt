package com.breckneck.debtbook.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

internal val LocalInsideRaisedCard = staticCompositionLocalOf { false }

@Composable
internal fun RaisedCardContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInsideRaisedCard provides true, content = content)
}

internal object BubbleElevation {
    val Card @Composable get() = if (LocalInsideRaisedCard.current) 0.dp else 2.dp
    val Control = 3.dp
    val Floating = 6.dp
    val Menu = 8.dp

    val PillShadow = Shadow(
        radius = 4.dp,
        color = Color(0x30102116),
        offset = DpOffset(0.dp, 2.dp),
    )
    val NavigationShadow = Shadow(
        radius = 9.dp,
        color = Color(0x47102116),
        offset = DpOffset(0.dp, 3.dp),
    )
}
