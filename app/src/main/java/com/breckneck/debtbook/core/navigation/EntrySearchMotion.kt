package com.breckneck.debtbook.core.navigation

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.navigation.NavBackStackEntry

// Both ends share the measured pill and the host's clock, including a cancelled back gesture.
internal class EntrySearchMotion(val origin: MutableState<Rect>, val progress: State<Float>?)

internal val LocalEntrySearchMotion = compositionLocalOf<EntrySearchMotion?> { null }

internal fun isEntrySearchTransition(from: NavBackStackEntry, to: NavBackStackEntry) =
    (from.destination.isScreen<Finances>() && to.destination.isScreen<EntrySearch>()) ||
        (from.destination.isScreen<EntrySearch>() && to.destination.isScreen<Finances>())
