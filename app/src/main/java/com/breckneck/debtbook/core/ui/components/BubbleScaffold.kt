package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

/** Actual bottom bar, excluding floating actions and the list’s trailing spacing. */
internal val LocalBubbleFooterInset = compositionLocalOf { 0.dp }

/** The scrollable fills the window. Apply the supplied padding inside its scroll range. */
@Composable
internal fun BubbleScaffold(
    hostInsets: PaddingValues,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    topBar: (@Composable () -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    tabs: (@Composable () -> Unit)? = null,
    floatingActionButton: (@Composable () -> Unit)? = null,
    snackbarHost: @Composable () -> Unit = {},
    scrollBehindBarsWithIme: Boolean = false,
    fabBesideContent: Boolean = false,
    statusBarScrim: Boolean = topBar == null,
    bottomBarScrim: Boolean = true,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val colors = bubbleColors()
    val direction = LocalLayoutDirection.current
    val start = hostInsets.calculateStartPadding(direction)
    val end = hostInsets.calculateEndPadding(direction)
    val density = LocalDensity.current
    var fabHeightPx by remember { mutableIntStateOf(0) }
    val fabClearance = if (floatingActionButton == null || fabBesideContent) 0.dp else {
        with(density) { fabHeightPx.toDp().coerceAtLeast(bubbleAddFabSize) } + 16.dp
    }
    val insetContentForIme = !scrollBehindBarsWithIme && WindowInsets.ime.getBottom(density) > 0
    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        containerColor = colors.background,
        contentColor = colors.ink,
        contentWindowInsets = WindowInsets(0),
        topBar = { topBar?.invoke() },
        snackbarHost = snackbarHost,
        floatingActionButton = {
            if (floatingActionButton != null) {
                Box(Modifier.padding(end = end).onSizeChanged { fabHeightPx = it.height }) {
                    floatingActionButton()
                }
            }
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth()) {
                if (tabs != null && bottomAction != null) {
                    Column(
                        Modifier.fillMaxWidth().padding(
                            start = start + 16.dp, end = end + 16.dp, top = 4.dp, bottom = 4.dp,
                        ),
                    ) { bottomAction() }
                }
                val scrim = when {
                    !bottomBarScrim -> Modifier
                    tabs != null -> Modifier.background(
                        Brush.verticalGradient(
                            0f to colors.background.copy(alpha = 0f),
                            .6f to colors.background.copy(alpha = .91f),
                            1f to colors.background.copy(alpha = .91f),
                        ),
                    )
                    else -> Modifier.background(
                        Brush.verticalGradient(listOf(colors.background.copy(alpha = 0f), colors.background.copy(alpha = .9f))),
                    )
                }
                Column(
                    // The host inset includes the banner and system navigation. Leave the
                    // list visible there, even when a screen has no footer of its own.
                    Modifier.fillMaxWidth()
                        .padding(start = start, end = end, bottom = hostInsets.calculateBottomPadding())
                        .then(scrim),
                ) {
                    if (tabs == null) bottomAction?.invoke() else tabs()
                }
            }
        },
    ) { bars ->
        val top = if (topBar == null) hostInsets.calculateTopPadding() else bars.calculateTopPadding()
        val bottom = bars.calculateBottomPadding()
        Box(Modifier.fillMaxSize()) {
            // Give focus scrolling the unobstructed viewport while editing a field.
            Box(Modifier.fillMaxSize().then(if (insetContentForIme) Modifier.padding(top = top, bottom = bottom) else Modifier)) {
                val footer = if (tabs != null) (bottom - bubbleTabVerticalPadding).coerceAtLeast(0.dp) else bottom
                CompositionLocalProvider(LocalBubbleFooterInset provides footer) {
                    content(PaddingValues(
                        start = start + contentPadding.calculateStartPadding(direction),
                        top = contentPadding.calculateTopPadding() + if (insetContentForIme) 0.dp else top,
                        end = end + contentPadding.calculateEndPadding(direction),
                        bottom = contentPadding.calculateBottomPadding() + fabClearance + if (insetContentForIme) 0.dp else bottom,
                    ))
                }
            }
            if (statusBarScrim) BubbleStatusBarScrim(hostInsets)
        }
    }
}

@Composable
internal fun BubbleStatusBarScrim(hostInsets: PaddingValues) {
    val colors = bubbleColors()
    Spacer(
        Modifier.fillMaxWidth().height(hostInsets.calculateTopPadding() + 12.dp).background(
            Brush.verticalGradient(
                0f to colors.background.copy(alpha = .94f),
                .45f to colors.background.copy(alpha = .84f),
                1f to colors.background.copy(alpha = 0f),
            ),
        ),
    )
}
