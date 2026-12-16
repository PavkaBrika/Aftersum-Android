package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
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
    val matches = if (typing || term.isEmpty() || snapshot == null) null else key(term, snapshot) {
        val result by produceState<FinanceSearchResults?>(null) {
            value = withContext(Dispatchers.Default) { snapshot.search(term) }
        }
        result
    }
    val currencies = matches?.currencies.orEmpty()
    val currency = chosenCurrency?.takeIf { it in currencies }
    val visibleCurrencies = currency?.let { listOf(it) } ?: currencies

    // Restoring a nonempty search should resume browsing, including on legacy IMEs.
    val window = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    val owner = LocalLifecycleOwner.current
    var restoring by remember { mutableStateOf(query.isNotEmpty()) }
    LaunchedEffect(owner) {
        if (restoring) {
            snapshotFlow { window.isWindowFocused }.first { it }
            owner.withResumed {
                keyboard?.hide()
                restoring = false
            }
        }
    }

    fun update(value: String) {
        val next = value.trim()
        if (next != query.trim()) {
            typing = next.isNotEmpty()
            chosenCurrency = null
            list.requestScrollToItem(0)
        }
        query = value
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
    val gutter = Modifier.padding(
        start = hostInsets.calculateStartPadding(layout) + 16.dp,
        end = hostInsets.calculateEndPadding(layout) + 16.dp,
    )
    val field: @Composable () -> Unit = {
        BubbleGroup {
            BubbleSearchField(
                label = stringResource(R.string.operation_keyword),
                query = query,
                onQueryChange = ::update,
                onClearOrClose = { if (query.isEmpty()) onBack() else update("") },
                // Legacy focus restoration can reopen the IME after the form closes.
                modifier = Modifier.padding(start = 16.dp).focusProperties { canFocus = !restoring },
                focusOnOpen = query.isEmpty(),
                onSearch = { typing = false },
            )
        }
    }
    val title: @Composable () -> Unit = {
        BubbleTopBar(stringResource(R.string.operation_search), onBack, hostInsets,
            subtitle = if (tight && countText != null) countText else stringResource(R.string.operation_scope),
            action = {})
    }
    BubbleScaffold(
        hostInsets = hostInsets,
        statusBarScrim = true,
        scrollBehindBarsWithIme = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        topBar = {
            if (compact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { title() }
                    Row(Modifier.weight(if (tight && currencies.size > 1) 1.5f else 1f)
                        .padding(top = hostInsets.calculateTopPadding(), end = hostInsets.calculateEndPadding(layout) + 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { field() }
                        if (tight) filter()
                    }
                }
            } else {
                Column {
                    title()
                    Box(gutter.padding(top = 6.dp)) { field() }
                }
            }
        },
    ) { padding ->
        if (typing) return@BubbleScaffold
        // A temporary one-item list would clamp the restored scroll position to the top.
        if (matches == null && term.isNotEmpty() && !state.failed) {
            LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
            return@BubbleScaffold
        }
        val today = remember(matches) { LedgerDate.today() }
        LazyColumn(Modifier.fillMaxSize().consumeWindowInsets(padding), state = list, contentPadding = padding) {
            when {
                state.failed -> item {
                    BubbleOutlinedButton(vm::refreshSearch) { Text(stringResource(R.string.history_retry)) }
                }
                term.isEmpty() -> Unit
                matches == null || currencies.isEmpty() -> item {
                    Text(stringResource(R.string.operation_no_match), Modifier.padding(12.dp))
                }
                else -> {
                    if (!tight && countText != null) item("summary") {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(countText, Modifier.weight(1f).padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium, color = bubbleColors().muted)
                            filter()
                        }
                    }
                    visibleCurrencies.forEachIndexed { index, code ->
                        if (!tight && visibleCurrencies.size > 1) item("currency-$code", contentType = "currency") {
                            CurrencyHeading(code, Modifier.padding(top = if (index == 0) 8.dp else 20.dp))
                        }
                        financeDays(matches.byCurrency.getValue(code), today, showDates = !tight, showEntryType = true) {
                            focus.clearFocus()
                            vm.clearDeleteError()
                            selected = it.entry.id
                        }
                    }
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
        val row = remember(matches, id) {
            matches?.byCurrency?.values?.firstNotNullOfOrNull { days ->
                days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id } }
            }
        }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.categoryWithArchiveLabel(), row.category.state, state.deleting, state.deleteFailed,
                onOpenForm = { action -> selected = null; onOpenForm(row, action) },
                onDelete = { vm.delete(row.entry, fromSearch = true) },
                onDismiss = { selected = null; vm.clearDeleteError() })
        } else if (matches != null) LaunchedEffect(id) { selected = null }
    }
}

@Composable
private fun CurrencyHeading(code: String, modifier: Modifier = Modifier) {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val label = remember(code, locale) {
        val name = runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrNull()
        if (name.isNullOrBlank() || name == code) code else "$code · ${name.replaceFirstChar { it.titlecase(locale) }}"
    }
    Text(label, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold, color = bubbleColors().ink)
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
