package com.breckneck.debtbook.finance.main

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.onboarding.FirstAddTip
import com.breckneck.debtbook.core.onboarding.FirstEntryHint
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.launch

private val filters = listOf(null) + financeDirections

// Pager may retain an adjacent list after a swipe. Expose only the visible actions.
internal fun Modifier.activeFinancePage(active: Boolean): Modifier =
    if (active) this else clearAndSetSemantics {}

@Composable
internal fun FinanceScreen(
    vm: FinanceViewModel,
    hostInsets: PaddingValues,
    onAdd: (FinanceCategoryState, String, String) -> Unit,
    onEdit: (FinanceRow) -> Unit,
    onAnalytics: (FinanceCategoryState) -> Unit,
    onCurrencyClick: (String, List<String>) -> Unit,
    onImportCsv: () -> Unit,
    claimAddTip: () -> Boolean,
    showingReminder: Boolean,
    reminderOffer: @Composable (suspend () -> Unit) -> Unit,
) {
    val state by vm.summary.collectAsState()
    val colors = bubbleColors()
    val today = LedgerDate.today()
    val window = LocalWindowInfo.current.containerSize
    val compact = with(LocalDensity.current) { window.height.toDp() < 680.dp || fontScale >= 1.3f }
    val wide = with(LocalDensity.current) { window.height.toDp() < 550.dp && window.width.toDp() >= 680.dp }
    // SavedStateHandle owns the filter. Restoring the pager separately can replace
    // the direction returned by the form with the page that opened it.
    val version = state.resultVersion
    val pager = remember(version) {
        PagerState(currentPage = filters.indexOf(state.direction)) { filters.size }
    }
    val scope = rememberCoroutineScope()
    val selected = filters[pager.targetPage]
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var choosingType by rememberSaveable { mutableStateOf(false) }
    var actionId by rememberSaveable { mutableStateOf<Int?>(null) }
    val empty = !state.hasEntries && state.hasTotals && !state.failed
    val layout = LocalLayoutDirection.current
    fun add(type: FinanceCategoryState) {
        onAdd(type, state.period.entryDay(today), if (state.hasEntries) state.currency else vm.defaultCurrency())
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { vm.setDirection(filters[it], version) }
    }
    val overview: @Composable () -> Unit = {
        FinanceOverview(state, { onCurrencyClick(state.currency, state.availableCurrencies) }, true)
    }
    val periodAndFilters: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FinancePeriodControls(
                state.period, BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border),
                { vm.stepPeriod(-1) }, { vm.stepPeriod(1) }, { choosingPeriod = true },
                if (state.period.isCurrent(today)) null else ({ vm.setPeriod(state.period.atToday(today)) }),
                compact = compact || showingReminder,
            )
            val active = selected?.let { financeOverviewTabColors(it) } ?: ButtonDefaults.buttonColors(
                containerColor = colors.action, contentColor = colors.onAction,
            )
            BubbleDirectionTabs(filters, selected, active.containerColor, true, { filter ->
                scope.launch { pager.animateScrollToPage(filters.indexOf(filter)) }
            }) { filter, checked ->
                val label = when (filter) {
                    null -> R.string.finance_all
                    FinanceCategoryState.EXPENSE -> R.string.expenses
                    FinanceCategoryState.INCOME -> R.string.revenues
                }
                Text(stringResource(label), color = if (checked) active.contentColor else colors.ink,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    val controls: @Composable () -> Unit = {
        val showOverview = state.hasEntries && state.hasTotals
        if (wide && showOverview) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { overview() }
                Box(Modifier.weight(1f)) { periodAndFilters() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showOverview) overview()
                periodAndFilters()
            }
        }
    }
    BubbleScaffold(
        hostInsets = hostInsets,
        // The feed has no text input. Older devices may retain the currency search IME
        // inset after the picker closes. Sheets own their keyboard insets.
        modifier = Modifier.consumeWindowInsets(WindowInsets.ime),
        scrollBehindBarsWithIme = true,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp, top = if (compact) bubbleRootBalanceSpacing else 0.dp),
        topBar = {
            Column(Modifier.background(Brush.verticalGradient(listOf(colors.background, colors.background.copy(alpha = .94f))))) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(
                            start = hostInsets.calculateStartPadding(layout) + 16.dp,
                            end = hostInsets.calculateEndPadding(layout) + 16.dp,
                            top = hostInsets.calculateTopPadding() + bubbleRootTitleTopPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BubbleRootTitle(stringResource(R.string.finances), Modifier.weight(1f))
                    BubbleActionsMenu(stringResource(R.string.csv_finance_menu), diameter = 48.dp) { dismiss ->
                        BubbleActionItem(stringResource(R.string.csv_title), Icons.Outlined.FileUpload, onClick = {
                            dismiss()
                            onImportCsv()
                        })
                    }
                }
                if (!compact) Box(Modifier.padding(
                    start = hostInsets.calculateStartPadding(layout) + 16.dp,
                    end = hostInsets.calculateEndPadding(layout) + 16.dp,
                    top = bubbleRootBalanceSpacing,
                )) { controls() }
            }
        },
        floatingActionButton = {
            FirstAddTip(claimAddTip, sectionReady = !state.loading, besideButton = compact && state.hasEntries) { tip ->
                BubbleAddFab(
                    stringResource(selected?.let(::financeRecordLabel) ?: R.string.finance_add_entry),
                    { if (selected == null) choosingType = true else add(selected) },
                    Modifier.testTag("addFinanceButton"), showLabel = true, pulse = empty || tip,
                )
            }
        },
        tabs = { BubbleScreenTabs(MainTab.FINANCES) },
    ) { padding ->
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val direction = filters[page]
            val days = state.selection.daysFor(direction)
            val list = key(state.currency, state.period, state.resultVersion) { rememberLazyListState() }
            LazyColumn(
                Modifier.activeFinancePage(page == pager.currentPage).fillMaxSize().consumeWindowInsets(padding)
                    .testTag("financeFeed-${direction?.name ?: "ALL"}"),
                state = list,
                contentPadding = padding,
            ) {
                if (compact) item("controls") { controls() }
                if (state.failed) item {
                    BubbleOutlinedButton(vm::refresh) { Text(stringResource(R.string.history_retry)) }
                }
                when {
                    state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    empty -> item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            FirstEntryHint(FirstEntrySection.FINANCES, income = direction == FinanceCategoryState.INCOME)
                        }
                    }
                    state.hasEntries && state.hasTotals -> {
                        if (page == pager.settledPage) item("reminderOffer") {
                            reminderOffer {
                                val layout = list.layoutInfo
                                val card = layout.visibleItemsInfo.firstOrNull { it.key == "reminderOffer" }
                                if (card != null && !list.isScrollInProgress) {
                                    val bottom = layout.viewportEndOffset - layout.afterContentPadding
                                    val covered = card.offset + card.size - bottom
                                    if (covered > 0) list.animateScrollBy(covered.toFloat(), tween(220))
                                }
                            }
                        }
                        item("entries") {
                            BubbleSectionTitle(stringResource(R.string.finance_entries), Modifier.padding(top = 6.dp)) {
                                TextButton({ onAnalytics(direction ?: state.selection.analyticsDirection) }) {
                                    Icon(Icons.Outlined.PieChartOutline, null, Modifier.size(18.dp), tint = colors.action)
                                    Text(stringResource(R.string.finance_analytics), Modifier.padding(start = 6.dp),
                                        color = colors.action)
                                }
                            }
                        }
                        if (days.isEmpty()) item { EmptyFinancePeriod() }
                        // A single day already has its date in the period control.
                        financeDays(days, today, showDates = state.period.interval != FinanceInterval.DAY) {
                            actionId = it.entry.id
                        }
                    }
                }
            }
        }
    }
    if (choosingPeriod) {
        FinancePeriodSheet(state.period, onApply = {
            vm.choosePeriod(it)
            choosingPeriod = false
        }, onDismiss = { choosingPeriod = false })
    }
    if (choosingType) {
        var pending by rememberSaveable { mutableStateOf<FinanceCategoryState?>(null) }
        BubbleBottomSheet(onDismiss = {
            choosingType = false
            pending?.let(::add)
        }) { enabled, close ->
            BubbleSheetHeader(stringResource(R.string.finance_add_entry), close, enabled = enabled)
            for (type in financeDirections) {
                BubbleButton({ pending = type; close() }, Modifier.fillMaxWidth(), enabled = enabled,
                    colors = financeActionColors(type)) { Text(stringResource(financeRecordLabel(type))) }
            }
        }
    }
    actionId?.let { id ->
        val row = remember(state.selection, id) {
            state.selection.days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id } }
        }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.category.localizedName(), row.category.state, state.deleting,
                state.deleteFailed, onEdit = { actionId = null; onEdit(row) },
                onDelete = { vm.delete(row.entry) }, onDismiss = { actionId = null; vm.clearDeleteError() })
        } else if (!state.loading) LaunchedEffect(id) { actionId = null }
    }
}

@Composable
internal fun EmptyFinancePeriod() {
    Text(stringResource(R.string.finance_empty_period), Modifier.fillMaxWidth().padding(22.dp),
        textAlign = TextAlign.Center, color = bubbleColors().muted)
}

internal fun LazyListScope.financeDays(
    days: Map<String, List<FinanceRow>>,
    today: String,
    showCategory: Boolean = true,
    showDates: Boolean = true,
    onClick: (FinanceRow) -> Unit,
) {
    days.forEach { (day, rows) ->
        if (showDates) item(day, contentType = "day") {
            Text(if (day == today) stringResource(R.string.finance_today) else regionalDate(day),
                Modifier.padding(top = 8.dp, bottom = 6.dp), color = bubbleColors().muted,
                style = MaterialTheme.typography.labelLarge)
        }
        itemsIndexed(rows, key = { _, row -> row.entry.id }, contentType = { _, _ -> "entry" }) { index, row ->
            val colors = bubbleColors()
            val expense = row.category.state == FinanceCategoryState.EXPENSE
            val name = row.category.localizedName()
            val note = row.entry.info?.takeIf { it.isNotBlank() }
            BubbleGroupedRow(index, rows.size, Modifier.animateItem()) {
                BubbleListRow(
                    Modifier.clickable { onClick(row) }.padding(12.dp),
                    leading = { CategoryBadge(row.category) },
                    trailing = {
                        Text((if (expense) "−" else "+") + row.entry.sum.financeMoney(row.entry.currency),
                            Modifier.widthIn(max = 162.dp), maxLines = 2,
                            autoSize = TextAutoSize.StepBased(10.sp, 16.sp),
                            color = if (expense) colors.danger else colors.action, fontWeight = FontWeight.Bold)
                    },
                ) {
                    Text(note ?: name, fontWeight = FontWeight.SemiBold)
                    if (showCategory && note != null) Text(name, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun FinanceCategoryRow(
    row: CategoryTotal,
    currency: String,
    compact: Boolean,
    status: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = bubbleColors()
    val click = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    BubbleListRow(
        click.padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp),
        leading = { CategoryBadge(row.category) },
        trailing = {
            Text(
                row.amount.financeMoney(currency),
                Modifier.widthIn(max = 144.dp), autoSize = TextAutoSize.StepBased(10.sp, 14.sp),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            )
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.muted)
        },
    ) {
        Text(row.category.localizedName(), fontWeight = FontWeight.Medium)
        val share = stringResource(R.string.finance_share_of_total, row.percent)
        Text(
            if (status == null) share else "$share · $status",
            color = colors.muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}
