package com.breckneck.debtbook.finance.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.onboarding.FirstAddTip
import com.breckneck.debtbook.core.onboarding.FirstEntryHint
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun FinanceScreen(
    vm: FinanceViewModel,
    hostInsets: PaddingValues,
    onAdd: (FinanceCategoryState, String, String) -> Unit,
    onCategory: (String, Int, FinanceCategoryState, String, String) -> Unit,
    onCurrencyClick: (String, List<String>) -> Unit,
    onCompare: (String) -> Unit,
    onLimits: (String) -> Unit,
    onCheckPurchase: (String) -> Unit,
    onOrders: (String) -> Unit,
    onSearch: () -> Unit,
    onImportCsv: () -> Unit,
    claimAddTip: () -> Boolean,
) {
    val state by vm.summary.collectAsState()
    val entryDay = state.period.entryDay(LedgerDate.today())
    FinanceContent(
        state = state,
        setPeriod = vm::setPeriod,
        stepPeriod = vm::stepPeriod,
        onCurrencyClick = if (state.currency in state.availableCurrencies) {
            { onCurrencyClick(state.currency, state.availableCurrencies) }
        } else null,
        onLimits = { onLimits(state.currency) },
        onCheckPurchase = { onCheckPurchase(state.currency) },
        onOrders = { onOrders(state.currency) },
        onSearch = onSearch,
        onImportCsv = onImportCsv,
        onCompare = { onCompare(state.currency) },
        saveDirection = vm::setDirection,
        onCategory = { onCategory(it.name, it.id, it.state, state.currency, entryDay) },
        onAdd = { direction ->
            val currency = if (!state.hasEntries) {
                vm.defaultCurrency()
            } else {
                state.currency
            }
            onAdd(direction, entryDay, currency)
        },
        retry = vm::refresh,
        claimAddTip = claimAddTip,
        hostInsets = hostInsets,
    )
}

@Composable
private fun FinanceContent(
    state: FinanceSummary,
    setPeriod: (FinancePeriod) -> Unit,
    stepPeriod: (Int) -> Unit,
    onCurrencyClick: (() -> Unit)?,
    saveDirection: (FinanceCategoryState, Int) -> Unit,
    onCategory: (FinanceCategory) -> Unit,
    onAdd: (FinanceCategoryState) -> Unit,
    retry: () -> Unit,
    onCompare: () -> Unit = {},
    onLimits: () -> Unit = {},
    onCheckPurchase: () -> Unit = {},
    onOrders: () -> Unit = {},
    onSearch: () -> Unit = {},
    onImportCsv: () -> Unit = {},
    claimAddTip: () -> Boolean = { false },
    hostInsets: PaddingValues = PaddingValues(0.dp),
) {
    val colors = bubbleColors()
    val directions = financeDirections
    val pager = key(state.resultVersion) {
        rememberPagerState(directions.indexOf(state.direction)) { directions.size }
    }
    val listStates = key(state.resultVersion) { listOf(rememberLazyListState(), rememberLazyListState()) }
    val scope = rememberCoroutineScope()
    var tabAnimation by remember { mutableStateOf<Job?>(null) }
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    val today = LedgerDate.today()
    val bookEmptyOrLoading = !state.hasEntries
    val showEmptyState = bookEmptyOrLoading && state.hasTotals && !state.failed
    val currentPeriodAction: (() -> Unit)? =
        if (state.period.isCurrent(today)) null else ({ setPeriod(state.period.atToday(today)) })
    val layoutDirection = LocalLayoutDirection.current
    val windowSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val windowHeight = with(density) { windowSize.height.toDp() }
    val shortWindow = windowHeight < 550.dp || density.fontScale >= 1.3f
    val compactOverview = windowHeight < 720.dp || density.fontScale >= 1.3f
    val headerInRow = shortWindow && with(density) { windowSize.width.toDp() >= 540.dp }
    val showOverview = state.hasTotals && !bookEmptyOrLoading
    val showBreakdown = windowHeight >= 680.dp && density.fontScale < 1.3f
    val overviewInList = showOverview && !headerInRow &&
        (windowHeight < 600.dp || (!showBreakdown && state.resultVersion > 0 && currentPeriodAction != null))
    val overviewInHeader = showOverview && !overviewInList

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { saveDirection(directions[it], state.resultVersion) }
    }

    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(
            start = 16.dp, top = if (compactOverview) 4.dp else 8.dp, end = 16.dp, bottom = 16.dp,
        ),
        topBar = {
            Column(
                Modifier.fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to colors.background.copy(alpha = .94f),
                            .6f to colors.background.copy(alpha = .86f),
                            1f to colors.background.copy(alpha = 0f),
                        ),
                    )
                    .padding(
                        start = hostInsets.calculateStartPadding(layoutDirection) + 16.dp,
                        end = hostInsets.calculateEndPadding(layoutDirection) + 16.dp,
                        top = hostInsets.calculateTopPadding() + bubbleRootTitleTopPadding,
                        bottom = 4.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(bubbleRootBalanceSpacing),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (overviewInHeader && headerInRow) {
                        BubbleRootTitle(stringResource(R.string.finances))
                        Box(Modifier.weight(1f)) {
                            FinanceOverview(state, onCurrencyClick, showBreakdown = showBreakdown)
                        }
                    } else {
                        Box(Modifier.weight(1f)) { BubbleRootTitle(stringResource(R.string.finances)) }
                        if (!overviewInHeader && !bookEmptyOrLoading) {
                            BubbleBalanceCurrencyButton(
                                state.currency, onCurrencyClick,
                                BubbleBalancePalette(colors.background, colors.ink, colors.muted, colors.border),
                            )
                        }
                    }
                    BubbleActionsMenu(stringResource(R.string.csv_finance_menu), diameter = 48.dp) { dismiss ->
                        BubbleActionItem(stringResource(R.string.operation_search), Icons.Outlined.Search, onClick = {
                            dismiss()
                            onSearch()
                        })
                        if (directions[pager.targetPage] == FinanceCategoryState.EXPENSE) {
                            BubbleActionItem(stringResource(R.string.limits_title), Icons.Outlined.AccountBalanceWallet, onClick = {
                                dismiss()
                                onLimits()
                            })
                            BubbleActionItem(stringResource(R.string.purchase_check), Icons.Outlined.Calculate, onClick = {
                                dismiss()
                                onCheckPurchase()
                            })
                        }
                        BubbleActionItem(stringResource(R.string.orders_title), Icons.Outlined.WorkOutline, onClick = {
                            dismiss()
                            onOrders()
                        })
                        BubbleActionItem(stringResource(R.string.csv_title), Icons.Outlined.FileUpload, onClick = {
                            dismiss()
                            onImportCsv()
                        })
                    }
                }
                if (overviewInHeader && !headerInRow) {
                    FinanceOverview(state, onCurrencyClick, showBreakdown = showBreakdown)
                }
                val selected = directions[pager.targetPage]
                FinanceDirection(selected, activeColors = financeOverviewTabColors(selected)) { direction ->
                    tabAnimation?.cancel()
                    tabAnimation = scope.launch { pager.animateScrollToPage(directions.indexOf(direction)) }
                }
            }
        },
        floatingActionButton = {
            val selected = directions[pager.targetPage]
            FirstAddTip(
                claimAddTip,
                sectionReady = !state.loading,
                besideButton = !bookEmptyOrLoading && windowHeight < 600.dp,
            ) { tipVisible ->
                BubbleAddFab(
                    stringResource(financeRecordLabel(selected)), { onAdd(selected) }, Modifier.testTag("addFinanceButton"),
                    showLabel = true, pulse = showEmptyState || tipVisible,
                )
            }
        },
        tabs = { BubbleScreenTabs(MainTab.FINANCES) },
    ) { padding ->
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            FinancePage(
                state = state,
                direction = directions[page],
                listState = listStates[page],
                padding = padding,
                compact = compactOverview,
                bookEmptyOrLoading = bookEmptyOrLoading,
                showEmptyState = showEmptyState,
                compactPeriodControls = windowHeight < 600.dp,
                overview = if (overviewInList) ({ FinanceOverview(state, null, showBreakdown = true) }) else null,
                stepPeriod = stepPeriod,
                onPeriodClick = { choosingPeriod = true },
                onCurrentPeriod = currentPeriodAction,
                onCompare = onCompare.takeIf {
                    directions[page] == FinanceCategoryState.EXPENSE && state.period.interval == FinanceInterval.MONTH &&
                        currentPeriodAction == null && state.hasTotals && !state.failed
                },
                onCategory = onCategory,
                retry = retry,
            )
        }
    }
    if (choosingPeriod) {
        FinancePeriodSheet(state.period, onApply = {
            setPeriod(it)
            choosingPeriod = false
        }, onDismiss = { choosingPeriod = false })
    }
}

@Composable
private fun FinancePage(
    state: FinanceSummary,
    direction: FinanceCategoryState,
    listState: LazyListState,
    padding: PaddingValues,
    compact: Boolean,
    bookEmptyOrLoading: Boolean,
    showEmptyState: Boolean,
    compactPeriodControls: Boolean,
    overview: (@Composable () -> Unit)?,
    stepPeriod: (Int) -> Unit,
    onPeriodClick: () -> Unit,
    onCurrentPeriod: (() -> Unit)?,
    onCompare: (() -> Unit)?,
    onCategory: (FinanceCategory) -> Unit,
    retry: () -> Unit,
) {
    val colors = bubbleColors()
    val totals = state.totalsFor(direction)
    val amount = totals.total.takeIf { state.hasTotals }
    val expenses = direction == FinanceCategoryState.EXPENSE
    val palette = BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border)
    var sharesOpen by rememberSaveable(direction) { mutableStateOf(false) }
    val hasCategories = totals.categories.isNotEmpty()
    val sharesExpanded = sharesOpen && hasCategories
    val expansion = animateFloatAsState(if (sharesExpanded) 1f else 0f, tween(460), label = "Category shares")
    val chartRequester = remember { BringIntoViewRequester() }
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var revealChart by remember { mutableStateOf(false) }
    LaunchedEffect(state.hasTotals, hasCategories) {
        if (state.hasTotals && !hasCategories) sharesOpen = false
    }
    val onPrevious = { stepPeriod(-1) }
    val onNext = { stepPeriod(1) }
    val chartBottomInset = with(LocalDensity.current) { padding.calculateBottomPadding().toPx() }
    LaunchedEffect(sharesExpanded, revealChart) {
        if (sharesExpanded && revealChart) {
            snapshotFlow { expansion.value }.first { it == 1f }
            withFrameNanos {}
            if (chartSize != IntSize.Zero) {
                chartRequester.bringIntoView(
                    Rect(0f, 0f, chartSize.width.toFloat(), chartSize.height + chartBottomInset),
                )
            }
            revealChart = false
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize()
            .consumeWindowInsets(padding)
            .testTag("financeCategories-${direction.name}"),
        state = listState,
        contentPadding = padding,
    ) {
        if (bookEmptyOrLoading) {
            item(key = "period") {
                FinancePeriodControls(
                    state.period, palette, onPrevious, onNext, onPeriodClick, onCurrentPeriod,
                    onCompare = onCompare,
                    compact = compactPeriodControls,
                )
            }
            when {
                state.failed -> item(key = "retry") {
                    BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) }
                }
                showEmptyState -> item(key = "empty-book") {
                    Box(
                        Modifier.fillMaxWidth().fillParentMaxHeight(.8f).padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        FirstEntryHint(FirstEntrySection.FINANCES, income = !expenses)
                    }
                }
                else -> item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            return@LazyColumn
        }
        item(key = "balance") {
            val progress = expansion.value
            key(state.currency) {
                BubbleBalanceCard(
                    stringResource(if (expenses) R.string.expenses else R.string.revenues),
                    amount?.financeMoney(state.currency) ?: "…",
                    balanceValue = amount,
                    palette = palette,
                    artwork = if (hasCategories) ({ chartModifier ->
                        FinanceSummaryChart(
                            totals,
                            palette,
                            expanded = sharesExpanded,
                            expansion = progress,
                            onToggle = {
                                sharesOpen = !sharesOpen
                                revealChart = sharesOpen
                            },
                            modifier = chartModifier.bringIntoViewRequester(chartRequester).onSizeChanged { chartSize = it },
                        )
                    }) else null,
                    artworkExpansion = progress,
                    size = if (compact) BubbleBalanceCardSize.Compact else BubbleBalanceCardSize.Regular,
                ) {
                    FinancePeriodControls(
                        period = state.period,
                        palette = palette,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onSelectPeriod = onPeriodClick,
                        onCurrentPeriod = onCurrentPeriod,
                        onCompare = onCompare,
                        compact = compactPeriodControls,
                    )
                }
            }
        }
        item(key = "categories") {
            BubbleSectionTitle(
                stringResource(R.string.finance_categories),
                Modifier.padding(top = if (compact) 4.dp else 12.dp, bottom = 4.dp),
            ) {
                Text(stringResource(state.period.interval.labelResource), color = colors.muted)
            }
        }
        if (state.failed) item(key = "retry") {
            BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) }
        }
        when {
            state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.hasTotals && totals.categories.isEmpty() -> item {
                Text(
                    stringResource(R.string.finance_empty_period),
                    Modifier.fillMaxWidth().padding(22.dp),
                    textAlign = TextAlign.Center,
                    color = colors.muted,
                )
            }
            else -> itemsIndexed(
                totals.categories,
                key = { _, row -> row.category.id },
                contentType = { _, _ -> "category" },
            ) { index, row ->
                BubbleGroupedRow(index, totals.categories.size) {
                    FinanceCategoryRow(row, state.currency, compact, onClick = { onCategory(row.category) })
                }
            }
        }
        if (overview != null) item(key = "overview") {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) { overview() }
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

@Preview
@Composable
private fun FinancePreview() {
    val period = FinancePeriod(FinanceInterval.DAY, LedgerDate.today())
    DebtBookTheme {
        FinanceContent(
            FinanceSummary("RUB", FinanceCategoryState.EXPENSE, period, summarizeFinances(emptyList(), "RUB", period)),
            {}, {}, {}, { _, _ -> }, {}, {}, {},
        )
    }
}
