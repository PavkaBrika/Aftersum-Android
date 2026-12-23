package com.breckneck.debtbook.core.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.LocalOwnersProvider
import androidx.navigation.createGraph
import com.breckneck.debtbook.core.onboarding.FirstRunMotionDuration
import com.breckneck.debtbook.core.ui.components.SearchExpansionDuration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun PreparedScreenHost(
    navController: NavHostController,
    startDestination: Any,
    animate: Boolean,
    firstRunMotion: FirstRunNavigationMotion,
    onCommittedBack: (NavBackStackEntry) -> Unit,
    tabBar: @Composable BoxScope.(NavBackStackEntry, MainTab) -> Unit,
    enterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    exitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    popEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    popExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    builder: NavGraphBuilder.() -> Unit,
) {
    val graph = remember(navController, startDestination, builder) {
        navController.createGraph(startDestination, builder = builder)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    navController.setViewModelStore(checkNotNull(LocalViewModelStoreOwner.current).viewModelStore)
    navController.graph = graph
    val navigator = navController.navigatorProvider.getNavigator(ScreenNavigator::class.java)
    DisposableEffect(navigator, lifecycleOwner) {
        navController.setLifecycleOwner(lifecycleOwner)
        onDispose(navigator::completeTransitions)
    }

    val stack by navigator.backStack.collectAsState()
    val visibleEntries by navController.visibleEntries.collectAsState()
    var preview by remember { mutableStateOf<BackPreview?>(null) }
    val entry = stack.lastOrNull() ?: return
    val state = remember { SeekableTransitionState(entry) }
    PredictiveBackHandler(enabled = stack.size > 1) { events ->
        val entries = navigator.backStack.value
        if (entries.size < 2) return@PredictiveBackHandler
        val gesture = BackPreview(entries.last(), entries[entries.lastIndex - 1])
        try {
            events.collect { event ->
                val openingPanel = state.currentState != gesture.from && firstRunMotion.usesPanel(gesture.to, gesture.from)
                if (animate && !openingPanel && navController.currentBackStackEntry == gesture.from) {
                    if (preview !== gesture) {
                        navigator.prepareForTransition(gesture.from)
                        navigator.prepareForTransition(gesture.to)
                        preview = gesture
                    }
                    gesture.progress = event.progress
                }
            }
            if (navController.currentBackStackEntry == gesture.from) {
                onCommittedBack(gesture.from)
                navController.popBackStack()
            }
        } finally {
            if (preview === gesture) preview = null
        }
    }

    val saveableState = rememberSaveableStateHolder()
    // A detail screen covers just one root list. Reuse its already composed visible rows on
    // return, including predictive back. Switching tabs still releases the previous list.
    val render: ScreenContent = remember(saveableState) {
        { screen, overlay ->
            screen.LocalOwnersProvider(saveableState) {
                (screen.destination as ScreenNavigator.Screen).content(screen, overlay)
            }
        }
    }
    val lists = remember(render) {
        listOf(MainTab.OVERVIEW, MainTab.FINANCES, MainTab.DEBTS, MainTab.GOALS).associateWith { movableContentOf(render) }
    }
    val gesture = preview?.takeIf { it.from == entry }
    val zIndices = remember { mutableMapOf<String, Float>() }
    val transition = rememberTransition(state, label = "Screen navigation")
    val searchOrigin = remember { mutableStateOf(Rect.Zero) }
    val searchProgress = transition.animateFloat(
        transitionSpec = {
            if (animate && isEntrySearchTransition(initialState, targetState)) tween(SearchExpansionDuration) else snap()
        },
        label = "Finance search expansion",
    ) { if (it.destination.isScreen<EntrySearch>()) 1f else 0f }
    val panelProgress = transition.animateFloat(
        transitionSpec = {
            if (animate && firstRunMotion.usesPanel(initialState, targetState)) {
                tween(FirstRunMotionDuration, easing = LinearEasing)
            } else {
                snap()
            }
        },
        label = "First-run panel expansion",
    ) { if (it.destination.isOnboardingRoot()) 0f else 1f }
    LaunchedEffect(entry, gesture, animate) {
        if (gesture != null && animate) {
            snapshotFlow { gesture.progress }.collect { state.seekTo(it, gesture.to) }
            return@LaunchedEffect
        }

        when {
            !animate -> state.snapTo(entry)
            state.currentState != entry -> {
                // Compose the destination at zero progress before starting the clock. Otherwise
                // a slow first layout can consume the whole animation. Keep a back preview's progress.
                if (state.targetState != entry) state.seekTo(0f, entry)
                state.animateTo(entry)
            }
            state.targetState != entry -> state.rewindPreview(transition.totalDurationNanos / 1_000_000)
        }
        if (navController.currentBackStackEntry == entry) {
            navigator.completeTransitions()
            firstRunMotion.onScreenSettled(entry)
            zIndices.keys.retainAll(setOf(entry.id))
        }
    }

    val from = state.currentState
    val to = state.targetState
    val movingPanel = animate && firstRunMotion.usesPanel(from, to)
    val movingSearch = animate && isEntrySearchTransition(from, to)
    val searchMotion = remember(movingSearch, searchProgress) {
        EntrySearchMotion(searchOrigin, searchProgress.takeIf { movingSearch })
    }
    val sharedTabBar = from.destination.mainTab() != null && to.destination.mainTab() != null
    // Keep one indicator across tab switches. For a stacked screen the panel belongs to the root layer.
    val tabEntry = if (sharedTabBar) {
        entry.takeIf { it.destination.mainTab() != null } ?: from
    } else {
        from.takeIf { it.destination.mainTab() != null } ?: to
    }
    val tab = tabEntry.destination.mainTab()
    val root = stack.first()
    // Restoring straight into a detail screen must not instantiate the list underneath it.
    val startedAtRoot = remember(root.id) { root == entry }
    // During a tab change the stack already contains the new root, but AnimatedContent can
    // still be showing the previous tab. Only a child screen can cover an existing list.
    val covered = root.takeIf {
        startedAtRoot && it.destination.mainTab() in lists &&
            from.destination.mainTab() == null && to.destination.mainTab() == null
    }
    Box(Modifier.fillMaxSize()) {
        transition.AnimatedContent(
            transitionSpec = {
                val panel = firstRunMotion.usesPanel(initialState, targetState)
                val pop = if (panel) targetState.destination.isOnboardingRoot() else gesture != null || navigator.isPop
                val fromZ = zIndices[initialState.id] ?: 0f
                val toZ = when {
                    initialState.id == targetState.id -> fromZ
                    pop -> fromZ - 1f
                    else -> fromZ + 1f
                }
                zIndices[targetState.id] = toZ
                val moving = animate && initialState in visibleEntries
                val sharedSurface = panel || isEntrySearchTransition(initialState, targetState)
                ContentTransform(
                    targetContentEnter = when {
                        !moving || sharedSurface -> EnterTransition.None
                        pop -> popEnterTransition()
                        else -> enterTransition()
                    },
                    initialContentExit = when {
                        !moving -> ExitTransition.None
                        sharedSurface -> ExitTransition.KeepUntilTransitionsFinished
                        pop -> popExitTransition()
                        else -> exitTransition()
                    },
                    targetContentZIndex = toZ,
                    sizeTransform = null,
                )
            },
            contentKey = { it.id },
        ) { screen ->
            if (screen.id != covered?.id && (screen in visibleEntries || screen == from || screen == to)) {
                val progress = panelProgress.takeIf { movingPanel && (screen == from || screen == to) }
                val guide = screen.destination.isOnboardingRoot()
                val modifier = if (progress != null && !guide) {
                    with(firstRunMotion) { Modifier.moveScreen(progress) }.blockDuringFirstRunReveal()
                } else {
                    Modifier
                }
                CompositionLocalProvider(
                    LocalRouteActive provides (screen == entry),
                    LocalEntrySearchMotion provides searchMotion,
                    LocalFirstRunPanelProgress provides progress.takeIf { guide },
                ) {
                    Box(Modifier.fillMaxSize().then(modifier)) {
                        val content = lists[screen.destination.mainTab()] ?: render
                        content(screen) {
                            if (!sharedTabBar && tab != null && screen == tabEntry) tabBar(screen, tab)
                        }
                    }
                }
            }
        }
        if (covered != null) {
            // Do not measure, place, draw or expose the covered list to accessibility.
            Layout(
                modifier = Modifier.clearAndSetSemantics {},
                content = {
                    CompositionLocalProvider(LocalRouteActive provides false) {
                        lists.getValue(checkNotNull(covered.destination.mainTab()))(covered) {}
                    }
                },
            ) { _, _ -> layout(0, 0) {} }
        }
        if (sharedTabBar && tab != null) tabBar(tabEntry, tab)
    }
}

private class BackPreview(val from: NavBackStackEntry, val to: NavBackStackEntry) {
    var progress by mutableFloatStateOf(0f)
}

private suspend fun SeekableTransitionState<NavBackStackEntry>.rewindPreview(durationMillis: Long) = coroutineScope {
    animate(fraction, 0f, animationSpec = tween((fraction * durationMillis).toInt())) { value, _ ->
        launch(start = CoroutineStart.UNDISPATCHED) { seekTo(value) }
    }
    snapTo(currentState)
}
