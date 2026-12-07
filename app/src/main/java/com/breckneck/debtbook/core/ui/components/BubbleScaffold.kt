package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.navigation.LocalFirstRunFormReveal
import com.breckneck.debtbook.core.navigation.firstRunFormAlpha
import com.breckneck.debtbook.core.ui.theme.bubbleColors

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
    statusBarScrim: Boolean = topBar == null,
    bottomBarScrim: Boolean = true,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    val colors = bubbleColors()
    val reveal = LocalFirstRunFormReveal.current
    fun Modifier.revealContent(header: Boolean = false) =
        if (reveal == null) this else graphicsLayer { alpha = firstRunFormAlpha(reveal.value, header) }
    val direction = LocalLayoutDirection.current
    val start = hostInsets.calculateStartPadding(direction)
    val end = hostInsets.calculateEndPadding(direction)
    val density = LocalDensity.current
    var fabHeightPx by remember { mutableIntStateOf(0) }
    val fabClearance = if (floatingActionButton == null) 0.dp else {
        with(density) { fabHeightPx.toDp().coerceAtLeast(bubbleAddFabSize) } + 16.dp
    }
    val insetContentForIme = !scrollBehindBarsWithIme && WindowInsets.ime.getBottom(density) > 0
    Scaffold(
        modifier = modifier.fillMaxSize().imePadding(),
        containerColor = colors.background,
        contentColor = colors.ink,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (topBar != null) {
                if (reveal == null) topBar()
                else Box(Modifier.revealContent(header = true)) { topBar() }
            }
        },
        snackbarHost = snackbarHost,
        floatingActionButton = {
            if (floatingActionButton != null) {
                Box(Modifier.padding(end = end).onSizeChanged { fabHeightPx = it.height }) {
                    floatingActionButton()
                }
            }
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().revealContent()) {
                if (tabs != null && bottomAction != null) {
                    Column(
                        Modifier.fillMaxWidth().padding(
                            start = start + 16.dp, end = end + 16.dp, top = 4.dp, bottom = 4.dp,
                        ),
                    ) { bottomAction() }
                }
                val scrim = if (bottomBarScrim) {
                    Modifier.background(
                        Brush.verticalGradient(listOf(colors.background.copy(alpha = 0f), colors.background.copy(alpha = .9f))),
                    )
                } else {
                    Modifier
                }
                Column(
                    Modifier.fillMaxWidth().then(scrim)
                        .padding(start = start, end = end, bottom = hostInsets.calculateBottomPadding()),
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
            Box(Modifier.fillMaxSize().revealContent().then(if (insetContentForIme) Modifier.padding(top = top, bottom = bottom) else Modifier)) {
                content(PaddingValues(
                    start = start + contentPadding.calculateStartPadding(direction),
                    top = contentPadding.calculateTopPadding() + if (insetContentForIme) 0.dp else top,
                    end = end + contentPadding.calculateEndPadding(direction),
                    bottom = contentPadding.calculateBottomPadding() + fabClearance + if (insetContentForIme) 0.dp else bottom,
                ))
            }
            if (statusBarScrim) {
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
        }
    }
}
