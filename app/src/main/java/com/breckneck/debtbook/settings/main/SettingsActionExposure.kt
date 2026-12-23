package com.breckneck.debtbook.settings.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.navigation.LocalRouteActive

@Composable
internal fun Modifier.settingsActionExposure(analytics: EntryAnalytics?, action: EntryAction, visit: Int = 0): Modifier {
    if (analytics == null) return this
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var visible by remember { mutableStateOf(false) }
    var sent by key(action, visit) { rememberSaveable { mutableStateOf(false) } }
    if (visible && !sent && LocalRouteActive.current && LocalWindowInfo.current.isWindowFocused &&
        lifecycle == Lifecycle.State.RESUMED
    ) SideEffect {
        sent = true
        analytics.actionShown(action)
    }
    return onVisibilityChanged(minFractionVisible = 0.5f) { visible = it }
}
