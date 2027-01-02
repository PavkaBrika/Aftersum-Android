package com.breckneck.debtbook.finance.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import database.AppDataBase
import database.BankSourceLabel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.common.dayHeading
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.LocalEntrySearchMotion
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.onboarding.FirstAddTip
import com.breckneck.debtbook.core.onboarding.FirstEntryHint
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.finance.*
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.details.screen.FinanceEntrySheet
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import kotlinx.coroutines.launch

@Composable
private fun FinanceActions(tracking: FinanceTracking, compare: () -> Unit, limits: () -> Unit) {
    val colors = bubbleColors()
    BubbleGroup {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            @Composable
            fun Action(label: Int, icon: ImageVector, action: EntryAction, click: () -> Unit) {
                Row(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp)
                        .then(tracking.visible(action)).clickable(role = Role.Button) {
                            tracking.pressed(action)
                            click()
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(21.dp), tint = colors.action)
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = colors.ink)
                }
            }
            Action(R.string.finance_compare_expenses, Icons.Outlined.BarChart, EntryAction.OPEN_COMPARISON, compare)
            VerticalDivider(Modifier.padding(vertical = 12.dp), color = colors.border)
            Action(R.string.limits_title, Icons.Outlined.AccountBalanceWallet, EntryAction.OPEN_LIMITS, limits)
        }
    }
}

private val filters = listOf(null) + financeDirections

// Pager may retain an adjacent list after a swipe. Expose only the visible actions.
internal fun Modifier.activeFinancePage(active: Boolean): Modifier =
    if (active) this else clearAndSetSemantics {}

@Composable
internal fun FinanceScreen(
    vm: FinanceViewModel,
    hostInsets: PaddingValues,
    analytics: EntryAnalytics,
    tabVisit: Int,
    active: Boolean,
    onQuickAdd: (FinanceCategory, String) -> Unit,
    onAdd: (FinanceCategoryState, String, String) -> Unit,
    onOpenForm: (FinanceRow, FinanceEntryAction) -> Unit,
    onAnalytics: (FinanceCategoryState) -> Unit,
    onCompare: () -> Unit,
    onLimits: () -> Unit,
    onCurrencyClick: (String, List<String>) -> Unit,
    onSearch: () -> Unit,
    onImportCsv: () -> Unit,
    onBanks: () -> Unit,
    claimAddTip: () -> Boolean,
    onPeriodSelected: (FinancePeriod) -> Unit,
    reminderOffer: @Composable (suspend () -> Unit) -> Unit,
) {
    val state by vm.summary.collectAsState()
    val colors = bubbleColors()
    val today = LedgerDate.today()
    val window = LocalWindowInfo.current.containerSize
    val compact = with(LocalDensity.current) { window.height.toDp() < 680.dp || fontScale >= 1.3f }
    val landscape = with(LocalDensity.current) {
        window.width.toDp() >= 600.dp && window.height.toDp() < 500.dp
    }
    // SavedStateHandle owns the filter. Restoring the pager separately can replace
    // the direction returned by the form with the page that opened it.
    val version = state.resultVersion
    val pager = remember(version) {
        PagerState(currentPage = filters.indexOf(state.direction)) { filters.size }
    }
    val scope = rememberCoroutineScope()
    val selected = filters[pager.targetPage]
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var actionId by rememberSaveable { mutableStateOf<Int?>(null) }
    val empty = !state.hasEntries && state.hasTotals && !state.failed
    val layout = LocalLayoutDirection.current
    val header = rememberFeedHeader()
    val addDirection = selected ?: FinanceCategoryState.EXPENSE

    val shortcuts by vm.shortcuts.collectAsState()
    val choices = shortcuts[state.currency to addDirection]?.categories.orEmpty()
    val end = if (landscape) bubbleAddFabSize + 32.dp else 16.dp
    val tracking = key(tabVisit, pager.settledPage) {
        rememberFinanceTracking(analytics, EntryScreen.FINANCES, active && !pager.isScrollInProgress)
    }
    val shortcut = rememberExpenseShortcut()
    val dial = remember(analytics, state.currency, addDirection) { FinanceDialState(analytics) }
    val showBolt = choices.isNotEmpty() || shortcut.showInQuickMenu
    LaunchedEffect(dial, showBolt) {
        if (!showBolt) dial.close()
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { vm.setDirection(filters[it], version) }
    }
    val databaseContext = LocalContext.current.applicationContext
    val bankSources by remember(databaseContext) {
        AppDataBase(databaseContext).bankDao().sourceLabels().map { labels ->
            labels.associateBy { it.financeId }
        }.flowOn(Dispatchers.IO)
    }.collectAsState(emptyMap())
    BubbleScaffold(
        hostInsets = hostInsets,
        // The feed has no text input. Older devices may retain the currency search IME
        // inset after the picker closes. Sheets own their keyboard insets.
        modifier = Modifier.consumeWindowInsets(WindowInsets.ime).feedScroll(header),
        scrollBehindBarsWithIme = true,
        // The entire column sits in the end gutter on short landscape screens.
        fabBesideContent = landscape,
        contentPadding = PaddingValues(start = 16.dp, end = end, bottom = 16.dp),
        // Scaffold measures the collapsing header and passes its height as scrollable
        // padding. The feed can draw through the gaps between the pinned controls.
        topBar = {
            Column(Modifier.padding(
                start = hostInsets.calculateStartPadding(layout) + 16.dp,
                end = hostInsets.calculateEndPadding(layout) + end,
                top = hostInsets.calculateTopPadding(),
            )) {
                Column(Modifier.collapsingBlock(header, overview = true)) {
                    val actions: @Composable () -> Unit = {
                        val searchMotion = LocalEntrySearchMotion.current
                        BubbleActionsMenu(
                            stringResource(R.string.csv_finance_menu), diameter = 48.dp,
                            modifier = Modifier.onGloballyPositioned {
                                searchMotion?.origin?.value = Rect(it.positionInWindow(), it.size.toSize())
                            }.graphicsLayer { alpha = if (searchMotion?.progress == null) 1f else 0f },
                            trailingAction = {
                                val interactions = rememberButtonInteractions()
                                IconButton(onSearch, Modifier.size(48.dp).buttonPressScale(interactions)
                                    .then(tracking.visible(EntryAction.OPEN_SEARCH)), interactionSource = interactions) {
                                    Icon(Icons.Outlined.Search, stringResource(R.string.operation_search), tint = colors.ink)
                                }
                            },
                        ) { dismiss ->
                            BubbleActionItem(stringResource(R.string.csv_title), Icons.Outlined.FileUpload, onClick = {
                                dismiss()
                                onImportCsv()
                            })
                            BubbleActionItem(stringResource(R.string.bank_title), Icons.Outlined.AccountBalanceWallet,
                                modifier = tracking.menuAction(EntryAction.OPEN_BANKS), onClick = {
                                    dismiss()
                                    tracking.pressed(EntryAction.OPEN_BANKS)
                                    onBanks()
                                })
                            if (shortcut.canPin) {
                                val context = LocalContext.current
                                val action = EntryAction.PIN_EXPENSE_MENU
                                BubbleActionItem(
                                    stringResource(R.string.expense_shortcut_pin), Icons.AutoMirrored.Outlined.AddToHomeScreen,
                                    modifier = tracking.menuAction(action),
                                    onClick = {
                                        dismiss()
                                        tracking.pressed(action)
                                        ExpenseShortcut.request(context, action)
                                    },
                                )
                            }
                        }
                    }
                    val overview: @Composable () -> Unit = {
                        FinanceOverview(state, { onCurrencyClick(state.currency, state.availableCurrencies) }, true)
                    }
                    val hasBalance = state.hasEntries && state.hasTotals
                    if (landscape && hasBalance) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(.38f)) {
                                BubbleRootTitle(stringResource(R.string.finances), fitWidth = true)
                                actions()
                            }
                            Box(Modifier.weight(.62f)) { overview() }
                        }
                    } else {
                        Spacer(Modifier.height(bubbleRootTitleTopPadding))
                        BubbleRootTitleWithMenu(stringResource(R.string.finances), actions)
                        if (hasBalance) {
                            Spacer(Modifier.height(bubbleRootBalanceSpacing))
                            overview()
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Box(Modifier.zIndex(1f)) {
                    FinancePeriodControls(state.period, vm::stepPeriod, { choosingPeriod = true }, vm::setPeriod)
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.collapsingBlock(header, overview = false)) {
                    FinanceActions(tracking, onCompare, onLimits)
                    if (state.hasEntries && state.hasTotals) {
                        reminderOffer {
                            if (compact && !landscape) header.revealOffer()
                        }
                        BubbleSectionTitle(stringResource(R.string.finance_entries),
                            autoSize = MaxFirstTextAutoSize(12.sp, 21.sp)) {
                            TextButton(
                                { onAnalytics(selected ?: state.selection.analyticsDirection) },
                                contentPadding = PaddingValues(horizontal = 2.dp),
                            ) {
                                Icon(Icons.Outlined.PieChartOutline, null, Modifier.size(18.dp), tint = colors.action)
                                Text(stringResource(R.string.finance_analytics), Modifier.padding(start = 6.dp),
                                    color = colors.action, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                BubbleDirectionTabs(filters, selected, colors.ink, true, { filter ->
                    scope.launch { pager.animateScrollToPage(filters.indexOf(filter)) }
                }, modifier = Modifier.padding(vertical = 4.dp)) { filter, checked ->
                    val label = when (filter) {
                        null -> R.string.finance_all
                        FinanceCategoryState.EXPENSE -> R.string.expenses
                        FinanceCategoryState.INCOME -> R.string.revenues
                    }
                    Text(stringResource(label), modifier = Modifier.padding(horizontal = 3.dp),
                        maxLines = 1, autoSize = MaxFirstTextAutoSize(9.sp, 14.sp),
                        color = if (checked) colors.paper else colors.muted,
                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                }
            }
            BubbleStatusBarScrim(hostInsets)
        },
        floatingActionButton = {
            Column(tracking.visible(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedVisibility(
                    visible = showBolt,
                    enter = fadeIn() + scaleIn(initialScale = .9f),
                    exit = fadeOut() + scaleOut(targetScale = .9f),
                ) {
                    val button = if (dial.expanded) {
                        tracking.menuAction(EntryAction.CLOSE_MENU)
                    } else {
                        tracking.visible(EntryAction.OPEN_MENU)
                    }
                    FinanceBolt(dial, choices, button) { onQuickAdd(it, state.currency) }
                }
                FirstAddTip(
                    claimAddTip, sectionReady = !state.loading && choices.isEmpty(),
                    besideButton = shortcut.showInQuickMenu || state.hasEntries && (compact || state.period.interval != FinanceInterval.DAY),
                ) { tip ->
                    BubbleAddFab(
                        stringResource(financeRecordLabel(addDirection)),
                        {
                            val currency = if (state.hasEntries) state.currency else vm.defaultCurrency()
                            onAdd(addDirection, state.period.entryDay(LedgerDate.today()), currency)
                        },
                        Modifier.testTag("addFinanceButton"), showLabel = !landscape, pulse = empty || tip,
                        cornerRadius = bubbleListCornerRadius,
                    )
                }
            }
        },
        tabs = { BubbleScreenTabs(MainTab.FINANCES) },
    ) { padding ->
        val allDays = state.selection.days
        val after = remember(allDays) { InlinePlacement.finances(allDays.values) }
        val banner = rememberInlineBanner(
            AdScreen.Finances, padding,
            eligible = !state.loading && !state.failed && filters[pager.settledPage] == null && after != null,
        )
        HorizontalPager(
            state = pager, modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
            verticalAlignment = Alignment.Top,
        ) { page ->
            val direction = filters[page]
            val days = state.selection.daysFor(direction)
            val list = key(state.currency, state.period, version) { rememberLazyListState() }
            // LazyColumn anchors the old first row by ID after an insertion. At the top
            // show the new first row instead, but leave readers further down in place.
            val firstId = days.values.firstOrNull()?.firstOrNull()?.entry?.id
            var previousFirstId by remember(list) { mutableStateOf(firstId) }
            SideEffect {
                if (previousFirstId != firstId) {
                    if (previousFirstId != null && !list.canScrollBackward && !list.isScrollInProgress) {
                        list.requestScrollToItem(0)
                    }
                    previousFirstId = firstId
                }
            }
            LaunchedEffect(pager.settledPage, list) {
                if (page != pager.settledPage) list.scrollToItem(0)
            }
            CompositionLocalProvider(LocalBankSources provides bankSources) {
                LazyColumn(
                    Modifier.activeFinancePage(page == pager.currentPage).fillMaxSize()
                        .testTag("financeFeed-${direction?.name ?: "ALL"}"),
                    state = list,
                    contentPadding = padding,
                ) {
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
                        days.isEmpty() -> item { EmptyFinancePeriod() }
                        else -> financeDays(
                            days, today, showDates = state.period.interval != FinanceInterval.DAY,
                            bannerAfter = after,
                            banner = if (direction == null) banner else null,
                        ) { actionId = it.entry.id }
                    }
                }
            }
        }
    }
    FinanceDialMenu(dial, choices, tracking, shortcut.showInQuickMenu) { onQuickAdd(it, state.currency) }
    if (choosingPeriod) {
        FinancePeriodSheet(state.period, onApply = {
            vm.choosePeriod(it)
            onPeriodSelected(it)
            choosingPeriod = false
        }, onDismiss = { choosingPeriod = false })
    }
    actionId?.let { id ->
        val row = remember(state.selection, id) {
            state.selection.days.values.firstNotNullOfOrNull { rows -> rows.find { it.entry.id == id } }
        }
        if (row != null) {
            FinanceEntrySheet(row.entry, row.category.localizedName(), row.category.state, state.deleting,
                state.deleteFailed, onOpenForm = { action -> actionId = null; onOpenForm(row, action) },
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
    showDates: Boolean = true,
    // No field in the feed, an empty field for recent entries, a term for matches.
    search: String? = null,
    bannerAfter: Int? = null,
    banner: (@Composable () -> Unit)? = null,
    // A comparison can show the same day and operation in two overlapping ranges.
    keyPrefix: String = "",
    entryModifier: @Composable () -> Modifier = { Modifier },
    onClick: (FinanceRow) -> Unit,
) {
    val firstDay = days.keys.firstOrNull()
    var offset = 0
    days.forEach { (day, rows) ->
        if (showDates) item("$keyPrefix${rows.first().entry.currency}:$day", contentType = "day") {
            val colors = bubbleColors()
            Row(Modifier.fillMaxWidth().padding(top = if (day == firstDay) 8.dp else 14.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(dayHeading(day, today), Modifier.weight(1f), color = colors.muted,
                    style = MaterialTheme.typography.labelLarge.bubbleHeading())
                // A preview can contain several currencies and only part of the day.
                if (search == "") return@Row
                val total = remember(rows) { rows.signedTotal() }
                Text(total.financeMoney(rows.first().entry.currency, signed = true),
                    Modifier.testTag("dayTotal-$day").widthIn(max = 180.dp),
                    style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, fontWeight = FontWeight.Normal,
                    color = colors.muted,
                    textAlign = TextAlign.End)
            }
        }
        adSections(rows.size, bannerAfter?.minus(offset), banner) { start, count ->
            items(count, key = {
                val id = rows[start + it].entry.id
                if (keyPrefix.isEmpty()) id else "$keyPrefix$id"
            }, contentType = { "entry" }) { index ->
                val row = rows[start + index]
                // In a short search viewport keep the date in the row instead of a separate heading.
                val inlineDate = if (search != null && !showDates) dayHeading(day, today) else null
                val gap = if (inlineDate != null && start + index == rows.lastIndex) 8.dp else 0.dp
                BubbleGroupedRow(index, count, Modifier.animateItem().padding(bottom = gap).then(entryModifier())) {
                    FinanceEntryRow(row, search, inlineDate) { onClick(row) }
                }
            }
        }
        offset += rows.size
    }
}

@Composable
internal fun FinanceRow.categoryWithArchiveLabel(): String {
    val name = category.localizedName()
    return if (category.archived) "$name · ${stringResource(R.string.csv_archived_category)}" else name
}

private val LocalBankSources = compositionLocalOf<Map<Int, BankSourceLabel>> { emptyMap() }

@Composable
private fun FinanceEntryRow(row: FinanceRow, search: String?, inlineDate: String?, onClick: () -> Unit) {
    val colors = bubbleColors()
    val expense = row.category.state == FinanceCategoryState.EXPENSE
    val name = if (search != null) row.categoryWithArchiveLabel() else row.category.localizedName()
    val note = row.entry.info?.takeIf { it.isNotBlank() }
    val stackAmount = with(LocalDensity.current) {
        fontScale >= 1.3f && LocalWindowInfo.current.containerSize.width.toDp() < 400.dp
    }
    val amount: @Composable () -> Unit = {
        Text((if (expense) -row.entry.sum.abs() else row.entry.sum.abs()).financeMoney(row.entry.currency, signed = true),
            if (stackAmount) Modifier else Modifier.widthIn(max = 162.dp), maxLines = 2,
            autoSize = MaxFirstTextAutoSize(10.sp, 16.sp),
            color = if (expense) colors.ink else colors.incomingOnPaper,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
    BubbleListRow(
        Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = if (inlineDate == null) 12.dp else 5.dp),
        leading = { CategoryBadge(row.category) },
        trailing = if (stackAmount) null else ({ amount() }),
    ) {
        if (!search.isNullOrEmpty() && note != null) HighlightedComment(note, search)
        else Text(note ?: name, fontWeight = FontWeight.Medium)
        if (note != null || search != null) {
            val label = if (search != null) {
                val type = stringResource(if (expense) R.string.operation_expense else R.string.operation_income)
                val category = if (note != null) "$type · $name" else type
                if (inlineDate != null) "${row.entry.currency} · $inlineDate · $category" else category
            } else name
            Text(label, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        LocalBankSources.current[row.entry.id]?.let { source ->
            val suffix = if (source.unverified) " · " + stringResource(R.string.bank_unverified) else ""
            Text(source.alias + suffix, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        if (stackAmount) amount()
    }
}

@Composable
internal fun FinanceCategoryRow(
    row: CategoryTotal,
    currency: String,
    compact: Boolean,
    status: String? = null,
    stackAmount: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = bubbleColors()
    val amount: @Composable () -> Unit = {
        Text(
            row.amount.financeMoney(currency),
            if (stackAmount) Modifier else Modifier.widthIn(max = 144.dp),
            maxLines = if (stackAmount) 1 else Int.MAX_VALUE, autoSize = MaxFirstTextAutoSize(8.sp, 14.sp),
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
        )
    }
    val click = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    BubbleListRow(
        click.padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp),
        leading = { CategoryBadge(row.category) },
        trailing = {
            if (!stackAmount) amount()
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.muted)
        },
    ) {
        Text(row.category.localizedName(), fontWeight = FontWeight.Medium)
        if (stackAmount) amount()
        val locale = regionalDateLocale()
        val percent = remember(locale, row.percent) { java.text.NumberFormat.getInstance(locale).format(row.percent) }
        val share = stringResource(R.string.finance_share_of_total, percent)
        Text(
            if (status == null) share else "$share · $status",
            color = colors.muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}
