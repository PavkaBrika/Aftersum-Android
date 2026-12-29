package com.breckneck.debtbook.finance.details.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.details.FinanceDetailsViewModel
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.main.EmptyFinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodControls
import com.breckneck.debtbook.finance.main.FinancePeriodSheet
import com.breckneck.debtbook.finance.main.financeDays
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.*

@Composable
internal fun FinanceDetailsScreen(
    vm: FinanceDetailsViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    snackbar: SnackbarHostState,
    addEnabled: Boolean,
    onOpenForm: (Finance, FinanceEntryAction) -> Unit,
    add: () -> Unit,
) {
    val history by vm.history.collectAsState()
    val colors = bubbleColors()
    val title = history.category?.localizedName() ?: GetFinanceCategoryNameInLocalLanguage().execute(vm.name, vm.direction, LocalContext.current)
    val direction = stringResource(if (vm.direction == FinanceCategoryState.EXPENSE) R.string.expenses else R.string.revenues)
    val operations = history.operations
    val list = rememberLazyListState()
    fun select(period: FinancePeriod) {
        if (history.period != period) list.requestScrollToItem(0)
        vm.select(period)
    }
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var actionId by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = actionId?.let { id ->
        operations.days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id }?.entry }
    }
    // The history action shares the save button's position while the keyboard is closing.
    val canAdd = addEnabled && WindowInsets.ime.getBottom(LocalDensity.current) == 0

    BubbleScaffold(
        hostInsets = hostInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            val layout = LocalLayoutDirection.current
            Column {
                BubbleTopBar(title, onBack, hostInsets, subtitle = vm.currency)
                Box(Modifier.padding(
                    top = 16.dp,
                    start = hostInsets.calculateStartPadding(layout) + 16.dp,
                    end = hostInsets.calculateEndPadding(layout) + 16.dp,
                )) {
                    FinancePeriodControls(
                        history.period,
                        onStep = { select(history.period.shifted(it)) },
                        onSelectPeriod = { choosingPeriod = true },
                        onReset = ::select,
                    )
                }
            }
        },
        bottomAction = {
            if (history.canAddEntry) {
                BubbleButton(add, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), enabled = canAdd) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.finance_add_entry), Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = padding,
        ) {
            item("categorySummary") {
                val expense = vm.direction == FinanceCategoryState.EXPENSE
                val fill = if (expense) colors.outgoingContainer else colors.mint
                val ink = if (expense) colors.outgoingOnPaper else colors.onMint
                Column(Modifier.fillMaxWidth().background(fill, RoundedCornerShape(20.dp)).padding(16.dp)) {
                    Text(direction, color = ink)
                    val style = MaterialTheme.typography.displaySmall.bubbleAmount().copy(color = ink)
                    if (history.loading || history.loadFailed) {
                        Text("…", style = style)
                    } else {
                        AnimatedAmount(operations.total, operations.total.moneyLabel(vm.currency), style = style, singleLine = true)
                    }
                }
            }
            item {
                BubbleSectionTitle(stringResource(R.string.finance_entries), Modifier.padding(top = 16.dp, bottom = 8.dp)) {
                    if (!history.loading && !history.loadFailed) Text(operations.count.toString(), color = colors.muted)
                }
            }
            when {
                history.loadFailed -> item { BubbleOutlinedButton(vm::refresh) { Text(stringResource(R.string.history_retry)) } }
                history.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                operations.days.isEmpty() -> item { EmptyFinancePeriod() }
                else -> financeDays(operations.days, LedgerDate.today()) { actionId = it.entry.id }
            }
        }
    }
    if (choosingPeriod) {
        FinancePeriodSheet(history.period, onApply = {
            select(it)
            choosingPeriod = false
        }, onDismiss = { choosingPeriod = false })
    }
    if (selected != null) {
        FinanceEntrySheet(
            selected,
            title,
            vm.direction,
            deleting = history.deleting,
            deleteFailed = history.deleteFailed,
            onOpenForm = { action ->
                if (actionId == selected.id) {
                    actionId = null
                    onOpenForm(selected, action)
                }
            },
            onDelete = { vm.delete(selected) },
            onDismiss = { actionId = null },
        )
    }
}
