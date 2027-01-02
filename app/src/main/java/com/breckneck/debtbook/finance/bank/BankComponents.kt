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
/** One instance per host state. The screen owns the set across scroll, rotation and retries. */
internal class BankTracking(
    val host: BankHost,
    private val screen: String,
    private val shown: MutableList<String>,
) {
    // The selected direction is part of the sample. Count one control for both choices.
    private fun actionName(action: String) = when (action) {
        "rule_income", "rule_expense" -> "choose_direction"
        else -> action
    }

    fun impression(action: String?, available: Boolean) {
        if (!available || !host.active || (action != null && host.busy)) return
        if ("screen" !in shown) {
            shown.add("screen")
            host.analytics.bankEvent(screen)
        }
        if (action == null) return
        val name = actionName(action)
        if (name !in shown) {
            shown.add(name)
            host.analytics.bankEvent(screen, name)
        }
    }

    fun press(action: String, block: () -> Unit) {
        if (!host.active || host.busy) return
        // A tap can reach us before the first post-layout effect runs.
        // The navigation button does not participate in conditional impressions.
        impression(action.takeUnless { it == "back" }, available = true)
        host.analytics.bankEvent(screen, actionName(action), true)
        block()
    }
}
private val LocalTracking = staticCompositionLocalOf<BankTracking> { error("No bank page") }

@Composable
private fun Modifier.impression(action: String?, enabled: Boolean = true): Modifier {
    val page = LocalTracking.current
    var visible by remember { mutableStateOf(false) }
    val ready = enabled && visible && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(ready, page, action) { page.impression(action, ready) }
    return onGloballyPositioned {
        val bounds = it.boundsInWindow()
        visible = !bounds.isEmpty && bounds.height * bounds.width >= it.size.height * it.size.width * .5f
    }
}

@Composable
internal fun BankPage(title: String, screen: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val host = LocalBankHost.current
    val seen = rememberSaveable(screen) { arrayListOf<String>() }
    val page = remember(host, screen) { BankTracking(host, screen, seen) }
    val scroll = rememberLazyListState()
    LaunchedEffect(host.error) { if (host.error != 0) scroll.animateScrollToItem(0) }
    CompositionLocalProvider(LocalTracking provides page) {
        BubbleScaffold(host.insets, modifier = Modifier.impression(null), topBar = {
            BubbleTopBar(title, {
                if (host.busy) onBack() else page.press("back", onBack)
            }, host.insets)
        }, scrollBehindBarsWithIme = true) { padding ->
            Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("bank-list"), state = scroll, contentPadding = padding,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (host.error != 0) item { Text(stringResource(host.error), color = bubbleColors().danger) }
                    content()
                }
                if (host.busy) LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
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
