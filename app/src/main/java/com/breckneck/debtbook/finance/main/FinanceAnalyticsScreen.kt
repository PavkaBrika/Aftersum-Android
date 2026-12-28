package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.AdScreen
import com.breckneck.debtbook.core.navigation.InlinePlacement
import com.breckneck.debtbook.core.navigation.adSections
import com.breckneck.debtbook.core.navigation.rememberInlineBanner
import com.breckneck.debtbook.core.ui.components.*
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
    onCategory: (FinanceCategory) -> Unit,
) {
    val pager = rememberPagerState(financeDirections.indexOf(requireNotNull(state.direction))) { financeDirections.size }
    val scope = rememberCoroutineScope()
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.finance_analytics), onBack, hostInsets, subtitle = state.currency) },
    ) { padding ->
        val layout = LocalLayoutDirection.current
        val density = LocalDensity.current
        val stackAmounts = with(density) { LocalWindowInfo.current.containerSize.width.toDp() < 340.dp * fontScale }
        var headerHeight by remember { mutableIntStateOf(0) }
        val activePage = pager.settledPage
        val after = InlinePlacement.categories(state.totalsFor(financeDirections[activePage]).categories.size)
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
                val totals = state.totalsFor(direction)
                LazyColumn(
                    Modifier.activeFinancePage(page == pager.currentPage).fillMaxSize()
                        .testTag("financeCategories-${direction.name}"),
                    state = key(state.period) { rememberLazyListState() },
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                ) {
                    if (state.failed) item {
                        BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) }
                    }
                    when {
                        state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        totals.categories.isEmpty() -> item { EmptyFinancePeriod() }
                        else -> {
                            if (totals.total.signum() > 0) item("chart") {
                                key(state.period, state.currency, direction, totals) {
                                    AnalyticsChart(totals, state.currency, Modifier.fillMaxWidth().padding(top = 12.dp))
                                }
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
                                        FinanceCategoryRow(row, state.currency, compact = true, stackAmount = stackAmounts) {
                                            onCategory(row.category)
                                        }
                                    }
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
