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
) {
    val errors = csv.errors + boundary?.let { day ->
        csv.operations.filter { it.day >= day }.map { CsvError(it.line, CsvProblem.OVERLAP) }
    }.orEmpty()
    val startDay = csv.operations.minOfOrNull { it.day }
    val endDay = csv.operations.maxOfOrNull { it.day }

    val incomeCount = csv.operations.count { it.amount.signum() > 0 }
    val expenseCount = csv.operations.size - incomeCount
    val incomeTotal = csv.operations.fold(BigDecimal.ZERO) { total, row -> total + row.amount.max(BigDecimal.ZERO) }
    val expenseTotal = csv.operations.fold(BigDecimal.ZERO) { total, row -> total - row.amount.min(BigDecimal.ZERO) }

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
        return CsvPreview(filename, csv, boundary, mapping)
    }

    fun add(preview: CsvPreview, choices: Map<CsvCategory, Int>): CsvCommit = transaction.run {
        val existing = categories.getAllFinanceCategories()
        val checked = preview(preview.filename, preview.csv, existing)
        if (!checked.canAdd(choices) || checked.categories != preview.categories) {
            return@run CsvCommit.Changed(checked)
        }
        val colorUse = existing.groupingBy { it.state to it.color.uppercase() }.eachCount().toMutableMap()
        val categoryIds = checked.categories.mapValues { (key, matches) ->
            when (matches.size) {
                0 -> {
                    val color = categoryColorList.minBy { colorUse[key.direction to it] ?: 0 }
                    val colorKey = key.direction to color
                    colorUse[colorKey] = (colorUse[colorKey] ?: 0) + 1
                    categories.setFinanceCategory(
                        FinanceCategory(
                            name = key.name, state = key.direction, color = color,
                            image = if (key.direction == FinanceCategoryState.INCOME) 0x1F4B0 else 0x1F4DD,
                        ),
                    ).toInt()
                }
                1 -> matches.single().category.id
                else -> choices.getValue(key)
            }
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
