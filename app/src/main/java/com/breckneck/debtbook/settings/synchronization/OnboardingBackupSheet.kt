package com.breckneck.debtbook.settings.synchronization

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.onboarding.FirstRunMotionDuration
import com.breckneck.debtbook.core.onboarding.FirstRunMotionEasing
import com.breckneck.debtbook.core.ui.components.reportSheetHeight
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun OnboardingBackupSheet(
    animate: Boolean,
    onDismiss: () -> Unit,
    scroll: ScrollState,
    content: @Composable (Boolean, () -> Unit) -> Unit,
) {
    val colors = bubbleColors()
    val showing = remember { MutableTransitionState(!animate).apply { targetState = true } }
    val close: () -> Unit = { showing.targetState = false }
    val duration = if (animate) FirstRunMotionDuration else 0
    val density = LocalDensity.current
    val cancel = stringResource(R.string.cancel)
    val pane = stringResource(R.string.first_entry_restore)
    LaunchedEffect(showing.isIdle, showing.currentState) {
        if (showing.isIdle && !showing.currentState && !showing.targetState) onDismiss()
    }
    var fullHeight by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = !fullHeight, dismissOnClickOutside = !fullHeight,
        ),
    ) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window != null) {
                val lightPaper = colors.background.luminance() > .5f
                window.setDimAmount(0f)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    @Suppress("DEPRECATION")
                    window.statusBarColor = android.graphics.Color.TRANSPARENT
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && lightPaper) {
                        0x99000000.toInt()
                    } else {
                        android.graphics.Color.TRANSPARENT
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = fullHeight && lightPaper
                controller.isAppearanceLightNavigationBars = lightPaper
            }
        }
        AnimatedVisibility(
            visibleState = showing,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize()
                        .animateEnterExit(
                            enter = fadeIn(tween(duration, easing = FirstRunMotionEasing)),
                            exit = fadeOut(tween(duration, easing = FirstRunMotionEasing)),
                        )
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = !fullHeight,
                            onClickLabel = cancel,
                            onClick = close,
                        ),
                )
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .reportSheetHeight(statusBarHeight = WindowInsets.safeDrawing.getTop(density)) { fullHeight = it != null }
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .animateEnterExit(
                            enter = slideInVertically(tween(duration, easing = FirstRunMotionEasing)) {
                                with(density) { 32.dp.roundToPx() }
                            },
                            exit = slideOutVertically(tween(duration, easing = FirstRunMotionEasing)) {
                                with(density) { 24.dp.roundToPx() }
                            },
                        )
                        .semantics { paneTitle = pane },
                    shape = if (fullHeight) RectangleShape else RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                    color = colors.background,
                    contentColor = colors.ink,
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .verticalScroll(scroll)
                            .windowInsetsPadding(
                                if (fullHeight) WindowInsets.safeDrawing
                                else WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                            )
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { content(showing.isIdle && showing.targetState, close) }
                }
            }
        }
    }
}
