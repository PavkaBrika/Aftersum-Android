package com.breckneck.debtbook.core.ui.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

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
    val outgoingOnPaper: Color,
    val overdue: Color,
    val overdueContainer: Color,
    val dueSoon: Color,
    val dueSoonContainer: Color,
    val hero: Color,
    val onHero: Color,
    val heroMuted: Color,
    val heroBorder: Color,
) {
    val selectedTab get() = mint
    val incomingOnPaper get() = action
    val outgoingContainer = outgoingOnPaper.copy(alpha = .10f).compositeOver(paper)
    val incomingOnHero get() = illustrationMint
    val outgoingOnHero get() = peach
    val headerBubble: Color get() = paper.copy(alpha = .88f)
}

internal val illustrationMint = Color(0xFF92E4CA)
private val peach = Color(0xFFFFB393)
private val teal = Color(0xFF006455)

internal val lightPalette = BubbleColors(
    background = Color(0xFFF1F3F5),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF141E27),
    muted = Color(0xFF586570),
    border = Color(0xFFDFE4E7),
    fill = Color(0xFFE7EBEE),
    mint = Color(0xFFE0F2EB),
    onMint = teal,
    action = teal,
    onAction = Color(0xFFFFFFFF),
    danger = Color(0xFFB73540),
    dangerContainer = Color(0xFFFCE8E7),
    outgoingOnPaper = Color(0xFFA54622),
    overdue = Color(0xFFB12C38),
    overdueContainer = Color(0xFFFDEBED),
    dueSoon = Color(0xFF8D4906),
    dueSoonContainer = Color(0xFFFFF1DA),
    hero = Color(0xFF103842),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC3DADB),
    heroBorder = Color(0xFF50777B),
)

internal val darkPalette = BubbleColors(
    background = Color(0xFF101519),
    paper = Color(0xFF1C2329),
    ink = Color(0xFFF5F7F8),
    muted = Color(0xFFB2BFC9),
    border = Color(0xFF343F46),
    fill = Color(0xFF29343B),
    mint = Color(0xFF1E403B),
    onMint = illustrationMint,
    action = illustrationMint,
    onAction = Color(0xFF0A332C),
    danger = Color(0xFFFFACAC),
    dangerContainer = Color(0xFF48292F),
    outgoingOnPaper = peach,
    overdue = Color(0xFFFFAAA9),
    overdueContainer = Color(0xFF452629),
    dueSoon = Color(0xFFFFCB73),
    dueSoonContainer = Color(0xFF40311D),
    hero = Color(0xFF123842),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC3DADB),
    heroBorder = Color(0xFF50777B),
)

@Composable
internal fun bubbleColors(): BubbleColors =
    if (LocalDebtBookDarkTheme.current) darkPalette else lightPalette
internal val LocalMainTabStyle = staticCompositionLocalOf { false }

@Composable
internal fun MainTabTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMainTabStyle provides true, content = content)
}
