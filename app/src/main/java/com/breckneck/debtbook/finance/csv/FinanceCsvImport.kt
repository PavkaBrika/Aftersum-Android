package com.breckneck.debtbook.finance.csv

import android.content.Context
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.repository.FinanceRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.categoryColorList
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Serializable
import java.math.BigDecimal
import javax.inject.Inject

internal data class CsvCategoryMatch(
    val category: FinanceCategory,
    val label: String,
)

internal class CsvPreview(
    val filename: String,
    val csv: FinanceCsv,
    val boundary: String?,
    val categories: Map<CsvCategory, List<CsvCategoryMatch>>,
    val newCategories: Map<CsvCategory, FinanceCategory>,
) {
    val errors = csv.errors + boundary?.let { day ->
        csv.operations.filter { it.day >= day }.map { CsvError(it.line, CsvProblem.OVERLAP) }
    }.orEmpty()
    val startDay = csv.operations.minOfOrNull { it.day }
    val endDay = csv.operations.maxOfOrNull { it.day }

    val newCategoryIds = newCategories.values.mapTo(mutableSetOf()) { it.id }
    val operationsByDirection = csv.operations.groupBy { it.category.direction }
        .mapValues { (_, rows) -> rows.sortedWith(compareByDescending<CsvOperation> { it.day }.thenByDescending { it.line }) }
    val categoryAmounts = csv.operations.groupingBy { it.category }
        .fold(BigDecimal.ZERO) { amount, row -> amount + row.amount.abs() }
    val incomeCount = operationsByDirection[FinanceCategoryState.INCOME].orEmpty().size
    val expenseCount = operationsByDirection[FinanceCategoryState.EXPENSE].orEmpty().size
    val incomeTotal = categoryAmounts.entries.filter { it.key.direction == FinanceCategoryState.INCOME }.sumOf { it.value }
    val expenseTotal = categoryAmounts.entries.filter { it.key.direction == FinanceCategoryState.EXPENSE }.sumOf { it.value }

    fun resolvedCategories(choices: Map<CsvCategory, Int>): Map<CsvCategory, FinanceCategory?> =
        categories.mapValues { (key, matches) ->
            newCategories[key] ?: matches.singleOrNull()?.category
                ?: matches.firstOrNull { it.category.id == choices[key] }?.category
        }

    fun canAdd(choices: Map<CsvCategory, Int>): Boolean =
        errors.isEmpty() && csv.operations.isNotEmpty() && categories.all { (key, matches) ->
            matches.size <= 1 || matches.any { it.category.id == choices[key] }
        }
}

internal data class CsvImportedPeriod(
    val currency: String,
    val start: String,
    val end: String,
    val direction: FinanceCategoryState,
) : Serializable

internal sealed interface CsvCommit {
    data class Saved(val period: CsvImportedPeriod) : CsvCommit
    data class Changed(val preview: CsvPreview) : CsvCommit
}

internal class FinanceCsvImport(
    private val finances: FinanceRepository,
    private val categories: FinanceCategoryRepository,
    private val transaction: DataTransaction,
    private val categoryLabel: (FinanceCategory) -> String,
) {
    @Inject constructor(
        finances: FinanceRepository,
        categories: FinanceCategoryRepository,
        transaction: DataTransaction,
        @ApplicationContext context: Context,
    ) : this(finances, categories, transaction, { category ->
        GetFinanceCategoryNameInLocalLanguage().execute(category.name, category.state, context)
    })

    fun preview(filename: String, csv: FinanceCsv): CsvPreview =
        preview(filename, csv, categories.getAllFinanceCategories())

    private fun preview(filename: String, csv: FinanceCsv, existing: List<FinanceCategory>): CsvPreview {
        val boundary = csv.currency?.let { currency ->
            finances.getAllFinance().asSequence()
                .filter { normalizeCurrencyCode(it.currency) == currency }
                .minOfOrNull { it.calendarDay ?: LedgerDate.fromDate(it.date) }
        }
        val matches = existing.sortedBy { it.id }.map { CsvCategoryMatch(it, categoryLabel(it)) }
        val byName = matches.flatMap { match ->
            val category = match.category
            listOf(category.name, match.label).map { it.trim() }.distinct().map {
                CsvCategory(it, category.state) to match
            }
        }.groupBy({ it.first }, { it.second })
        val mapping = csv.operations.map { it.category }.distinct().associateWith { key ->
            byName[key].orEmpty()
        }
        val colorUse = existing.groupingBy { it.state to it.color.uppercase() }.eachCount().toMutableMap()
        val existingIds = existing.mapTo(mutableSetOf()) { it.id }
        var previewId = -1
        val newCategories = mapping.filterValues { it.isEmpty() }.keys.associateWith { key ->
            while (previewId in existingIds) previewId--
            val color = categoryColorList.minBy { colorUse[key.direction to it] ?: 0 }
            val colorKey = key.direction to color
            colorUse[colorKey] = (colorUse[colorKey] ?: 0) + 1
            FinanceCategory(
                id = previewId--,
                name = key.name, state = key.direction, color = color,
                image = if (key.direction == FinanceCategoryState.INCOME) 0x1F4B0 else 0x1F4DD,
            )
        }
        return CsvPreview(filename, csv, boundary, mapping, newCategories)
    }

    fun add(preview: CsvPreview, choices: Map<CsvCategory, Int>): CsvCommit = transaction.run {
        val existing = categories.getAllFinanceCategories()
        val checked = preview(preview.filename, preview.csv, existing)
        if (!checked.canAdd(choices) || checked.categories != preview.categories ||
            checked.newCategories != preview.newCategories
        ) {
            return@run CsvCommit.Changed(checked)
        }
        val categoryIds = checked.resolvedCategories(choices).mapValues { (key, category) ->
            val resolved = requireNotNull(category)
            if (key in checked.newCategories) categories.setFinanceCategory(resolved.copy(id = 0)).toInt()
            else resolved.id
        }
        val currency = requireNotNull(checked.csv.currency)
        finances.appendHistoricalFinances(checked.csv.operations.map { row ->
            Finance(
                sum = row.amount.abs(), date = requireNotNull(LedgerDate.localDate(row.day)),
                calendarDay = row.day, info = row.comment, currency = currency,
                financeCategoryId = categoryIds.getValue(row.category),
            )
        })
        val direction = if (checked.expenseCount > 0) FinanceCategoryState.EXPENSE else FinanceCategoryState.INCOME
        CsvCommit.Saved(CsvImportedPeriod(currency, requireNotNull(checked.startDay), requireNotNull(checked.endDay), direction))
    }
}
