package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestinationBuilder
import androidx.navigation.NavOptions
import androidx.navigation.Navigator
import kotlin.reflect.KClass

internal typealias ScreenContent = @Composable (NavBackStackEntry, @Composable BoxScope.() -> Unit) -> Unit

// Keep the saved navigator name from Navigation Compose when restoring an existing stack.
@Navigator.Name("composable")
internal class ScreenNavigator : Navigator<ScreenNavigator.Screen>() {
    val backStack get() = state.backStack
    var isPop = false
        private set

    override fun createDestination() = Screen(this) { _, _ -> }

    override fun navigate(entries: List<NavBackStackEntry>, navOptions: NavOptions?, navigatorExtras: Extras?) {
        isPop = false
        entries.forEach(state::pushWithTransition)
    }

    override fun popBackStack(popUpTo: NavBackStackEntry, savedState: Boolean) {
        isPop = true
        state.popWithTransition(popUpTo, savedState)
    }

    fun prepareForTransition(entry: NavBackStackEntry) = state.prepareForTransition(entry)

    fun completeTransitions() = state.transitionsInProgress.value.forEach(state::markTransitionComplete)

    class Screen(
        navigator: ScreenNavigator,
        val routeType: KClass<*>? = null,
        val content: ScreenContent,
    ) : NavDestination(navigator)

    class Builder(
        private val screenNavigator: ScreenNavigator,
        private val routeType: KClass<*>,
        private val content: ScreenContent,
    ) : NavDestinationBuilder<Screen>(screenNavigator, routeType, emptyMap()) {
        override fun instantiateDestination() = Screen(screenNavigator, routeType, content)
    }
}

// Navigation resolves a serializer on each hasRoute<T>() call. The builder already knows
// the route class, so transitions can check it without reflection on the UI thread.
internal inline fun <reified T : Any> NavDestination.isScreen(): Boolean {
    val type = (this as? ScreenNavigator.Screen)?.routeType
    return if (type != null) type == T::class else hasRoute<T>()
}
