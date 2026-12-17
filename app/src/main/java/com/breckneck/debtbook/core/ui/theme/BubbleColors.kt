package com.breckneck.debtbook.core.ui.theme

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
    val selectedTab: Color,
    val hero: Color,
    val onHero: Color,
    val heroMuted: Color,
    val heroBorder: Color,
) {
    val onSelectedTab get() = Color(0xFF203D26)
    val incomingOnPaper get() = action
    val outgoingContainer = outgoingOnPaper.copy(alpha = .10f).compositeOver(paper)
    val incomingOnHero get() = lime
    val outgoingOnHero get() = peach
    val headerBubble: Color get() = paper.copy(alpha = .88f)
}

internal val illustrationMint = Color(0xFFD9F3AD)
private val peach = Color(0xFFFFB393)
private val lime = Color(0xFFDDF58A)

internal val lightPalette = BubbleColors(
    background = Color(0xFFF1F3F5),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF141E27),
    muted = Color(0xFF586570),
    border = Color(0xFFDFE4E7),
    fill = Color(0xFFE7EBEE),
    mint = Color(0xFFDBEDCD),
    onMint = Color(0xFF244C30),
    action = Color(0xFF204D39),
    onAction = Color(0xFFF6F9DF),
    danger = Color(0xFFB73540),
    dangerContainer = Color(0xFFFCE8E7),
    outgoingOnPaper = Color(0xFFA54622),
    overdue = Color(0xFFB12C38),
    overdueContainer = Color(0xFFFDEBED),
    dueSoon = Color(0xFF8D4906),
    dueSoonContainer = Color(0xFFFFF1DA),
    selectedTab = Color(0xFFD6EDB4),
    hero = Color(0xFF164837),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC1D6BD),
    heroBorder = Color(0xFF47735C),
)

internal val darkPalette = BubbleColors(
    background = Color(0xFF101519),
    paper = Color(0xFF1C2329),
    ink = Color(0xFFF5F7F8),
    muted = Color(0xFFB2BFC9),
    border = Color(0xFF343F46),
    fill = Color(0xFF29343B),
    mint = Color(0xFF314E39),
    onMint = Color(0xFFD3EDC7),
    action = Color(0xFFC5E8AC),
    onAction = Color(0xFF18321D),
    danger = Color(0xFFFFACAC),
    dangerContainer = Color(0xFF48292F),
    outgoingOnPaper = peach,
    overdue = Color(0xFFFFAAA9),
    overdueContainer = Color(0xFF452629),
    dueSoon = Color(0xFFFFCB73),
    dueSoonContainer = Color(0xFF40311D),
    selectedTab = Color(0xFFC5E8AC),
    hero = Color(0xFF123D30),
    onHero = Color(0xFFFFFFFF),
    heroMuted = Color(0xFFC4D6B9),
    heroBorder = Color(0xFF456953),
)

@Composable
internal fun bubbleColors(): BubbleColors =
    if (LocalDebtBookDarkTheme.current) darkPalette else lightPalette
