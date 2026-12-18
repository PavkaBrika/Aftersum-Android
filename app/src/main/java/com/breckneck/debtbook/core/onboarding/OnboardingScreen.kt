package com.breckneck.debtbook.core.onboarding

import android.view.Window
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CallMade
import androidx.compose.material.icons.outlined.CallReceived
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.FirstRunNavigationMotion
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleIconButton
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.settings.synchronization.OnboardingBackupActions

internal const val FirstRunMotionDuration = 1100
internal val FirstRunMotionEasing = CubicBezierEasing(.36f, .15f, .24f, 1f)
internal val FirstRunSheetRadius = 26.dp

internal enum class OnboardingPage { WELCOME, CHOICE, RESTORE }

private data class EntryOption(
    val choice: EntryType,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
)

private val entryOptions = listOf(
    EntryOption(EntryType.EXPENSE, R.string.finance_add_expense, R.string.first_entry_expense_description, Icons.Outlined.CallMade),
    EntryOption(EntryType.INCOME, R.string.finance_add_income, R.string.first_entry_income_description, Icons.Outlined.CallReceived),
    EntryOption(EntryType.DEBT, R.string.first_entry_add_debt, R.string.first_entry_debt_description, Icons.Outlined.MenuBook),
    EntryOption(EntryType.GOAL, R.string.goal_create, R.string.first_entry_goal_description, Icons.Outlined.Flag),
)

@Composable
internal fun OnboardingScreen(
    window: Window,
    insets: PaddingValues,
    page: OnboardingPage,
    animate: Boolean,
    awaitSplash: suspend () -> Unit,
    resumed: Boolean,
    panelProgress: State<Float>?,
    navigationMotion: FirstRunNavigationMotion,
    backup: OnboardingBackupActions,
    onWelcomeShown: () -> Unit,
    onPage: (OnboardingPage) -> Unit,
    onChoose: (EntryType) -> Unit,
    onSkip: () -> Unit,
) {
    val colors = bubbleColors()
    val active = LocalRouteActive.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val focusManager = LocalFocusManager.current
    val inputModeManager = LocalInputModeManager.current
    var playedArrival by rememberSaveable { mutableStateOf(false) }
    val playArrival = remember { animate && !playedArrival && page == OnboardingPage.WELCOME }
    val arrival = remember { WelcomeArrival(playArrival) }
    LaunchedEffect(arrival) {
        playedArrival = true
        if (playArrival) {
            awaitSplash()
            withFrameNanos { }
            arrival.play()
        }
    }

    val scene = updateTransition(page, label = "First-run panel")
    val compact by scene.animateFloat(
        transitionSpec = {
            if (animate) tween(FirstRunMotionDuration, easing = FirstRunMotionEasing) else snap()
        },
        label = "Orbit shape",
    ) { if (it == OnboardingPage.WELCOME) 0f else 1f }
    val launchFinished by remember(arrival) { derivedStateOf { arrival.panel == 1f } }
    val interactive = active && resumed && launchFinished && panelProgress == null &&
        !scene.isRunning && scene.currentState == page
    var welcomeReported by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(interactive, page) {
        if (interactive && page == OnboardingPage.WELCOME && !welcomeReported) {
            welcomeReported = true
            onWelcomeShown()
        }
    }
    var returnFocus by rememberSaveable { mutableIntStateOf(0) }
    var welcomeFocus by rememberSaveable { mutableIntStateOf(0) }
    var focusedAction by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    fun focusAfterKeyboardActivation(@StringRes action: Int): Int = action.takeIf {
        it == focusedAction && inputModeManager.inputMode == InputMode.Keyboard
    } ?: 0
    LaunchedEffect(interactive, returnFocus) {
        if (interactive && returnFocus != 0) {
            focus.requestFocus()
            returnFocus = 0
        }
    }
    fun backToWelcome() {
        if (!interactive) return
        focusManager.clearFocus(force = true)
        returnFocus = welcomeFocus
        welcomeFocus = 0
        onPage(OnboardingPage.WELCOME)
    }
    RouteBackHandler(enabled = page != OnboardingPage.WELCOME || !interactive) {
        if (page == OnboardingPage.RESTORE) backup.back(::backToWelcome) else backToWelcome()
    }

    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    val lightStatus = remember(controller) { controller.isAppearanceLightStatusBars }
    val lightNavigation = remember(controller) { controller.isAppearanceLightNavigationBars }
    DisposableEffect(controller) {
        onDispose {
            controller.isAppearanceLightStatusBars = lightStatus
            controller.isAppearanceLightNavigationBars = lightNavigation
        }
    }
    val density = LocalDensity.current
    val statusHeight = with(density) { insets.calculateTopPadding().toPx() }
    val navigationHeight = with(density) { insets.calculateBottomPadding().toPx() }
    var panelHeight by remember { mutableIntStateOf(0) }
    val launchPaperAtBars by remember(arrival) { derivedStateOf { arrival.fill < .95f } }
    val welcomePaperAtNavigation by remember(arrival, navigationHeight) {
        derivedStateOf { panelHeight * arrival.panel >= navigationHeight }
    }
    val expandedPaperAtStatus by remember(panelProgress, navigationMotion, statusHeight) {
        derivedStateOf { panelProgress?.let { navigationMotion.sheetTop(it.value) <= statusHeight } }
    }
    val darkStatusIcons = lightStatus && (launchPaperAtBars || (expandedPaperAtStatus ?: !active))
    val darkNavigationIcons = lightNavigation &&
        (launchPaperAtBars || welcomePaperAtNavigation || !active)
    SideEffect {
        controller.isAppearanceLightStatusBars = darkStatusIcons
        controller.isAppearanceLightNavigationBars = darkNavigationIcons
    }

    val background = colorResource(R.color.bubble_window_background)
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds().welcomeBackground(arrival, background, colors.hero),
    ) {
        val direction = LocalLayoutDirection.current
        val headroom = (maxHeight * .18f).coerceIn(72.dp, 106.dp)
        val sidePadding = if (maxHeight < 600.dp) 18.dp else 22.dp
        val panelPadding = PaddingValues(
            start = sidePadding + insets.calculateStartPadding(direction),
            end = sidePadding + insets.calculateEndPadding(direction),
            top = if (maxHeight < 600.dp) 12.dp else 20.dp,
            bottom = insets.calculateBottomPadding() + 4.dp,
        )
        val welcomeTitleSize = (maxWidth.value * .09f).coerceIn(28f, 36f).sp
        val panelTitleSize = (maxWidth.value * .07f).coerceIn(22f, 28f).sp
        OnboardingArtwork(
            modifier = Modifier.fillMaxSize(),
            topInset = insets.calculateTopPadding(),
            arrival = arrival,
            panelHeight = { panelHeight },
            compact = { compact },
            shimmer = animate && active && lifecycle.isAtLeast(Lifecycle.State.RESUMED),
        )
        val sheet = if (panelProgress == null) {
            Modifier.clip(RoundedCornerShape(topStart = FirstRunSheetRadius, topEnd = FirstRunSheetRadius))
                .background(colors.background)
        } else {
            Box(with(navigationMotion) { Modifier.matchParentSize().drawPaper(panelProgress, colors.background) })
            with(navigationMotion) { Modifier.moveChoice(panelProgress) }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = (maxHeight - insets.calculateTopPadding() - headroom).coerceAtLeast(1.dp))
                .onSizeChanged { panelHeight = it.height }
                .onGloballyPositioned {
                    if (page == OnboardingPage.CHOICE) navigationMotion.updateChoiceTop(it.positionInRoot().y)
                }
                .graphicsLayer { translationY = size.height * (1f - arrival.panel) }
                .then(sheet),
            contentAlignment = Alignment.TopCenter,
        ) {
            scene.AnimatedContent(
                transitionSpec = {
                    val enter = fadeIn(keyframes {
                        durationMillis = if (animate) FirstRunMotionDuration else 0
                        if (animate) {
                            0f at 550 using CubicBezierEasing(0f, 0f, .58f, 1f)
                            1f at 858
                        }
                    })
                    val exit = fadeOut(keyframes {
                        durationMillis = if (animate) FirstRunMotionDuration else 0
                        if (animate) {
                            1f at 286 using CubicBezierEasing(.42f, 0f, 1f, 1f)
                            0f at 550
                        }
                    })
                    (enter togetherWith exit).using(SizeTransform(clip = true) { _, _ ->
                        if (animate) tween(FirstRunMotionDuration, easing = FirstRunMotionEasing) else snap()
                    })
                },
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            ) { shown ->
                val enabled = interactive && shown == page
                fun actionModifier(@StringRes action: Int) = Modifier
                    .then(if (enabled && returnFocus == action) Modifier.focusRequester(focus) else Modifier)
                    .focusProperties { canFocus = enabled }
                    .onFocusChanged {
                        if (it.isFocused) focusedAction = action
                        else if (focusedAction == action) focusedAction = 0
                    }
                Column(
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(panelPadding)
                        .then(if (enabled) Modifier else Modifier.semantics { hideFromAccessibility() }),
                ) {
                    when (shown) {
                        OnboardingPage.WELCOME -> {
                            Text(
                                stringResource(R.string.first_entry_welcome),
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontSize = welcomeTitleSize, lineHeight = welcomeTitleSize * 1.12f,
                                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.85).sp,
                                ),
                                color = colors.ink,
                            )
                            Text(
                                stringResource(R.string.first_entry_welcome_description),
                                Modifier.padding(top = 12.dp, bottom = 16.dp),
                                style = MaterialTheme.typography.bodyLarge, color = colors.muted,
                            )
                            BubbleButton(
                                onClick = {
                                    if (enabled) {
                                        welcomeFocus = focusAfterKeyboardActivation(R.string.first_entry_start)
                                        focusManager.clearFocus(force = true)
                                        onPage(OnboardingPage.CHOICE)
                                    }
                                },
                                modifier = actionModifier(R.string.first_entry_start).fillMaxWidth(),
                                enabled = enabled,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.action,
                                    contentColor = colors.onAction,
                                    disabledContainerColor = colors.action,
                                    disabledContentColor = colors.onAction,
                                ),
                            ) { Text(stringResource(R.string.first_entry_start)) }
                            OnboardingLink(R.string.first_entry_restore, actionModifier(R.string.first_entry_restore), enabled) {
                                if (enabled) {
                                    welcomeFocus = focusAfterKeyboardActivation(R.string.first_entry_restore)
                                    focusManager.clearFocus(force = true)
                                    onPage(OnboardingPage.RESTORE)
                                }
                            }
                        }
                        OnboardingPage.CHOICE -> {
                            Box(Modifier.testTag("OnboardingChoicePanel")) {
                                Column {
                                    PanelHeading(R.string.first_entry_title, panelTitleSize, enabled, ::backToWelcome)
                                    BubbleGroup {
                                        entryOptions.forEachIndexed { index, option ->
                                            if (index > 0) HorizontalDivider(color = colors.border)
                                            EntryRow(option.title, option.description, option.icon,
                                                actionModifier(option.title), enabled) {
                                                returnFocus = focusAfterKeyboardActivation(option.title)
                                                focusManager.clearFocus(force = true)
                                                onChoose(option.choice)
                                            }
                                        }
                                    }
                                    OnboardingLink(R.string.first_entry_skip, actionModifier(R.string.first_entry_skip).padding(top = 4.dp), enabled) {
                                        if (enabled) onSkip()
                                    }
                                }
                            }
                        }
                        OnboardingPage.RESTORE -> {
                            PanelHeading(R.string.first_entry_restore, panelTitleSize, enabled && !backup.busy) {
                                backup.back(::backToWelcome)
                            }
                            BubbleGroup {
                                if (backup.driveAvailable) {
                                    EntryRow(R.string.first_entry_drive, null, null, actionModifier(R.string.first_entry_drive),
                                        enabled && !backup.busy, backup.openDrive)
                                    HorizontalDivider(color = colors.border)
                                }
                                EntryRow(R.string.first_entry_file, null, null, actionModifier(R.string.first_entry_file),
                                    enabled && !backup.busy, backup.openFile)
                            }
                            if (backup.hasTransferError) {
                                Text(
                                    stringResource(R.string.backup_transfer_failed),
                                    Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.danger,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelHeading(@StringRes title: Int, titleSize: TextUnit, enabled: Boolean, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BubbleIconButton(onBack, enabled = enabled) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
        }
        Text(
            stringResource(title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = titleSize, lineHeight = titleSize * 1.12f, fontWeight = FontWeight.SemiBold, letterSpacing = (-.65).sp,
            ),
            color = bubbleColors().ink,
        )
    }
}

@Composable
private fun EntryRow(
    @StringRes title: Int,
    @StringRes description: Int?,
    icon: ImageVector?,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = bubbleColors()
    Row(
        modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp),
                tint = if (title == R.string.finance_add_expense) colors.outgoingOnPaper else colors.incomingOnPaper)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium.bubbleHeading(), color = colors.ink)
            if (description != null) {
                Text(stringResource(description), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.muted)
    }
}

@Composable
private fun OnboardingLink(@StringRes label: Int, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) {
        Text(stringResource(label), color = bubbleColors().action)
    }
}
