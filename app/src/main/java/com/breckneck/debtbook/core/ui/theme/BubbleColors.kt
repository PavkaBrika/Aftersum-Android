package com.breckneck.debtbook.core.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal data class BubbleColors(
    val background: Color,
    val paper: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val fill: Color,
    val mint: Color,
    val onMint: Color,
    val action: Color,
    val onAction: Color,
    val danger: Color,
    val dangerContainer: Color,
    val selectedTab: Color,
    val hero: Color,
    val onHero: Color,
    val heroMuted: Color,
    val heroBorder: Color,
) {
    val headerBubble: Color get() = paper.copy(alpha = .88f)
}

private val lightBubble = BubbleColors(
    background = Color(0xFFF6F7EF),
    paper = Color(0xFFFFFEF8),
    ink = Color(0xFF192E22),
    muted = Color(0xFF536459),
    border = Color(0xFFD9DFD3),
    fill = Color(0xFFE9EDE2),
    mint = Color(0xFFDBEDCD),
    onMint = Color(0xFF244C30),
    action = Color(0xFF204D39),
    onAction = Color(0xFFF6F9DF),
    danger = Color(0xFF984834),
    dangerContainer = Color(0xFFF9E5D9),
    selectedTab = Color(0xFFD6EDB4),
    hero = Color(0xFF164837),
    onHero = Color(0xFFFCFFEB),
    heroMuted = Color(0xFFC1D6BD),
    heroBorder = Color(0xFF47735C),
)

private val darkBubble = BubbleColors(
    background = Color(0xFF19251E),
    paper = Color(0xFF243128),
    ink = Color(0xFFEEF5E5),
    muted = Color(0xFFB4C2B2),
    border = Color(0xFF3B4A3E),
    fill = Color(0xFF2C3B30),
    mint = Color(0xFF314E39),
    onMint = Color(0xFFD3EDC7),
    action = Color(0xFFC5E8AC),
    onAction = Color(0xFF18321D),
    danger = Color(0xFFF4B29B),
    dangerContainer = Color(0xFF4B352F),
    selectedTab = Color(0xFFC5E8AC),
    hero = Color(0xFF123D30),
    onHero = Color(0xFFFCFFEB),
    heroMuted = Color(0xFFC4D6B9),
    heroBorder = Color(0xFF456953),
)

private val lightTab = BubbleColors(
    background = Color(0xFFF1F3F5),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF141E27),
    muted = Color(0xFF586570),
    border = Color(0xFFDFE4E7),
    fill = Color(0xFFE7EBEE),
    mint = Color(0xFFE0F2EB),
    onMint = Color(0xFF005947),
    action = Color(0xFF006455),
    onAction = Color(0xFFFFFFFF),
    danger = Color(0xFFB73540),
    dangerContainer = Color(0xFFFCE8E7),
    selectedTab = Color(0xFFDDF3EB),
    hero = Color(0xFF103842),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC3DADB),
    heroBorder = Color(0xFF50777B),
)

private val darkTab = BubbleColors(
    background = Color(0xFF101519),
    paper = Color(0xFF1C2329),
    ink = Color(0xFFF5F7F8),
    muted = Color(0xFFB2BFC9),
    border = Color(0xFF343F46),
    fill = Color(0xFF29343B),
    mint = Color(0xFF1E403B),
    onMint = Color(0xFFABEFDA),
    action = Color(0xFF92E4CA),
    onAction = Color(0xFF0A332C),
    danger = Color(0xFFFFACAC),
    dangerContainer = Color(0xFF48292F),
    selectedTab = Color(0xFF185149),
    hero = Color(0xFF123842),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC3DADB),
    heroBorder = Color(0xFF50777B),
)

// Keep the prototype local to each root. A detail route can be composed beside its
// parent during Back, so this must not be derived from the current back stack entry.
internal val LocalMainTabStyle = staticCompositionLocalOf { false }

@Composable
internal fun MainTabTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMainTabStyle provides true, content = content)
}

@Composable
internal fun mainTabColors(): BubbleColors =
    if (LocalDebtBookDarkTheme.current) darkTab else lightTab

@Composable
internal fun bubbleColors(): BubbleColors = when {
    LocalMainTabStyle.current -> mainTabColors()
    LocalDebtBookDarkTheme.current -> darkBubble
    else -> lightBubble
}
