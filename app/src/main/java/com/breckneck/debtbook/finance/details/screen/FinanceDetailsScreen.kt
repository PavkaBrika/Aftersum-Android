package com.breckneck.debtbook.finance.details.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.details.FinanceDetailsViewModel
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.EmptyFinancePeriod
import com.breckneck.debtbook.finance.main.FinancePeriodControls
import com.breckneck.debtbook.finance.main.FinancePeriodSheet
import com.breckneck.debtbook.finance.main.financeDays
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.*

@Composable
internal fun FinanceDetailsScreen(
    vm: FinanceDetailsViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    addEnabled: Boolean,
    edit: (Finance) -> Unit,
    add: () -> Unit,
) {
    val history by vm.history.collectAsState()
    val colors = bubbleColors()
    val title = GetFinanceCategoryNameInLocalLanguage().execute(vm.name, vm.direction, LocalContext.current)
    val direction = stringResource(if (vm.direction == FinanceCategoryState.EXPENSE) R.string.expenses else R.string.revenues)
    val operations = history.operations
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var actionId by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = actionId?.let { id ->
        operations.days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id }?.entry }
    }
    // The history action shares the save button's position while the keyboard is closing.
    val canAdd = addEnabled && WindowInsets.ime.getBottom(LocalDensity.current) == 0

    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = {
            val layout = LocalLayoutDirection.current
            Column {
                BubbleTopBar(title, onBack, hostInsets)
                Box(Modifier.padding(
                    start = hostInsets.calculateStartPadding(layout) + 16.dp,
                    end = hostInsets.calculateEndPadding(layout) + 16.dp,
                )) {
                    if (history.allTime) {
                        BubbleOutlinedButton({ choosingPeriod = true }, Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.finance_all_time, vm.currency), Modifier.padding(start = 8.dp))
                        }
                    } else {
                        FinancePeriodControls(
                            history.period,
                            onStep = { vm.select(history.period.shifted(it)) },
                            onSelectPeriod = { choosingPeriod = true },
                            onReset = vm::select,
                            currency = vm.currency,
                        )
                    }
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
            state = key(history.period, history.allTime) { rememberLazyListState() },
            contentPadding = padding,
        ) {
            item {
                Column(
                    Modifier.fillMaxWidth().background(colors.mint, RoundedCornerShape(26.dp))
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                ) {
                    FlowRow(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(direction, Modifier.align(Alignment.CenterVertically), color = colors.onMint)
                        if (!history.allTime) {
                            AssistChip(
                                onClick = { vm.select(null) },
                                label = { Text(stringResource(R.string.finance_history)) },
                                leadingIcon = { Icon(Icons.Outlined.History, null, Modifier.size(16.dp)) },
                                shape = RoundedCornerShape(24.dp),
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = colors.onMint, leadingIconContentColor = colors.onMint,
                                ),
                                border = BorderStroke(1.dp, colors.onMint.copy(alpha = .3f)),
                            )
                        }
                    }
                    Text(
                        if (history.loading || history.loadFailed) "…" else operations.total.financeMoney(vm.currency),
                        color = colors.onMint, style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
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
                operations.days.isEmpty() && history.allTime -> item {
                    val message = if (vm.direction == FinanceCategoryState.EXPENSE) R.string.there_are_no_expenses_yet
                        else R.string.there_are_no_incomes_yet
                    Text(stringResource(message), color = colors.muted)
                }
                operations.days.isEmpty() -> item { EmptyFinancePeriod() }
                else -> financeDays(operations.days, LedgerDate.today()) { actionId = it.entry.id }
            }
        }
    }
    if (choosingPeriod) {
        FinancePeriodSheet(history.period, onApply = {
            vm.select(it)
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
            onEdit = {
                if (actionId == selected.id) {
                    actionId = null
                    edit(selected)
                }
            },
            onDelete = { vm.delete(selected) },
            onDismiss = { actionId = null },
        )
    }
}
