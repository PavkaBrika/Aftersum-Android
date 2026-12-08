package com.breckneck.debtbook.finance.csv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun FinanceCsvScreen(
    vm: FinanceCsvViewModel,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onPeriod: (CsvImportedPeriod) -> Unit,
) {
    val state by vm.state.collectAsState()
    val review = state as? CsvImportState.Review
    val completion = state as? CsvImportState.Saved
    val saving = review?.saving == true
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::open)
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val exportError = stringResource(R.string.csv_template_failed)
    val template = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try {
                vm.writeTemplate(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(exportError)
            }
        }
    }
    val open = { picker.launch(arrayOf("*/*")) }
    RouteBackHandler(saving) {}
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = {
            BubbleTopBar(stringResource(R.string.csv_title), onBack, hostInsets, backEnabled = !saving)
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomAction = if (completion != null || review?.preview?.errors?.isEmpty() == true) {
            {
                BubbleButton(
                    onClick = { if (completion != null) onPeriod(completion.period) else vm.add() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    enabled = completion != null || (review != null && !saving && review.preview.canAdd(review.choices)),
                ) {
                    Text(stringResource(when {
                        completion != null -> R.string.csv_view_period
                        saving -> R.string.csv_saving
                        else -> R.string.csv_add
                    }))
                }
            }
        } else null,
    ) { padding ->
        key(review?.preview, completion) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (val current = state) {
                    CsvImportState.Start, CsvImportState.ReadFailed -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.csv_intro))
                            if (current == CsvImportState.ReadFailed) CsvNotice(stringResource(R.string.csv_read_failed))
                            BubbleButton(open, Modifier.fillMaxWidth()) { Text(stringResource(R.string.csv_choose)) }
                            OutlinedButton({ template.launch("aftersum-history.csv") }, Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.csv_template))
                            }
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
                                Text(csvPeriod(current.period.start, current.period.end))
                            }
                        }
                    }
                    is CsvImportState.Review -> {
                        val preview = current.preview
                        item {
                            CsvSummary(preview)
                        }
                        if (current.saveFailed) item { CsvNotice(stringResource(R.string.csv_save_failed)) }
                        if (current.reviewChanged) item { Text(stringResource(R.string.csv_changed)) }
                        item {
                            OutlinedButton(open, Modifier.fillMaxWidth(), enabled = !current.saving) {
                                Text(stringResource(R.string.csv_choose_another))
                            }
                        }
                        if (preview.errors.isNotEmpty()) {
                            item { BubbleSectionTitle(stringResource(R.string.csv_errors)) }
                            items(preview.errors) { error ->
                                val reason = stringResource(error.problem.label())
                                CsvNotice(error.line?.let { stringResource(R.string.csv_error_line, it, reason) } ?: reason)
                            }
                        } else {
                            val categoryChanges = preview.categories.filter { (_, matches) -> matches.size != 1 }
                            if (categoryChanges.isNotEmpty()) {
                                item { BubbleSectionTitle(stringResource(R.string.csv_categories)) }
                                items(categoryChanges.entries.toList()) { (key, matches) ->
                                    CsvCategoryReview(key, matches, current.choices[key], !saving, vm::choose)
                                }
                            }
                        }
                        val currency = preview.csv.currency
                        if (currency != null && preview.csv.operations.isNotEmpty()) {
                            item { BubbleSectionTitle(stringResource(R.string.csv_operations)) }
                            items(preview.csv.operations, key = { it.line }) { row ->
                                val matches = preview.categories[row.category].orEmpty()
                                val match = matches.singleOrNull()
                                    ?: matches.firstOrNull { it.category.id == current.choices[row.category] }
                                CsvOperationRow(row, currency, match?.label ?: row.category.name)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CsvSummary(preview: CsvPreview) {
    val currency = preview.csv.currency
    BubbleGroup {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(preview.filename, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (currency != null && preview.startDay != null && preview.endDay != null) {
                Text(stringResource(R.string.csv_file_period, currency, csvPeriod(preview.startDay, preview.endDay)))
                Text(pluralStringResource(
                    R.plurals.csv_income_count, preview.incomeCount, preview.incomeCount, preview.incomeTotal.financeMoney(currency)
                ))
                Text(pluralStringResource(
                    R.plurals.csv_expense_count, preview.expenseCount, preview.expenseCount, preview.expenseTotal.financeMoney(currency)
                ))
            }
            preview.boundary?.let {
                Text(stringResource(R.string.csv_boundary, regionalDate(it)), color = bubbleColors().muted)
            }
        }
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
    BubbleGroup {
        Column(Modifier.padding(14.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${key.name} · $direction", style = MaterialTheme.typography.titleSmall)
            if (matches.isEmpty()) {
                Text(stringResource(R.string.csv_new_category), color = bubbleColors().muted)
            } else {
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
}

@Composable
private fun CsvOperationRow(row: CsvOperation, currency: String, category: String) {
    BubbleGroup {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                (if (row.amount.signum() > 0) "+" else "") + row.amount.financeMoney(currency),
                fontWeight = FontWeight.SemiBold,
            )
            Text("${regionalDate(row.day)} · $category", color = bubbleColors().muted)
            row.comment?.let { Text(it) }
        }
    }
}

@Composable
private fun CsvNotice(message: String) {
    Text(message, color = bubbleColors().danger, style = MaterialTheme.typography.bodyMedium)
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
    CsvProblem.MIXED_CURRENCY -> R.string.csv_error_mixed
    CsvProblem.CATEGORY -> R.string.csv_error_category
    CsvProblem.COMMENT -> R.string.csv_error_comment
    CsvProblem.OVERLAP -> R.string.csv_error_overlap
    CsvProblem.TOO_LARGE -> R.string.csv_error_size
}
