package com.breckneck.debtbook.finance.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.*
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import kotlinx.coroutines.launch

@Composable
internal fun FinancePeriodCaption(period: FinancePeriod, currency: String) {
    Text("${period.label(regionalDateLocale())} · $currency", Modifier.fillMaxWidth().padding(bottom = 12.dp),
        textAlign = TextAlign.Center, color = bubbleColors().muted)
}

@Composable
internal fun FinanceAnalyticsScreen(
    state: FinanceSummary,
    initial: FinanceCategoryState,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    retry: () -> Unit,
    onCategory: (FinanceCategory) -> Unit,
) {
    val pager = rememberPagerState(financeDirections.indexOf(initial)) { financeDirections.size }
    val scope = rememberCoroutineScope()
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.finance_analytics), onBack, hostInsets) },
    ) { padding ->
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val direction = financeDirections[page]
            val totals = state.totalsFor(direction)
            LazyColumn(Modifier.activeFinancePage(page == pager.currentPage).fillMaxSize().testTag("financeCategories-${direction.name}"), contentPadding = padding) {
                item {
                    FinancePeriodCaption(state.period, state.currency)
                    FinanceDirection(financeDirections[pager.targetPage]) {
                        scope.launch { pager.animateScrollToPage(financeDirections.indexOf(it)) }
                    }
                }
                if (state.failed) item {
                    BubbleOutlinedButton(retry) { Text(stringResource(R.string.history_retry)) }
                }
                when {
                    state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    totals.categories.isEmpty() -> item { EmptyFinancePeriod() }
                    else -> {
                        if (totals.total.signum() > 0) item("chart") {
                            key(state.period, state.currency, direction, totals) {
                                AnalyticsChart(totals, state.currency)
                            }
                        }
                        item {
                            BubbleSectionTitle(stringResource(R.string.finance_categories), Modifier.padding(vertical = 8.dp)) {
                                Text(totals.total.financeMoney(state.currency))
                            }
                        }
                        itemsIndexed(totals.categories, key = { _, row -> row.category.id }) { index, row ->
                            BubbleGroupedRow(index, totals.categories.size) {
                                FinanceCategoryRow(row, state.currency, compact = true, onClick = { onCategory(row.category) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AnalyticsChart(totals: FinanceTotals, currency: String) {
    val colors = bubbleColors()
    var expanded by rememberSaveable { mutableStateOf(true) }
    val progress by animateFloatAsState(if (expanded) 1f else 0f, tween(460), label = "Category shares")
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        FinanceSummaryChart(
            totals, BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border),
            expanded, progress, { expanded = !expanded },
            Modifier.size(84.dp + 164.dp * progress), currency,
        )
    }
}
