package com.breckneck.debtbook.finance.csv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.finance.rememberFinanceTracking
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.FinanceDirection
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.financeOverviewTabColors
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.debtbook.finance.main.CategoryTotal
import com.breckneck.debtbook.finance.main.FinanceCategoryRow
import com.breckneck.debtbook.finance.main.FinanceOverview
import com.breckneck.debtbook.finance.main.FinanceSummaryChart
import com.breckneck.debtbook.finance.main.FinanceTotals
import com.breckneck.debtbook.finance.main.summarizeCategoryAmounts
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.math.BigDecimal

@Composable
internal fun FinanceCsvScreen(
    vm: FinanceCsvViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    analytics: EntryAnalytics? = null,
    onPeriod: (CsvImportedPeriod) -> Unit,
) {
    val state by vm.state.collectAsState()
    val review = state as? CsvImportState.Review
    val completion = state as? CsvImportState.Saved
    val currencies = remember(review?.preview, completion) {
        review?.preview?.byCurrency?.keys?.toList() ?: completion?.periods.orEmpty().map { it.currency }
    }
    var chosenCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    val currency = chosenCurrency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val summary = currency?.let { review?.preview?.byCurrency?.get(it) }
    val period = completion?.periods?.firstOrNull { it.currency == currency }
    val saving = review?.saving == true
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::open)
    }
    val open = { picker.launch(arrayOf("*/*")) }
    var confirming by rememberSaveable(review?.preview) { mutableStateOf(false) }
    val active = LocalRouteActive.current
    val repeat = review?.preview?.previouslyImported == true
    val canAdd = review != null && !saving && review.preview.canAdd(review.choices)
    val tracking = analytics?.let { rememberFinanceTracking(it, EntryScreen.CSV_PREVIEW, active && !confirming) }
    if (confirming && repeat) {
        val dialog = analytics?.let { rememberFinanceTracking(it, EntryScreen.CSV_REPEAT, active) }
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.bank_repeated), dialog?.visible() ?: Modifier) },
            text = { Text(stringResource(R.string.csv_duplicates_notice)) },
            dismissButton = {
                TextButton(onClick = {
                    if (active && confirming) {
                        confirming = false
                        dialog?.pressed(EntryAction.CANCEL_CSV_REPEAT)
                    }
                }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = { BubbleButton({
                if (active && confirming && canAdd) {
                    confirming = false
                    dialog?.pressed(EntryAction.CONFIRM_CSV_REPEAT)
                    vm.add(repeat = true)
                }
            }, enabled = canAdd) { Text(stringResource(R.string.bank_repeat_csv)) } },
        )
    }
    RouteBackHandler(saving) {}
    BubbleScaffold(
        hostInsets = hostInsets,
        modifier = tracking?.visible() ?: Modifier,
        topBar = {
            BubbleTopBar(stringResource(R.string.csv_preview_title), onBack, hostInsets, backEnabled = !saving) { diameter ->
                if (review != null && review.preview.csv.errors.isEmpty()) {
                    BubbleIconButton(open, enabled = !saving, diameter = diameter, containerColor = bubbleColors().headerBubble) {
                        Icon(Icons.Outlined.FileUpload, stringResource(R.string.csv_choose_another))
                    }
                } else {
                    Spacer(Modifier.size(diameter))
                }
            }
        },
        bottomAction = if (period != null || review?.preview?.csv?.errors?.isEmpty() == true) {
            {
                BubbleButton(
                    onClick = {
                        if (period != null) onPeriod(period)
                        else if (repeat) {
                            if (active && !confirming && canAdd) {
                                confirming = true
                                tracking?.pressed(EntryAction.REQUEST_CSV_REPEAT)
                            }
                        } else vm.add()
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)
                        .then(tracking?.visible(EntryAction.REQUEST_CSV_REPEAT, repeat && canAdd) ?: Modifier),
                    enabled = period != null || canAdd,
                ) {
                    Text(stringResource(when {
                        period != null -> R.string.csv_view_period
                        saving -> R.string.csv_saving
                        currencies.size > 1 -> R.string.csv_add_all
                        else -> R.string.csv_add
                    }))
                }
            }
        } else null,
    ) { padding ->
        key(review?.preview, completion) {
            var direction by rememberSaveable(currency) {
                mutableStateOf(if (summary?.expenseCount == 0) FinanceCategoryState.INCOME else FinanceCategoryState.EXPENSE)
            }
            val resolved = remember(review?.preview, review?.choices) {
                review?.preview?.resolvedCategories(review.choices).orEmpty()
            }
            val totals = remember(summary, resolved, direction) {
                val amounts = mutableMapOf<FinanceCategory, BigDecimal>()
                summary?.categoryAmounts?.forEach { (key, amount) ->
                    val category = resolved[key]
                    if (category != null && category.state == direction) {
                        amounts[category] = (amounts[category] ?: BigDecimal.ZERO) + amount
                    }
                }
                summarizeCategoryAmounts(amounts.map { (category, amount) -> CategoryTotal(category, amount) })
            }
            LazyColumn(
                Modifier.fillMaxSize().testTag("csvPreviewList"),
                contentPadding = padding,
            ) {
                when (val current = state) {
                    CsvImportState.ReadFailed -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CsvNotice(stringResource(R.string.csv_read_failed))
                            BubbleButton(open, Modifier.fillMaxWidth()) { Text(stringResource(R.string.csv_choose_another)) }
                        }
                    }
                    CsvImportState.Loading -> item {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.csv_loading), Modifier.padding(top = 8.dp))
                    }
                    is CsvImportState.Saved -> item {
                        BubbleGroup {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                BubbleSectionTitle(stringResource(R.string.csv_saved))
                                period?.let {
                                    Text(csvPeriod(it.start, it.end))
                                    if (currencies.size > 1) {
                                        CsvCurrencySelector(currencies, it.currency) { chosenCurrency = it }
                                    }
                                }
                            }
                        }
                    }
                    is CsvImportState.Review -> csvReviewItems(
                        current, currency, summary, direction, { direction = it }, resolved, totals, open, vm::choose,
                    ) {
                        if (currency != null && currencies.size > 1) {
                            CsvCurrencySelector(currencies, currency, enabled = !saving) { chosenCurrency = it }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.csvReviewItems(
    review: CsvImportState.Review,
    currency: String?,
    summary: CsvCurrencyPreview?,
    direction: FinanceCategoryState,
    selectDirection: (FinanceCategoryState) -> Unit,
    resolved: Map<CsvCategory, FinanceCategory?>,
    totals: FinanceTotals,
    open: () -> Unit,
    choose: (CsvCategory, Int) -> Unit,
    currencySelector: @Composable () -> Unit,
) {
    val preview = review.preview
    item {
        CsvReviewHeading(preview, review.reviewChanged, currency, summary, currencySelector)
    }
    if (preview.csv.errors.isNotEmpty()) {
        item { BubbleSectionTitle(stringResource(R.string.csv_errors), Modifier.padding(top = 16.dp, bottom = 8.dp)) }
        item { CsvChooseAnother(open) }
        items(preview.csv.errors) { error ->
            val reason = stringResource(error.problem.label())
            CsvNotice(error.line?.let { stringResource(R.string.csv_error_line, it, reason) } ?: reason)
        }
        return
    }
    if (currency == null || summary == null) return

    item {
        Box(Modifier.padding(top = 16.dp)) {
            FinanceOverview(
                currency, summary.incomeTotal, summary.expenseTotal, onCurrencyClick = null,
                showBreakdown = true, title = stringResource(R.string.csv_balance_title),
            )
        }
    }
    if (review.saveFailed) item { CsvNotice(stringResource(R.string.csv_save_failed)) }

    val ambiguous = preview.categories.filterValues { it.size > 1 }.entries.toList()
    if (ambiguous.isNotEmpty()) {
        items(ambiguous) { (key, matches) ->
            CsvCategoryReview(key, matches, review.choices[key], !review.saving, choose)
        }
    }

    item {
        Box(Modifier.padding(top = 12.dp)) {
            FinanceDirection(
                direction, enabled = !review.saving,
                activeColors = financeOverviewTabColors(direction),
                select = selectDirection,
            )
        }
    }
    val operations = summary.operationsByDirection[direction].orEmpty()
    val categoriesResolved = summary.categoryAmounts.keys.none { it.direction == direction && resolved[it] == null }
    val amount = if (direction == FinanceCategoryState.EXPENSE) summary.expenseTotal else summary.incomeTotal
    item(key = "direction-$currency") {
        CsvFinanceDirectionSummary(direction, currency, summary.startDay, summary.endDay, amount, totals.takeIf { categoriesResolved })
    }

    if (categoriesResolved && totals.categories.isNotEmpty()) {
        item { BubbleSectionTitle(stringResource(R.string.categories), Modifier.padding(top = 16.dp, bottom = 6.dp)) }
        itemsIndexed(totals.categories, key = { _, row -> "category-${row.category.id}" }) { index, row ->
            BubbleGroupedRow(index, totals.categories.size) {
                FinanceCategoryRow(
                    row, currency, compact = true,
                    status = if (row.category.id in preview.newCategoryIds) stringResource(R.string.csv_new_category) else null,
                )
            }
        }
    }

    item {
        BubbleSectionTitle(stringResource(R.string.csv_operations), Modifier.padding(top = 16.dp, bottom = 6.dp)) {
            Text(operations.size.toString(), color = bubbleColors().muted)
        }
    }
    if (operations.isEmpty()) {
        item { Text(stringResource(R.string.finance_empty_period), color = bubbleColors().muted) }
    }
    itemsIndexed(operations, key = { _, row -> "operation-${row.line}" }) { index, row ->
        val category = resolved[row.category]?.localizedName() ?: row.category.name
        val day = regionalDate(row.day)
        BubbleGroupedRow(index, operations.size) {
            val colors = bubbleColors()
            BubbleListRow(
                Modifier.padding(12.dp),
                leading = {
                    Icon(Icons.AutoMirrored.Outlined.Notes, null,
                        Modifier.background(colors.fill, CircleShape).padding(6.dp).size(16.dp))
                },
                trailing = { Text(row.amount.abs().financeMoney(currency), fontWeight = FontWeight.SemiBold) },
            ) {
                Text(row.comment ?: category, fontWeight = FontWeight.Bold)
                Text(if (row.comment == null) day else "$day · $category",
                    color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CsvReviewHeading(
    preview: CsvPreview,
    changed: Boolean,
    currency: String?,
    summary: CsvCurrencyPreview?,
    currencySelector: @Composable () -> Unit,
) {
    val colors = bubbleColors()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (preview.csv.errors.isEmpty()) {
            BubbleSectionTitle(stringResource(if (changed) R.string.csv_changed else R.string.csv_review_hint))
        }
        Text(preview.filename, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        currencySelector()
        if (currency != null && summary != null) {
            val income = pluralStringResource(R.plurals.csv_income_count, summary.incomeCount, summary.incomeCount)
            val expense = pluralStringResource(R.plurals.csv_expense_count, summary.expenseCount, summary.expenseCount)
            Text("$currency · $income · $expense", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (preview.csv.errors.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(20.dp))
                    Text(
                        stringResource(R.string.csv_duplicates_notice),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun CsvCurrencySelector(
    currencies: List<String>,
    selected: String,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(currencies, key = { it }) { currency ->
            BubbleFilterChip(
                selected = currency == selected,
                onClick = { onSelect(currency) },
                label = currency,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun CsvFinanceDirectionSummary(
    direction: FinanceCategoryState,
    currency: String,
    start: String,
    end: String,
    amount: BigDecimal,
    totals: FinanceTotals?,
) {
    val colors = bubbleColors()
    val palette = BubbleBalancePalette(colors.paper, colors.ink, colors.muted, colors.border)
    var sharesOpen by rememberSaveable(direction) { mutableStateOf(false) }
    val progress by animateFloatAsState(if (sharesOpen) 1f else 0f, tween(460), label = "CSV category shares")
    val density = LocalDensity.current
    val windowHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val compact = windowHeight < 720.dp || density.fontScale >= 1.3f
    BubbleBalanceCard(
        title = stringResource(if (direction == FinanceCategoryState.EXPENSE) R.string.expenses else R.string.revenues),
        balance = amount.moneyLabel(currency),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("csvDirectionSummary"),
        balanceValue = amount,
        palette = palette,
        artwork = totals?.takeIf { it.categories.isNotEmpty() }?.let { summary ->
            { modifier ->
                FinanceSummaryChart(summary, palette, sharesOpen, progress, { sharesOpen = !sharesOpen }, modifier)
            }
        },
        artworkExpansion = progress,
        size = if (compact) BubbleBalanceCardSize.Compact else BubbleBalanceCardSize.Regular,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.DateRange, null, Modifier.size(16.dp), tint = colors.muted)
            Text(csvPeriod(start, end), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}

@Composable
private fun CsvChooseAnother(open: () -> Unit) {
    BubbleOutlinedButton(open, Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(stringResource(R.string.csv_choose_another))
    }
}

@Composable
private fun CsvCategoryReview(
    key: CsvCategory,
    matches: List<CsvCategoryMatch>,
    selected: Int?,
    enabled: Boolean,
    onSelect: (CsvCategory, Int) -> Unit,
) {
    val direction = stringResource(
        if (key.direction == FinanceCategoryState.INCOME) R.string.revenues else R.string.expenses,
    )
    BubbleGroup(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(14.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${key.name} · $direction", style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.csv_pick_category), color = bubbleColors().muted)
            matches.forEach { match ->
                val active = selected == match.category.id
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                        selected = active, enabled = enabled, role = Role.RadioButton,
                        onClick = { onSelect(key, match.category.id) },
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = active, onClick = null, enabled = enabled)
                    CategoryBadge(match.category)
                    Column {
                        Text(stringResource(R.string.csv_category_option, match.label, match.category.id))
                        if (match.category.archived) Text(stringResource(R.string.csv_archived_category), color = bubbleColors().muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun CsvNotice(message: String) {
    Text(message, Modifier.padding(vertical = 4.dp), color = bubbleColors().danger, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun csvPeriod(start: String, end: String) =
    if (start == end) regionalDate(start) else "${regionalDate(start)} – ${regionalDate(end)}"

private fun CsvProblem.label(): Int = when (this) {
    CsvProblem.HEADER -> R.string.csv_error_header
    CsvProblem.CSV -> R.string.csv_error_format
    CsvProblem.EMPTY -> R.string.csv_error_empty
    CsvProblem.DATE -> R.string.csv_error_date
    CsvProblem.AMOUNT -> R.string.csv_error_amount
    CsvProblem.CURRENCY -> R.string.csv_error_currency
    CsvProblem.CATEGORY -> R.string.csv_error_category
    CsvProblem.COMMENT -> R.string.csv_error_comment
    CsvProblem.TOO_LARGE -> R.string.csv_error_size
}
