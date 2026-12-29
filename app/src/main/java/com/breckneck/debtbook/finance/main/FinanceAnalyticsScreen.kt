package com.breckneck.debtbook.finance.main

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import kotlinx.coroutines.launch

@Composable
internal fun FinanceAnalyticsScreen(
    state: FinanceSummary,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    retry: () -> Unit,
    onStep: (Int) -> Unit,
    onPeriod: (FinancePeriod) -> Unit,
    weeks: List<AnalyticsWeek>,
    analytics: EntryAnalytics,
    active: Boolean,
    onCategory: (FinanceCategory, FinancePeriod) -> Unit,
) {
    val pager = rememberPagerState(financeDirections.indexOf(requireNotNull(state.direction))) { financeDirections.size }
    val scope = rememberCoroutineScope()
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var weekly by rememberSaveable { mutableStateOf(false) }
    var weekStart by rememberSaveable(state.period) { mutableStateOf<String?>(null) }
    val week = remember(weekly, weekStart, weeks) {
        if (weekly && weekStart != null) weeks.firstOrNull { it.period.day == weekStart } else null
    }
    // Reset both selections on period changes, including the off-screen pager page.
    val rings = financeDirections.map { rememberRingSelection(state.period, state.currency, it) }
    val locale = regionalDateLocale()
    val tracking = rememberFinanceTracking(
        analytics, EntryScreen.FINANCE_ANALYTICS, active && !choosingPeriod && !pager.isScrollInProgress,
    )
    val hasEntries = state.selection.days.isNotEmpty()
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = {
            BubbleTopBar(
                stringResource(R.string.finance_analytics), onBack, hostInsets,
                modifier = tracking.visible(), subtitle = state.currency,
            ) { size ->
                ChartSwitch(weekly, hasEntries, size, tracking) { weekly = !weekly }
            }
        },
    ) { padding ->
        val layout = LocalLayoutDirection.current
        val density = LocalDensity.current
        val stackAmounts = with(density) { LocalWindowInfo.current.containerSize.width.toDp() < 340.dp * fontScale }
        var headerHeight by remember { mutableIntStateOf(0) }
        val activePage = pager.settledPage
        fun totalsFor(page: Int) = financeDirections[page].let { week?.totalsFor(it) ?: state.totalsFor(it) }
        val after = InlinePlacement.categories(totalsFor(activePage).categories.size)
        val banner = rememberInlineBanner(
            AdScreen.Analytics, padding,
            eligible = !state.loading && !state.failed && after != null,
            topOverlay = with(density) { headerHeight.toDp() },
        )
        Column(Modifier.fillMaxSize().padding(
            start = padding.calculateStartPadding(layout), end = padding.calculateEndPadding(layout),
            top = padding.calculateTopPadding(),
        )) {
            Column(Modifier.onSizeChanged { headerHeight = it.height }) {
                FinancePeriodControls(state.period, onStep, { choosingPeriod = true }, onPeriod)
                Spacer(Modifier.height(8.dp))
                FinanceDirection(financeDirections[pager.targetPage]) {
                    scope.launch { pager.animateScrollToPage(financeDirections.indexOf(it)) }
                }
            }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val direction = financeDirections[page]
                val totals = totalsFor(page)
                val full = state.totalsFor(direction)
                val pageTracking = tracking.forPage(page == activePage)
                LazyColumn(
                    Modifier.activeFinancePage(page == pager.currentPage).fillMaxSize()
                        .testTag("financeCategories-${direction.name}"),
                    state = key(state.period, weekly) { rememberLazyListState() },
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                ) {
                    if (state.failed) item {
                        BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) }
                    }
                    if (state.loading) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        return@LazyColumn
                    }
                    if (hasEntries && (weekly || full.total.signum() > 0)) item("chart") {
                        AnimatedContent(
                            targetState = weekly,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            transitionSpec = {
                                (fadeIn(tween(180)) + scaleIn(tween(210), .96f)) togetherWith
                                    (fadeOut(tween(130)) + scaleOut(tween(150), .96f))
                            }, label = "Analytics chart",
                        ) { byWeek ->
                            val chartTracking = pageTracking.forPage(byWeek == weekly)
                            if (byWeek) {
                                AnalyticsWeeklyChart(
                                    weeks, week, state.currency,
                                    onSelect = { weekStart = it?.period?.day },
                                    tracking = chartTracking, modifier = Modifier.fillMaxWidth(),
                                )
                            } else if (full.total.signum() > 0) {
                                AnalyticsChart(
                                    full, state.currency, chartTracking,
                                    onCategory = { onCategory(it, state.period) },
                                    modifier = Modifier.fillMaxWidth(), selection = rings[page],
                                )
                            }
                        }
                    }
                    if (totals.categories.isEmpty()) {
                        item { EmptyFinancePeriod() }
                        return@LazyColumn
                    }
                    item {
                        val total: @Composable () -> Unit = {
                            Text(
                                totals.total.financeMoney(state.currency), fontWeight = FontWeight.SemiBold,
                                maxLines = 1, autoSize = MaxFirstTextAutoSize(8.sp, 16.sp),
                            )
                        }
                        Column(Modifier.padding(vertical = 8.dp)) {
                            BubbleSectionTitle(
                                stringResource(R.string.finance_categories),
                                trailing = if (stackAmounts) null else total,
                            )
                            if (stackAmounts) total()
                        }
                    }
                    adSections(totals.categories.size, after, if (page == activePage) banner else null) { start, count ->
                        items(count, key = { totals.categories[start + it].category.id }) { index ->
                            val row = totals.categories[start + index]
                            BubbleGroupedRow(index, count) {
                                val preciseShare = remember(row, totals.total, locale) {
                                    row.smallShareLabel(totals.total, locale)
                                }
                                FinanceCategoryRow(
                                    row, state.currency, compact = true, stackAmount = stackAmounts,
                                    shareNumber = preciseShare,
                                ) {
                                    onCategory(row.category, week?.period ?: state.period)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (choosingPeriod) {
        FinancePeriodSheet(state.period, onApply = {
            onPeriod(it)
            choosingPeriod = false
        }, onDismiss = { choosingPeriod = false })
    }
}


@Composable
private fun ChartSwitch(
    weekly: Boolean,
    hasEntries: Boolean,
    size: Dp,
    tracking: FinanceTracking,
    onToggle: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val action = if (weekly) EntryAction.SHOW_RING_CHART else EntryAction.SHOW_WEEKLY_CHART
    BubbleIconButton(
        onClick = {
            tracking.pressed(action)
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onToggle()
        },
        modifier = tracking.visible(action, hasEntries),
        enabled = hasEntries, diameter = size, containerColor = bubbleColors().headerBubble,
    ) {
        AnimatedContent(weekly, transitionSpec = {
            (scaleIn(tween(180), .7f) + fadeIn()) togetherWith (scaleOut(tween(130), .7f) + fadeOut())
        }, label = "Chart switch") { showRing ->
            Icon(
                if (showRing) Icons.Rounded.DonutLarge else Icons.Rounded.BarChart,
                stringResource(if (showRing) R.string.finance_chart_ring else R.string.finance_chart_weekly),
                tint = if (hasEntries) bubbleColors().action else bubbleColors().muted.copy(alpha = .5f),
            )
        }
    }
}
