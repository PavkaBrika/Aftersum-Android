package com.breckneck.debtbook.core.navigation

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.breckneck.debtbook.R
import com.breckneck.debtbook.overview.Action
import com.breckneck.debtbook.overview.OverviewRange
import com.breckneck.debtbook.overview.OverviewAnalytics
import com.breckneck.debtbook.overview.Placement
import com.breckneck.debtbook.overview.SurfaceName
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.BannerPlacement
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.MainViewModel
import com.breckneck.debtbook.core.notice.EmergencyNoticeDialog
import com.breckneck.debtbook.core.notice.EmergencyNoticeViewModel
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.BubbleBottomBar
import com.breckneck.debtbook.core.ui.components.BubbleNoticeCard
import com.breckneck.debtbook.core.ui.components.LocalHostedTabBarHeight
import com.breckneck.debtbook.core.ui.components.bubbleAddFabSize
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.main.DebtViewModel
import com.breckneck.debtbook.debt.main.debtDestinations
import com.breckneck.debtbook.settings.rating.AppRatingSheet
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

internal val LocalShowSnackbar = staticCompositionLocalOf<(String) -> Unit> { {} }
internal val LocalSnackbarVisible = compositionLocalOf { false }

@Composable
internal fun DebtBookHost(
    activity: MainActivity,
    main: MainViewModel,
    launchTab: MainTab?,
    preferences: SharedPreferences,
    emergencyNotice: EmergencyNoticeViewModel,
    startOnboarding: Boolean,
) {
    val navigator = remember { ScreenNavigator() }
    val nav = rememberNavController(navigator)
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val animate = activity.screenAnimationsEnabled()
    val currentEntry by nav.currentBackStackEntryAsState()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        // A backported IME animation can leave its last frame on the next screen.
        // Redispatch the actual window insets once the destination has resumed.
        val view = LocalView.current
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        currentEntry?.let { entry ->
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME, entry) {
                if (ime.getBottom(density) > 0) view.requestApplyInsets()
            }
        }
    }
    val firstRunMotion = remember { FirstRunNavigationMotion() }
    val bannerHidden = firstRunMotion.isFinishingSkip ||
        (currentEntry?.let { it.destination.hidesBanner() || nav.onboardingRoot() != null } ?: startOnboarding)
    val startDestination: Any = if (startOnboarding) OnboardingWelcome else launchTab?.route ?: Finances

    LaunchedEffect(bannerHidden) {
        if (!bannerHidden) activity.updateBannerPlacement()
    }

    LaunchedEffect(nav) {
        activity.onGraphReady(nav)
        // A restored task or reminder entry can set up the graph without a launcher tab visit.
        var previous = nav.currentDestination
        nav.currentBackStackEntryFlow.drop(if (launchTab == null) 1 else 0).collect { entry ->
            // Closing a review is a natural break. Entering a detail or an editor isn't.
            val finishedReview = previous?.let {
                it.isScreen<DebtPerson>() || it.isScreen<FinanceAnalytics>() ||
                    it.isScreen<FinanceHistory>() || it.isScreen<GoalDetails>()
            } == true
            previous = entry.destination
            if (finishedReview && entry.destination.mainTab()?.persisted == true) {
                activity.onRecordReviewFinished(entry)
            }
            entry.destination.mainTab()?.takeIf { it.persisted }?.let { selected ->
                preferences.edit { putString(MainActivity.LAST_TAB, selected.key) }
            }
        }
    }

    DebtBookTheme(darkTheme = activity.darkTheme) {
        // The hint belongs to this session, including restored tabs and editors.
        val financeVisit = rememberSaveable { java.util.UUID.randomUUID().toString() }
        // Only an explicit multi-day feed selection may replace the chart range.
        var pendingRange by rememberSaveable { mutableStateOf<OverviewRange?>(null) }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val showSnackbar: (String) -> Unit = { message ->
            scope.launch { snackbar.showSnackbar(message) }
        }
        var tabPixels by remember { mutableIntStateOf(0) }
        val tabHeight = with(LocalDensity.current) { tabPixels.toDp() }
        val placement by activity.bannerPlacement.collectAsStateWithLifecycle()
        val promoPreview = if (BuildConfig.DEBUG) {
            val enabled by (activity.application as App)
                .debugAdRemovalBannerEnabled.collectAsStateWithLifecycle()
            enabled
        } else false
        // Reserve the slot before the navigation transition finishes. Otherwise the SDK
        // may count a banner on the destination underneath its fullscreen activity.
        val banner = when {
            activity.fullscreenReserved -> BannerPlacement.Hidden
            promoPreview -> BannerPlacement.Promotion
            else -> placement
        }
        val screenBanner = remember(currentEntry, banner, bannerHidden, activity) {
            if (!banner.hasInlineAd || bannerHidden) null
            else currentEntry?.destination?.adScreen()?.takeIf(InlinePlacement::supports)
                ?.let { ScreenBanner(activity, it) }
        }
        DebtBookLayout(banner = { onSize ->
            MainBannerSlot(activity, bannerHidden, banner, promoPreview, onSize)
        }) { padding, bannerHeight ->
            val insets by rememberUpdatedState(padding)
            CompositionLocalProvider(
                LocalScreenBanner provides screenBanner,
                LocalHostedTabBarHeight provides tabHeight,
                LocalShowSnackbar provides showSnackbar,
                LocalSnackbarVisible provides (snackbar.currentSnackbarData != null),
            ) {
                PreparedScreenHost(
                    navController = nav,
                    startDestination = startDestination,
                    animate = animate,
                    firstRunMotion = firstRunMotion,
                    onCommittedBack = { activity.onAdRemovalBack(it) },
                    tabBar = { entry, tab ->
                        val searching = tab == MainTab.DEBTS &&
                            hiltViewModel<DebtViewModel>(entry).isSearching.observeAsState(false).value
                        if (!searching) {
                            HostedTabBar(tab, bannerHeight, onSize = { tabPixels = it }) { selected ->
                                if (nav.currentBackStackEntry != entry) return@HostedTabBar
                                if (selected == MainTab.OVERVIEW && tab != selected) {
                                    OverviewAnalytics(SurfaceName.OVERVIEW).press(Action.OPEN_OVERVIEW, Placement.BOTTOM_BAR)
                                }
                                if (nav.selectTab(selected)) {
                                    nav.currentBackStackEntry?.let(activity::onUserNavigation)
                                }
                            }
                        }
                    },
                    enterTransition = {
                        when {
                            isAdRemovalHandoff(initialState.destination, targetState.destination) -> EnterTransition.None
                            targetState.destination.isScreen<RemoveAdsPaywall>() ->
                                slideInVertically(tween(300, easing = LinearOutSlowInEasing)) { it }
                            isTabTransition(initialState.destination, targetState.destination) -> fadeIn(tween(220, easing = LinearOutSlowInEasing))
                            else -> slideInHorizontally(tween(280)) { forward * it * 3 / 10 } + fadeIn(tween(280))
                        }
                    },
                    exitTransition = {
                        when {
                            isAdRemovalHandoff(initialState.destination, targetState.destination) -> ExitTransition.None
                            targetState.destination.isScreen<RemoveAdsPaywall>() ->
                                ExitTransition.KeepUntilTransitionsFinished
                            isTabTransition(initialState.destination, targetState.destination) -> fadeOut(tween(220, easing = FastOutLinearInEasing))
                            else -> fadeOut(tween(280), targetAlpha = .65f)
                        }
                    },
                    popEnterTransition = {
                        when {
                            initialState.destination.isScreen<RemoveAdsPaywall>() -> EnterTransition.None
                            isTabTransition(initialState.destination, targetState.destination) -> fadeIn(tween(220, easing = LinearOutSlowInEasing))
                            else -> fadeIn(tween(280), initialAlpha = .65f)
                        }
                    },
                    popExitTransition = {
                        when {
                            initialState.destination.isScreen<RemoveAdsPaywall>() ->
                                slideOutVertically(tween(220, easing = FastOutLinearInEasing)) { it }
                            isTabTransition(initialState.destination, targetState.destination) -> fadeOut(tween(220, easing = FastOutLinearInEasing))
                            else -> slideOutHorizontally(tween(280)) { forward * it } + fadeOut(tween(110, delayMillis = 170))
                        }
                    },
                ) {
                    val screenInsets = @Composable { insets }
                    onboardingDestinations(nav, screenInsets, activity, animate, firstRunMotion)
                    overviewDestination(nav, screenInsets, activity) { pendingRange.also { pendingRange = null } }
                    debtDestinations(nav, screenInsets, activity)
                    financeDestinations(nav, screenInsets, activity, visit = financeVisit) { pendingRange = it }
                    goalDestinations(nav, screenInsets, activity)
                    settingsDestinations(nav, screenInsets, activity, main)
                    currencyDestination(nav, screenInsets)
                }
            }
            val controls = when (currentEntry?.destination.mainTab()) {
                null -> bubbleAddFabSize // Leave the bottom action accessible in editors.
                MainTab.SETTINGS, MainTab.OVERVIEW -> tabHeight
                else -> tabHeight + bubbleAddFabSize + 16.dp
            }
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.ime))
                    .padding(bottom = bannerHeight + controls),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(18.dp),
                    containerColor = bubbleColors().ink,
                    contentColor = bubbleColors().paper,
                )
            }
        }

        val lifecycleState by activity.lifecycle.currentStateAsState()
        val notice = emergencyNotice.current?.takeIf { it.isCurrent() }
        val rating = main.appRating
        val automaticRatingDue by main.automaticRatingDue.collectAsStateWithLifecycle(initialValue = false)
        val canShowDialog = lifecycleState == Lifecycle.State.RESUMED && activity.canAccessApp()
        val entryState = currentEntry?.lifecycle?.currentStateAsState()?.value
        val entryReady = entryState == Lifecycle.State.RESUMED && currentEntry?.destination.isRecordScreen()
        val canShowAutomaticRating = canShowDialog && entryReady && LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(automaticRatingDue, canShowAutomaticRating, notice, rating) {
            if (automaticRatingDue && canShowAutomaticRating && notice == null && rating == null) {
                main.showAppRating(fromSettings = false)
            }
        }
        if (notice != null && canShowDialog) {
            EmergencyNoticeDialog(notice) { emergencyNotice.dismiss(notice.id) }
        } else if (rating != null && canShowDialog) {
            AppRatingSheet(
                state = rating,
                onSelect = {
                    activity.startTickVibration()
                    main.selectAppRating(it)
                },
                onReviewChange = main::updateAppReview,
                onContinue = activity::continueAppRating,
                onBackToRating = main::returnToAppRating,
                onDismiss = main::closeAppRating,
            )
        }
    }
}

private fun NavDestination?.hidesBanner(): Boolean = this?.run {
    isScreen<RemoveAdsPaywall>() || isScreen<RemoveAds>() ||
        isOnboardingRoot() || isScreen<OnboardingExample>()
} == true

internal fun NavDestination?.allowsInterstitial() =
    isRecordScreen() || mainTab() != null || this?.isScreen<Appearance>() == true

internal fun NavDestination?.isRecordScreen() = this?.run {
    isScreen<Debts>() || isScreen<DebtPerson>() ||
        isScreen<Finances>() || isScreen<FinanceHistory>() ||
        isScreen<Goals>() || isScreen<GoalDetails>()
} == true

@Composable
private fun DebtBookLayout(
    banner: @Composable ((Int) -> Unit) -> Unit,
    content: @Composable BoxScope.(PaddingValues, Dp) -> Unit,
) {
    val density = LocalDensity.current
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val direction = LocalLayoutDirection.current
    val safePadding = safe.asPaddingValues()
    val ime = WindowInsets.ime
    val bottom = safe.only(WindowInsetsSides.Bottom).union(ime)
    var bannerPixels by remember { mutableIntStateOf(0) }
    val bannerHeight = with(density) { bannerPixels.toDp() }
    val contentPadding = PaddingValues.Absolute(
        left = safePadding.calculateLeftPadding(direction),
        top = safePadding.calculateTopPadding(),
        right = safePadding.calculateRightPadding(direction),
        bottom = bannerHeight +
            if (ime.getBottom(density) > WindowInsets.navigationBars.getBottom(density)) 0.dp
            else safePadding.calculateBottomPadding(),
    )
    Box(Modifier.fillMaxSize().background(bubbleColors().background)) {
        content(contentPadding, bannerHeight)
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(bottom),
        ) {
            banner { bannerPixels = it }
        }
    }
}

@Composable
private fun BoxScope.HostedTabBar(
    tab: MainTab,
    bannerHeight: Dp,
    onSize: (Int) -> Unit,
    onTab: (MainTab) -> Unit,
) {
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(bottom = bannerHeight),
    ) {
        BubbleBottomBar(tab, onTab, Modifier.onSizeChanged { onSize(it.height) })
    }
}

internal fun NavDestination.adScreen(): AdScreen = when {
    isScreen<Overview>() -> AdScreen.Overview
    isScreen<Debts>() -> AdScreen.Debts
    isScreen<DebtPerson>() -> AdScreen.Person
    isScreen<Finances>() -> AdScreen.Finances
    isScreen<FinanceAnalytics>() -> AdScreen.Analytics
    isScreen<FinanceComparison>() -> AdScreen.Comparison
    isScreen<FinanceLimits>() -> AdScreen.Limits
    isScreen<FinanceHistory>() -> AdScreen.History
    isScreen<Goals>() -> AdScreen.Goals
    isScreen<GoalDetails>() -> AdScreen.Goal
    isScreen<Settings>() -> AdScreen.Settings
    isScreen<Appearance>() -> AdScreen.Appearance
    isScreen<Language>() -> AdScreen.Language
    else -> AdScreen.Other
}

internal fun NavDestination?.mainTab(): MainTab? = when {
    this == null -> null
    isScreen<Overview>() -> MainTab.OVERVIEW
    isScreen<Debts>() -> MainTab.DEBTS
    isScreen<Finances>() -> MainTab.FINANCES
    isScreen<Goals>() -> MainTab.GOALS
    isScreen<Settings>() -> MainTab.SETTINGS
    else -> null
}

private fun isAdRemovalHandoff(from: NavDestination, to: NavDestination) =
    from.isScreen<RemoveAdsPaywall>() && to.isScreen<RemoveAds>()

private fun isTabTransition(from: NavDestination, to: NavDestination) =
    from.mainTab() != null && to.mainTab() != null

internal fun NavHostController.selectTab(tab: MainTab): Boolean {
    if (currentDestination.mainTab() == tab) return false

    val root = navigatorProvider.getNavigator(ScreenNavigator::class.java).backStack.value.first()
    if (root.destination.isOnboardingRoot()) {
        finishOnboarding(tab)
        return true
    }
    navigate(tab.route) {
        restoreState = true
        popUpTo(root.destination.id) {
            inclusive = true
            saveState = true
        }
    }
    // Restoring a tab also restores its impressions. Selecting it again starts a new visit.
    val visitKey = when (tab) {
        MainTab.OVERVIEW -> OVERVIEW_VISIT
        MainTab.DEBTS -> DEBTS_TAB_VISIT
        MainTab.FINANCES -> FINANCE_TAB_VISIT
        MainTab.SETTINGS -> SETTINGS_TAB_VISIT
        else -> null
    }
    if (visitKey != null) currentBackStackEntry?.savedStateHandle?.let { state ->
        state[visitKey] = (state.get<Int>(visitKey) ?: 0) + 1
    }
    return true
}

private fun NavGraphBuilder.currencyDestination(nav: NavHostController, insets: @Composable () -> PaddingValues) {
    destination<Currencies>(nav) {
        val route = entry.toRoute<Currencies>()
        com.breckneck.debtbook.core.currency.CurrencyPickerScreen(
            title = stringResource(R.string.select_currency),
            selectedCode = route.selected,
            availableCodes = route.available,
            notice = if (route.editingGoal) {
                {
                    BubbleNoticeCard(
                        title = stringResource(R.string.goal_currency_picker_title),
                        description = stringResource(R.string.goal_currency_picker_notice),
                    )
                }
            } else null,
            hostInsets = insets(),
            onBack = ::back,
            onCurrencySelected = { returnResult(CURRENCY_RESULT, it) },
        )
    }
}

@Preview
@Composable
private fun DebtBookLayoutPreview() {
    DebtBookTheme {
        DebtBookLayout(banner = {}) { _, bannerHeight ->
            HostedTabBar(MainTab.DEBTS, bannerHeight, {}, {})
        }
    }
}
