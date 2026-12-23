package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.navigation.LocalEntrySearchMotion
import com.breckneck.debtbook.finance.rememberFinanceTracking
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.debtbook.settings.SettingsChoiceRow
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val SEARCH_DELAY_MS = 300L

@Composable
internal fun EntrySearchScreen(
    vm: FinanceViewModel,
    hostInsets: PaddingValues,
    analytics: EntryAnalytics,
    active: Boolean,
    onBack: () -> Unit,
    onOpenForm: (FinanceRow, FinanceEntryAction) -> Unit,
) {
    val state by vm.summary.collectAsState()
    val ledger by vm.ledger.collectAsState()
    DisposableEffect(vm) { onDispose(vm::releaseSearch) }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var chosenCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    val tracking = rememberFinanceTracking(analytics, EntryScreen.FINANCE_SEARCH, active && !showFilter && selected == null)
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val term = query.trim()
    // Only typing waits. IME Search, restoring the screen and refreshing the ledger bypass the delay.
    var typing by remember { mutableStateOf(false) }
    if (typing) LaunchedEffect(term) {
        delay(SEARCH_DELAY_MS)
        typing = false
    }
    val snapshot = ledger
    val start = if (snapshot == null) null else key(snapshot) {
        val result by produceState<FinanceSearchStart?>(null) {
            value = withContext(Dispatchers.Default) { snapshot.start() }
        }
        result
    }
    val matches = if (typing || term.isEmpty() || snapshot == null) null else key(term, snapshot) {
        val result by produceState<FinanceSearchResults?>(null) {
            value = withContext(Dispatchers.Default) { snapshot.search(term) }
        }
        result
    }
    val currencies = matches?.currencies.orEmpty()
    val currency = chosenCurrency?.takeIf { it in currencies }
    val visibleCurrencies = currency?.let { listOf(it) } ?: currencies

    // Older Android versions may refocus the first editor when its value changes programmatically.
    // Keep it out of focus traversal for the update, then allow the next tap to edit again.
    val window = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    val owner = LocalLifecycleOwner.current
    var browsing by rememberSaveable { mutableStateOf(false) }
    var suppressAutoFocus by remember { mutableStateOf(query.isNotEmpty() || browsing) }
    LaunchedEffect(owner, suppressAutoFocus) {
        if (suppressAutoFocus) {
            snapshotFlow { window.isWindowFocused }.first { it }
            owner.withResumed {
                keyboard?.hide()
                suppressAutoFocus = false
            }
        }
    }

    fun update(value: String, immediate: Boolean = false) {
        val next = value.trim()
        if (next != query.trim()) {
            typing = next.isNotEmpty() && !immediate
            chosenCurrency = null
            list.requestScrollToItem(0)
        }
        query = value
    }

    fun open(row: FinanceRow, action: EntryAction) {
        if (selected != null || showFilter) return
        tracking.pressed(action)
        focus.clearFocus()
        browsing = true
        vm.clearDeleteError()
        selected = row.entry.id
    }
    val layout = LocalLayoutDirection.current
    val compact = with(LocalDensity.current) {
        window.containerSize.height.toDp() < 500.dp && window.containerSize.width.toDp() >= 600.dp
    }
    // A landscape IME can leave room for just one row below the bar.
    val tight = compact && with(LocalDensity.current) {
        (window.containerSize.height - WindowInsets.ime.getBottom(this)).toDp() < 240.dp
    }
    val count = if (matches != null && currencies.isNotEmpty()) matches.count(currency) else 0
    val countText = if (count > 0) pluralStringResource(R.plurals.operation_matches, count, count) else null
    val filter: @Composable () -> Unit = {
        if (currencies.size > 1) {
            BubbleOutlinedButton({
                focus.clearFocus()
                showFilter = true
            }) {
                Text(currency ?: stringResource(R.string.operation_all_currencies), color = bubbleColors().ink)
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).size(18.dp))
            }
        }
    }
    val colors = bubbleColors()
    val motion = LocalEntrySearchMotion.current?.progress
    val fadeContent = Modifier.graphicsLayer {
        alpha = motion?.let { searchContentAlpha(it.value) } ?: 1f
    }
    val pane = stringResource(R.string.operation_search)
    val words = start?.words.orEmpty()
    val showWords = words.isNotEmpty() && (term.isEmpty() || matches != null && currencies.isEmpty())
    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = Modifier.semantics { paneTitle = pane }.drawBehind {
            drawRect(colors.background, alpha = motion?.let { (it.value * 2.4f).coerceAtMost(1f) } ?: 1f)
        },
        containerColor = Color.Transparent,
        statusBarScrim = true,
        scrollBehindBarsWithIme = true,
        contentPadding = PaddingValues(start = 16.dp, top = if (tight) 0.dp else 6.dp, end = 16.dp, bottom = 6.dp),
        topBar = {
            Column(
                Modifier.padding(
                    start = hostInsets.calculateStartPadding(layout) + 16.dp,
                    end = hostInsets.calculateEndPadding(layout) + 16.dp,
                    top = hostInsets.calculateTopPadding() + if (compact) 4.dp else bubbleRootTitleTopPadding,
                ).then(tracking.visible()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val action = if (query.isEmpty()) EntryAction.CLOSE_SEARCH else EntryAction.CLEAR_SEARCH
                BubbleSearchField(
                    label = stringResource(R.string.operation_keyword),
                    expansion = motion,
                    menuOrigin = LocalEntrySearchMotion.current?.origin,
                    actionModifier = tracking.visible(action),
                    query = query,
                    suppressAutoFocus = suppressAutoFocus,
                    onQueryChange = {
                        browsing = false
                        update(it)
                    },
                    onSearch = { typing = false },
                    onClear = {
                        tracking.pressed(action)
                        browsing = false
                        update("")
                    },
                    onClose = {
                        tracking.pressed(action)
                        focus.clearFocus()
                        onBack()
                    },
                )
                Row(
                    fadeContent.padding(top = if (tight) 3.dp else 8.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.operation_scope),
                        Modifier.weight(1f, fill = false).background(colors.background, CircleShape).padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = colors.muted,
                    )
                    if (tight && countText != null) {
                        Text(countText, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                        filter()
                    }
                }
            }
        },
    ) { padding ->
        // A temporary one-item list would clamp the restored scroll position to the top.
        if (!state.failed && (if (term.isEmpty()) start == null else matches == null)) {
            if (!typing) BubbleListProgress(fadeContent.padding(padding))
            return@BubbleScaffold
        }
        val today = remember(snapshot) { LedgerDate.today() }
        LazyColumn(
            Modifier.fillMaxSize().consumeWindowInsets(padding).then(fadeContent),
            state = list, contentPadding = padding,
        ) {
            if (state.failed) {
                item { BubbleOutlinedButton(vm::refreshSearch) { Text(stringResource(R.string.history_retry)) } }
                return@LazyColumn
            }
            if (term.isNotEmpty() && currencies.isEmpty()) item("no-match") {
                Text(stringResource(R.string.operation_no_match), Modifier.animateItem().padding(12.dp))
            }
            if (showWords) item("words") {
                val modifier = Modifier.animateItem().padding(vertical = if (tight) 0.dp else 6.dp)
                    .then(tracking.visible(EntryAction.SELECT_SEARCH_WORD))
                SearchWords(words, modifier) { word ->
                    if (query.trim() != term) return@SearchWords
                    tracking.pressed(EntryAction.SELECT_SEARCH_WORD)
                    browsing = true
                    suppressAutoFocus = true
                    focus.clearFocus()
                    update(word, immediate = true)
                }
            }
            if (term.isEmpty() && start != null) {
                if (start.recent.isEmpty()) item("empty") {
                    Text(stringResource(R.string.operation_empty), Modifier.padding(12.dp), color = colors.muted)
                } else {
                    item("recent") {
                        BubbleSectionTitle(stringResource(R.string.operation_recent), Modifier.animateItem().padding(top = 8.dp))
                    }
                    financeDays(start.days, today, showDates = !tight, search = "",
                        entryModifier = { tracking.visible(EntryAction.OPEN_RECENT_ENTRY) },
                    ) { open(it, EntryAction.OPEN_RECENT_ENTRY) }
                }
            } else if (matches != null && currencies.isNotEmpty()) {
                if (!tight && countText != null) item("summary") {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(countText, Modifier.weight(1f).padding(vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                        filter()
                    }
                }
                visibleCurrencies.forEachIndexed { index, code ->
                    if (!tight && visibleCurrencies.size > 1) item("currency-$code", contentType = "currency") {
                        CurrencyHeading(code, Modifier.padding(top = if (index == 0) 8.dp else 20.dp))
                    }
                    financeDays(matches.byCurrency.getValue(code), today, showDates = !tight, search = term,
                        entryModifier = { tracking.visible(EntryAction.OPEN_SEARCH_RESULT) },
                    ) { open(it, EntryAction.OPEN_SEARCH_RESULT) }
                }
            }
        }
    }
    if (showFilter && matches != null && currencies.size > 1) {
        CurrencyFilterSheet(matches, currency, onDismiss = { showFilter = false }) { code ->
            if (code != currency) {
                chosenCurrency = code
                list.requestScrollToItem(0)
            }
        }
    }
    selected?.let { id ->
        val row = remember(start, matches, id) {
            if (term.isEmpty()) start?.recent?.find { it.entry.id == id }
            else matches?.byCurrency?.values?.firstNotNullOfOrNull { days ->
                days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id } }
            }
        }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.categoryWithArchiveLabel(), row.category.state, state.deleting, state.deleteFailed,
                onOpenForm = { action -> selected = null; onOpenForm(row, action) },
                onDelete = { vm.delete(row.entry, fromSearch = true) },
                onDismiss = { selected = null; vm.clearDeleteError() })
        } else if (matches != null || term.isEmpty() && start != null) LaunchedEffect(id) { selected = null }
    }
}

@Composable
private fun CurrencyHeading(code: String, modifier: Modifier = Modifier) {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val label = remember(code, locale) {
        val name = runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrNull()
        if (name.isNullOrBlank() || name == code) code else "$code · ${name.replaceFirstChar { it.titlecase(locale) }}"
    }
    Text(label, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.bubbleHeading(), color = bubbleColors().ink)
}

@Composable
private fun CurrencyFilterSheet(
    matches: FinanceSearchResults,
    currency: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    BubbleBottomSheet(onDismiss = onDismiss, scrollState = null) { enabled, close ->
        BubbleSheetLayout(
            header = { BubbleSheetHeader(stringResource(R.string.settings_currency), close, enabled = enabled, floating = LocalFullHeightSheet.current) },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                contentPadding = padding,
                userScrollEnabled = LocalFullHeightSheet.current,
            ) {
                val size = matches.currencies.size + 1
                items(size) { index ->
                    val code = if (index == 0) null else matches.currencies[index - 1]
                    BubbleGroupedRow(index, size) {
                        SettingsChoiceRow(
                            label = code?.let(::currencyLabel) ?: stringResource(R.string.operation_all_currencies),
                            selected = code == currency,
                            enabled = enabled,
                            trailingText = matches.count(code).toString(),
                        ) {
                            onSelect(code)
                            close()
                        }
                    }
                }
            }
        }
    }
}
