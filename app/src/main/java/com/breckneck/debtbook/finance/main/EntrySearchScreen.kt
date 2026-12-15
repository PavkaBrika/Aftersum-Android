package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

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
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val layout = LocalLayoutDirection.current
    val term = query.trim()
    val rows by key(term, ledger) {
        produceState<List<FinanceRow>?>(null) {
            val snapshot = ledger ?: return@produceState
            value = withContext(Dispatchers.Default) { snapshot.search(term) }
        }
    }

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
        query = value
        list.requestScrollToItem(0)
    }

    val compact = with(LocalDensity.current) { window.containerSize.height.toDp() < 500.dp }
    val field: @Composable () -> Unit = {
        BubbleSearchField(
            label = stringResource(R.string.operation_keyword),
            query = query,
            onQueryChange = ::update,
            onClearOrClose = { if (query.isEmpty()) onBack() else update("") },
            modifier = Modifier.padding(start = if (compact) 4.dp else 16.dp),
            focusOnOpen = query.isEmpty(),
        )
    }
    BubbleScaffold(
        hostInsets = hostInsets,
        statusBarScrim = true,
        scrollBehindBarsWithIme = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        topBar = {
            val title = stringResource(R.string.operation_search)
            if (compact) {
                BubbleTopBar(title, onBack, hostInsets, titleContent = field, action = {})
            } else {
                Column {
                    BubbleTopBar(title, onBack, hostInsets)
                    BubbleGroup(Modifier.padding(
                        start = hostInsets.calculateStartPadding(layout) + 16.dp,
                        end = hostInsets.calculateEndPadding(layout) + 16.dp,
                        top = 6.dp,
                    ), content = field)
                }
            }
        },
    ) { padding ->
        val matches = rows
        // A temporary one-item list would clamp the restored scroll position to the top.
        if (matches == null && term.isNotEmpty() && !state.failed) {
            LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
            return@BubbleScaffold
        }
        LazyColumn(Modifier.fillMaxSize().consumeWindowInsets(padding), state = list, contentPadding = padding) {
            if (!compact || term.isEmpty()) item("scope") {
                Text(stringResource(R.string.operation_scope), Modifier.padding(start = 4.dp, bottom = 12.dp),
                    color = bubbleColors().muted, style = MaterialTheme.typography.bodySmall)
            }
            when {
                state.failed -> item {
                    BubbleOutlinedButton(vm::refresh) { Text(stringResource(R.string.history_retry)) }
                }
                term.isEmpty() || matches == null -> Unit
                matches.isEmpty() -> item {
                    Text(stringResource(R.string.operation_no_match), Modifier.padding(12.dp))
                }
                else -> itemsIndexed(matches, key = { _, row -> row.entry.id }) { index, row ->
                    val expense = row.category.state == FinanceCategoryState.EXPENSE
                    val type = stringResource(if (expense) R.string.operation_expense else R.string.operation_income)
                    val details = "${regionalDate(row.day)} · $type · ${row.searchCategory()}"
                    BubbleGroupedRow(index, matches.size, Modifier.animateItem()) {
                        FinanceEntryRow(row, details) {
                            focus.clearFocus()
                            vm.clearDeleteError()
                            selected = row.entry.id
                        }
                    }
                }
            }
        }
    }
    selected?.let { id ->
        val row = remember(rows, id) { rows?.find { it.entry.id == id } }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.searchCategory(), row.category.state, state.deleting, state.deleteFailed,
                onEdit = { selected = null; onEdit(row) },
                onDelete = { vm.delete(row.entry) },
                onDismiss = { selected = null; vm.clearDeleteError() })
        } else if (rows != null) LaunchedEffect(id) { selected = null }
    }
}

@Composable
private fun FinanceRow.searchCategory(): String {
    val name = category.localizedName()
    return if (category.archived) "$name · ${stringResource(R.string.csv_archived_category)}" else name
}
