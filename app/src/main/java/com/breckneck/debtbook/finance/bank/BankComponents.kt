package com.breckneck.debtbook.finance.bank

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors

internal data class BankHost(
    val insets: PaddingValues, val analytics: EntryAnalytics, val active: Boolean, val busy: Boolean, val error: Int,
)
internal val LocalBankHost = staticCompositionLocalOf<BankHost> { error("No bank route") }
private class Tracking(val host: BankHost, val screen: String, val shown: MutableList<String>) {
    fun press(action: String, block: () -> Unit) {
        if (!host.active || host.busy) return
        host.analytics.bankEvent(screen, action, true)
        block()
    }
}
private val LocalTracking = staticCompositionLocalOf<Tracking> { error("No bank page") }

@Composable
private fun Modifier.impression(action: String?, enabled: Boolean = true): Modifier {
    val page = LocalTracking.current
    var visible by remember { mutableStateOf(false) }
    val ready = enabled && visible && page.host.active && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(ready, page, action) {
        if (ready) {
            if ("screen" !in page.shown) {
                page.shown.add("screen")
                page.host.analytics.bankEvent(page.screen)
            }
            if (action != null && action !in page.shown) {
                page.shown.add(action)
                page.host.analytics.bankEvent(page.screen, action)
            }
        }
    }
    return onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
}

@Composable
internal fun BankPage(title: String, screen: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val host = LocalBankHost.current
    val seen = rememberSaveable(screen) { arrayListOf<String>() }
    val page = remember(host, screen) { Tracking(host, screen, seen) }
    val scroll = rememberLazyListState()
    LaunchedEffect(host.error) { if (host.error != 0) scroll.animateScrollToItem(0) }
    CompositionLocalProvider(LocalTracking provides page) {
        BubbleScaffold(host.insets, modifier = Modifier.impression(null), topBar = {
            BubbleTopBar(title, {
                if (host.busy) onBack() else page.press("back", onBack)
            }, host.insets)
        }, scrollBehindBarsWithIme = true) { padding ->
            LazyColumn(Modifier.fillMaxSize().testTag("bank-list"), state = scroll, contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (host.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (host.error != 0) item { Text(stringResource(host.error), color = bubbleColors().danger) }
                content()
            }
        }
    }
}

@Composable
internal fun BankButton(text: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    val page = LocalTracking.current
    val allowed = enabled && !page.host.busy
    BubbleButton({ page.press(action, onClick) }, Modifier.fillMaxWidth().impression(action, allowed), enabled = allowed) {
        Text(text)
    }
}

@Composable
internal fun BankOption(
    title: String, action: String, subtitle: String = "", value: String = "",
    leading: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val page = LocalTracking.current
    val colors = bubbleColors()
    BubbleGroup {
        BubbleListRow(Modifier.impression(action, !page.host.busy)
            .clickable(enabled = !page.host.busy) { page.press(action, onClick) }
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            leading = leading,
            trailing = {
                if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.titleMedium, color = colors.ink)
                else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted)
            }
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.ink)
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}
