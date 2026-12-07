package com.breckneck.debtbook.core.onboarding

import android.os.Build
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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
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
import com.breckneck.debtbook.settings.synchronization.OnboardingBackupActions

internal const val FirstRunMotionDuration = 1100
internal val FirstRunMotionEasing = CubicBezierEasing(.36f, .15f, .24f, 1f)
internal val FirstRunSheetRadius = 26.dp

internal enum class FirstEntryChoice { EXPENSE, INCOME, DEBT, GOAL }

internal enum class OnboardingPage { WELCOME, CHOICE, RESTORE }

private data class EntryOption(
    val choice: FirstEntryChoice,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
)

private val entryOptions = listOf(
    EntryOption(FirstEntryChoice.EXPENSE, R.string.finance_add_expense, R.string.first_entry_expense_description, Icons.Outlined.CallMade),
    EntryOption(FirstEntryChoice.INCOME, R.string.finance_add_income, R.string.first_entry_income_description, Icons.Outlined.CallReceived),
    EntryOption(FirstEntryChoice.DEBT, R.string.first_entry_add_debt, R.string.first_entry_debt_description, Icons.Outlined.MenuBook),
    EntryOption(FirstEntryChoice.GOAL, R.string.goal_create, R.string.first_entry_goal_description, Icons.Outlined.Flag),
)

@Composable
internal fun OnboardingScreen(
    window: Window,
    insets: PaddingValues,
    page: OnboardingPage,
    animate: Boolean,
    resumed: Boolean,
    departure: () -> Float?,
    navigationMotion: FirstRunNavigationMotion,
    backup: OnboardingBackupActions,
    onPage: (OnboardingPage) -> Unit,
    onChoose: (FirstEntryChoice) -> Unit,
    onSkip: () -> Unit,
) {
    val colors = bubbleColors()
    // API 31+ masks the adaptive splash icon to a 192 dp circle. Older versions use launch_background.
    val launchCoverSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 192.dp else 72.dp
    val active = LocalRouteActive.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val focusManager = LocalFocusManager.current
    var playedArrival by rememberSaveable { mutableStateOf(false) }
    val playArrival = remember { animate && !playedArrival && page == OnboardingPage.WELCOME }
    var arrived by remember { mutableStateOf(!playArrival) }
    val launch = updateTransition(arrived, label = "Welcome launch")
    val mark by launch.animateFloat(
        transitionSpec = { tween(FirstRunMotionDuration, delayMillis = 132, easing = FirstRunMotionEasing) },
        label = "Launch mark",
    ) { if (it) 1f else 0f }
    val aura by launch.animateFloat(
        transitionSpec = { tween(FirstRunMotionDuration, delayMillis = 495, easing = FirstRunMotionEasing) },
        label = "Orbit arrival",
    ) { if (it) 1f else 0f }
    val lift by launch.animateFloat(
        transitionSpec = { tween(FirstRunMotionDuration, delayMillis = 1210, easing = FirstRunMotionEasing) },
        label = "Panel arrival",
    ) { if (it) 1f else 0f }
    LaunchedEffect(Unit) {
        playedArrival = true
        if (playArrival) withFrameNanos { arrived = true }
    }

    val scene = updateTransition(page, label = "First-run panel")
    val compact by scene.animateFloat(
        transitionSpec = {
            if (animate) tween(FirstRunMotionDuration, easing = FirstRunMotionEasing) else snap()
        },
        label = "Orbit shape",
    ) { if (it == OnboardingPage.WELCOME) 0f else 1f }
    val interactive = active && resumed && lift == 1f && !scene.isRunning && scene.currentState == page
    var returnFocus by rememberSaveable { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(interactive, returnFocus) {
        if (interactive && returnFocus != 0) {
            focus.requestFocus()
            returnFocus = 0
        }
    }
    fun backToWelcome() {
        if (!interactive) return
        focusManager.clearFocus(force = true)
        returnFocus = if (page == OnboardingPage.CHOICE) R.string.first_entry_start else R.string.first_entry_restore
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
    val reveal = departure()
    val choiceLayer = rememberGraphicsLayer()
    DisposableEffect(choiceLayer, navigationMotion) {
        onDispose { navigationMotion.forgetChoice(choiceLayer) }
    }
    val density = LocalDensity.current
    val statusHeight = with(density) { insets.calculateTopPadding().toPx() }
    val navigationHeight = with(density) { insets.calculateBottomPadding().toPx() }
    var panelHeight by remember { mutableIntStateOf(0) }
    var sheetTop by remember { mutableStateOf(Float.POSITIVE_INFINITY) }
    SideEffect {
        controller.isAppearanceLightStatusBars = lightStatus &&
            (mark < .5f || (!active && (reveal == null ||
                sheetTop * (1f - FirstRunMotionEasing.transform(reveal)) <= statusHeight)))
        controller.isAppearanceLightNavigationBars = lightNavigation &&
            (mark < .5f || panelHeight * lift >= navigationHeight || !active)
    }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(colors.hero)) {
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
            launchMarkSize = launchCoverSize * 1.5f,
            panelHeight = { panelHeight },
            lift = { lift },
            mark = { mark },
            aura = { aura },
            compact = { compact },
            shimmer = animate && active && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && aura > 0f,
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = (maxHeight - insets.calculateTopPadding() - headroom).coerceAtLeast(1.dp))
                .onSizeChanged { panelHeight = it.height }
                .onGloballyPositioned {
                    val top = it.boundsInRoot().top
                    sheetTop = top
                    if (active && page == OnboardingPage.CHOICE) navigationMotion.updateSheetTop(top)
                }
                .graphicsLayer { translationY = size.height * (1f - lift) }
                .clip(RoundedCornerShape(topStart = FirstRunSheetRadius, topEnd = FirstRunSheetRadius))
                .background(colors.background),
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
                val choiceCapture = if (shown == OnboardingPage.CHOICE) {
                    Modifier.onGloballyPositioned {
                        if (active) navigationMotion.choicePosition = it.positionInRoot()
                    }.drawWithContent {
                        if (departure() == null) {
                            choiceLayer.alpha = 1f
                            choiceLayer.record { this@drawWithContent.drawContent() }
                            navigationMotion.recordChoice(choiceLayer)
                            drawLayer(choiceLayer)
                        }
                    }
                } else {
                    Modifier
                }
                Column(
                    Modifier.fillMaxWidth().then(choiceCapture)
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
                                                focusManager.clearFocus(force = true)
                                                returnFocus = option.title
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
        if (mark < 1f) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = 1f - mark }
                    .background(colorResource(R.color.bubble_window_background)),
            ) {
                Image(
                    painterResource(R.drawable.aftersum_launcher_cover), null,
                    Modifier.align(Alignment.Center).size(launchCoverSize).clip(CircleShape).graphicsLayer {
                        scaleX = 1.5f
                        scaleY = 1.5f
                    },
                )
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
                tint = if (title == R.string.finance_add_expense) colors.danger else colors.action)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = colors.ink)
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
