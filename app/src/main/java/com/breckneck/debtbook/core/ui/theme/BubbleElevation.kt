package com.breckneck.debtbook.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

internal enum class BubbleContainer { Screen, RaisedCard, BottomSheet }

internal val LocalBubbleContainer = staticCompositionLocalOf { BubbleContainer.Screen }

@Composable
internal fun RaisedCardContent(content: @Composable () -> Unit) {
    // An outlined group in a sheet keeps the sheet's treatment for its icon buttons.
    if (LocalBubbleContainer.current == BubbleContainer.BottomSheet) {
        content()
    } else {
        CompositionLocalProvider(LocalBubbleContainer provides BubbleContainer.RaisedCard, content = content)
    }
}

internal object BubbleElevation {
    val Card @Composable get() = if (LocalBubbleContainer.current == BubbleContainer.Screen) 2.dp else 0.dp
    val Balance @Composable get() = if (LocalBubbleContainer.current == BubbleContainer.Screen) 4.dp else 0.dp
    val Control = 3.dp
    val Floating = 4.dp
    val Menu = 8.dp

    val PillShadow = pillShadow(spread = 0.dp)

    fun pillShadow(spread: Dp) = Shadow(
        radius = 4.dp,
        spread = spread,
        color = Color(0x30102116),
        offset = DpOffset(0.dp, 2.dp),
    )

    val NavigationShadow = Shadow(
        radius = 12.dp,
        color = Color(0x3210202C),
        offset = DpOffset(0.dp, 3.dp),
    )
}
