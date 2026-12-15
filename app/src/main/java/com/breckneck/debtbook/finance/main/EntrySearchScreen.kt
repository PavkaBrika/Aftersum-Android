package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.deptbook.domain.util.LedgerDate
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
    onEdit: (FinanceRow) -> Unit,
) {
    val state by vm.summary.collectAsState()
    val ledger by vm.ledger.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var chosenCurrency by rememberSaveable { mutableStateOf<String?>(null) }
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
    val currency = chosenCurrency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val days = currency?.let { matches?.byCurrency?.get(it) }.orEmpty()

    // Restoring a nonempty search should resume browsing, including on legacy IMEs.
    val window = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (query.isNotEmpty()) {
            snapshotFlow { window.isWindowFocused }.first { it }
            focus.clearFocus()
            keyboard?.hide()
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
                modifier = Modifier.padding(start = 16.dp),
                focusOnOpen = query.isEmpty(),
                onSearch = { typing = false },
            )
        }
    }
    val title: @Composable () -> Unit = {
        BubbleTopBar(stringResource(R.string.operation_search), onBack, hostInsets,
            subtitle = stringResource(R.string.operation_scope), action = {})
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
                    Box(Modifier.weight(1f).padding(top = hostInsets.calculateTopPadding(),
                        end = hostInsets.calculateEndPadding(layout) + 16.dp)) { field() }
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
                    BubbleOutlinedButton(vm::refresh) { Text(stringResource(R.string.history_retry)) }
                }
                term.isEmpty() -> Unit
                currency == null -> item {
                    Text(stringResource(R.string.operation_no_match), Modifier.padding(12.dp))
                }
                else -> {
                    if (currencies.size > 1) item("currencies") {
                        SearchCurrencies(currencies, currency) {
                            chosenCurrency = it
                            list.requestScrollToItem(0)
                        }
                    }
                    financeDays(days, today, showEntryType = true) {
                        focus.clearFocus()
                        vm.clearDeleteError()
                        selected = it.entry.id
                    }
                }
            }
        }
    }
    selected?.let { id ->
        val row = remember(matches, currency, id) {
            days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id } }
        }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.categoryWithArchiveLabel(), row.category.state, state.deleting, state.deleteFailed,
                onEdit = { selected = null; onEdit(row) },
                onDelete = { vm.delete(row.entry) },
                onDismiss = { selected = null; vm.clearDeleteError() })
        } else if (matches != null) LaunchedEffect(id) { selected = null }
    }
}

@Composable
private fun SearchCurrencies(currencies: List<String>, currency: String, select: (String) -> Unit) {
    val colors = bubbleColors()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val width = maxOf(maxWidth, 80.dp * currencies.size)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            BubbleDirectionTabs(currencies, currency, colors.action, true, select, Modifier.width(width)) { code, active ->
                Text(code, style = MaterialTheme.typography.titleSmall,
                    color = if (active) colors.onAction else colors.ink)
            }
        }
    }
}
