package com.breckneck.debtbook.finance.tools

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.LedgerScreen
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.planning.PlanHint
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSearchField
import com.breckneck.deptbook.domain.model.BookEntry
import com.breckneck.deptbook.domain.model.FinanceBook
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
internal class EntrySearchViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val categories: GetAllCategoriesWithFinances,
    private val deleteFinance: DeleteFinance,
) : LedgerViewModel<FinanceBook>(access) {
    override fun read(subscribed: Boolean) = FinanceBook(categories.execute())
    fun delete(entry: BookEntry) = change { deleteFinance.execute(entry.finance) }
}

@Composable
internal fun EntrySearchScreen(
    vm: EntrySearchViewModel,
    insets: PaddingValues,
    onBack: () -> Unit,
    edit: (BookEntry) -> Unit,
) {
    val state by vm.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable(state.revision) { mutableStateOf<Int?>(null) }
    val book = state.data
    val matches by produceState<List<BookEntry>?>(null, book, query) {
        val term = query
        value = null
        value = withContext(Dispatchers.Default) { book?.search(term) }
    }
    val focus = LocalFocusManager.current
    LedgerScreen(stringResource(R.string.operation_search), insets, onBack, state, vm::refresh) {
        item {
            BubbleGroup(Modifier.padding(bottom = 14.dp)) {
                BubbleSearchField(
                    stringResource(R.string.operation_keyword), query, { query = it },
                    onClearOrClose = { if (query.isEmpty()) onBack() else query = "" },
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
        }
        when {
            query.isBlank() -> item { PlanHint(stringResource(R.string.operation_scope)) }
            matches?.isEmpty() == true -> item { PlanHint(stringResource(R.string.operation_no_match)) }
            else -> bookEntries(matches.orEmpty()) {
                focus.clearFocus()
                vm.clearError()
                selected = it.finance.id
            }
        }
    }
    selected?.let { id ->
        book?.entries?.find { it.finance.id == id }?.let { entry ->
            BookEntrySheet(entry, state, edit, vm::delete) { selected = null }
        }
    }
}
