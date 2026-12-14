package com.breckneck.debtbook.finance.main

import android.text.format.DateFormat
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
import androidx.compose.ui.layout.layout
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
import com.breckneck.debtbook.common.regionalDateLocale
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
import java.text.SimpleDateFormat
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
    var choosingType by rememberSaveable { mutableStateOf(false) }
    var actionId by rememberSaveable { mutableStateOf<Int?>(null) }
    val empty = !state.hasEntries && state.hasTotals && !state.failed
    val layout = LocalLayoutDirection.current
    fun add(type: FinanceCategoryState) {
        onAdd(type, state.period.entryDay(LedgerDate.today()), if (state.hasEntries) state.currency else vm.defaultCurrency())
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { vm.setDirection(filters[it], version) }
    }
    BubbleScaffold(
        hostInsets = hostInsets,
        // The feed has no text input. Older devices may retain the currency search IME
        // inset after the picker closes. Sheets own their keyboard insets.
        modifier = Modifier.consumeWindowInsets(WindowInsets.ime),
        scrollBehindBarsWithIme = true,
        // In short landscape windows even the section title can sit underneath the FAB.
        contentPadding = PaddingValues(start = 16.dp, end = if (landscape) 88.dp else 16.dp, bottom = 12.dp),
        floatingActionButton = {
            FirstAddTip(claimAddTip, sectionReady = !state.loading, besideButton = compact && state.hasEntries) { tip ->
                BubbleAddFab(
                    stringResource(selected?.let(::financeRecordLabel) ?: R.string.finance_add_entry),
                    { if (selected == null) choosingType = true else add(selected) },
                    Modifier.testTag("addFinanceButton"), showLabel = !landscape, pulse = empty || tip,
                )
            }
        },
        tabs = { BubbleScreenTabs(MainTab.FINANCES) },
    ) { padding ->
        val header = rememberFeedHeader()
        Column(
            Modifier.fillMaxSize().consumeWindowInsets(padding).padding(
                start = padding.calculateStartPadding(layout), end = padding.calculateEndPadding(layout),
                top = padding.calculateTopPadding(),
            ).feedScroll(header),
        ) {
            Column(Modifier.collapsingBlock(header, overview = true)) {
                val title: @Composable () -> Unit = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        BubbleRootTitle(stringResource(R.string.finances), Modifier.weight(1f))
                        BubbleActionsMenu(stringResource(R.string.csv_finance_menu), diameter = 48.dp) { dismiss ->
                            BubbleActionItem(stringResource(R.string.csv_title), Icons.Outlined.FileUpload, onClick = {
                                dismiss()
                                onImportCsv()
                            })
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
                        Box(Modifier.weight(.38f)) { title() }
                        Box(Modifier.weight(.62f)) { overview() }
                    }
                } else {
                    Spacer(Modifier.height(bubbleRootTitleTopPadding))
                    title()
                    if (hasBalance) {
                        Spacer(Modifier.height(bubbleRootBalanceSpacing))
                        overview()
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            FinancePeriodControls(state.period, vm::stepPeriod, { choosingPeriod = true }, vm::setPeriod)
            Spacer(Modifier.height(8.dp))
            BubbleGroup {
                Column(Modifier.collapsingBlock(header, overview = false).padding(horizontal = 14.dp)) {
                    if (state.hasEntries && state.hasTotals) {
                        reminderOffer {
                            if (compact && !landscape) header.revealOffer()
                        }
                        BubbleSectionTitle(stringResource(R.string.finance_entries),
                            autoSize = TextAutoSize.StepBased(12.sp, 21.sp)) {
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
                val active = selected?.let { financeActionColors(it) } ?: ButtonDefaults.buttonColors(
                    containerColor = colors.action, contentColor = colors.onAction,
                )
                BubbleDirectionTabs(filters, selected, active.containerColor, true, { filter ->
                    scope.launch { pager.animateScrollToPage(filters.indexOf(filter)) }
                }, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), raised = false) { filter, checked ->
                    val label = when (filter) {
                        null -> R.string.finance_all
                        FinanceCategoryState.EXPENSE -> R.string.expenses
                        FinanceCategoryState.INCOME -> R.string.revenues
                    }
                    Text(stringResource(label), modifier = Modifier.padding(horizontal = 3.dp),
                        maxLines = 1, autoSize = TextAutoSize.StepBased(9.sp, 14.sp),
                        color = if (checked) active.contentColor else colors.ink,
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                    val direction = filters[page]
                    val days = state.selection.daysFor(direction)
                    val list = key(state.currency, state.period, version) { rememberLazyListState() }
                    LaunchedEffect(pager.settledPage, list) {
                        if (page != pager.settledPage) list.scrollToItem(0)
                    }
                    val bottom = padding.calculateBottomPadding()
                    val lastRowEnd by remember(list) {
                        derivedStateOf {
                            val info = list.layoutInfo
                            info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }
                                ?.let { it.offset + it.size }
                        }
                    }
                    LazyColumn(
                        Modifier.activeFinancePage(page == pager.currentPage).fillMaxWidth()
                            .testTag("financeFeed-${direction?.name ?: "ALL"}")
                            .layout { measurable, constraints ->
                                val child = measurable.measure(constraints)
                                // Keep the FAB clearance scrollable, outside the painted card.
                                val height = lastRowEnd?.let { (it + 8.dp.roundToPx()).coerceIn(0, child.height) }
                                    ?: child.height
                                layout(child.width, height) { child.placeRelative(0, 0) }
                            },
                        state = list,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottom),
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
                            else -> financeDays(days, today, showDates = state.period.interval != FinanceInterval.DAY,
                                inCard = true) { actionId = it.entry.id }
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

@Composable
private fun dayHeading(day: String, today: String): String {
    if (day == today) return stringResource(R.string.finance_today)
    val yesterday = remember(today) { FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day }
    if (day == yesterday) return stringResource(R.string.finance_yesterday)
    if (day.take(4) != today.take(4)) return regionalDate(day)
    val locale = regionalDateLocale()
    return remember(day, locale) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale)
            .format(requireNotNull(LedgerDate.localDate(day)))
    }
}

internal fun LazyListScope.financeDays(
    days: Map<String, List<FinanceRow>>,
    today: String,
    showCategory: Boolean = true,
    showDates: Boolean = true,
    inCard: Boolean = false,
    onClick: (FinanceRow) -> Unit,
) {
    val firstDay = days.keys.firstOrNull()
    days.forEach { (day, rows) ->
        if (showDates) item(day, contentType = "day") {
            val colors = bubbleColors()
            Row(Modifier.fillMaxWidth().padding(top = if (day == firstDay) 8.dp else 14.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(dayHeading(day, today), Modifier.weight(1f), color = colors.muted,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                if (inCard) {
                    val total = remember(rows) { rows.signedTotal() }
                    val sign = when (total.signum()) {
                        1 -> "+"
                        -1 -> "−"
                        else -> ""
                    }
                    Text(sign + total.abs().financeMoney(rows.first().entry.currency),
                        Modifier.testTag("dayTotal-$day").widthIn(max = 180.dp),
                        style = MaterialTheme.typography.bodySmall, fontSize = 12.sp, fontWeight = FontWeight.Normal,
                        color = colors.muted.copy(alpha = .87f), textAlign = TextAlign.End)
                }
            }
        }
        itemsIndexed(rows, key = { _, row -> row.entry.id }, contentType = { _, _ -> "entry" }) { index, row ->
            val colors = bubbleColors()
            val expense = row.category.state == FinanceCategoryState.EXPENSE
            val name = row.category.localizedName()
            val note = row.entry.info?.takeIf { it.isNotBlank() }
            val stackAmount = with(LocalDensity.current) {
                fontScale >= 1.3f && LocalWindowInfo.current.containerSize.width.toDp() < 400.dp
            }
            val amount: @Composable () -> Unit = {
                Text((if (expense) "−" else "+") + row.entry.sum.financeMoney(row.entry.currency),
                    if (stackAmount) Modifier else Modifier.widthIn(max = 162.dp), maxLines = 2,
                    autoSize = TextAutoSize.StepBased(10.sp, 16.sp),
                    color = if (expense) colors.danger else colors.action, fontWeight = FontWeight.Bold)
            }
            val content: @Composable () -> Unit = {
                BubbleListRow(
                    Modifier.clickable { onClick(row) }.padding(horizontal = if (inCard) 0.dp else 12.dp, vertical = 11.dp),
                    leading = { CategoryBadge(row.category) },
                    trailing = if (stackAmount) null else ({ amount() }),
                ) {
                    Text(note ?: name, fontWeight = FontWeight.SemiBold)
                    if (showCategory && note != null) Text(name, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    if (stackAmount) amount()
                }
            }
            if (inCard) {
                Column(Modifier.animateItem()) {
                    content()
                    if (index < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 48.dp), color = colors.border)
                }
            } else BubbleGroupedRow(index, rows.size, Modifier.animateItem(), content)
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
        val locale = regionalDateLocale()
        val percent = remember(locale, row.percent) { java.text.NumberFormat.getInstance(locale).format(row.percent) }
        val share = stringResource(R.string.finance_share_of_total, percent)
        Text(
            if (status == null) share else "$share · $status",
            color = colors.muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}
