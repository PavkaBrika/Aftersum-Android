package com.breckneck.debtbook.finance.csv

import android.content.Context
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.debtbook.finance.util.nameKeys
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.repository.FinanceRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.categoryColorList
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
    val previouslyImported: Boolean,
    val csv: FinanceCsv,
    val categories: Map<CsvCategory, List<CsvCategoryMatch>>,
    val newCategories: Map<CsvCategory, FinanceCategory>,
) {
    val byCurrency = csv.operations.groupBy { it.currency }.mapValues { (_, rows) -> CsvCurrencyPreview(rows) }
    val newCategoryIds = newCategories.values.mapTo(mutableSetOf()) { it.id }

    fun resolvedCategories(choices: Map<CsvCategory, Int>): Map<CsvCategory, FinanceCategory?> =
        categories.mapValues { (key, matches) ->
            newCategories[key] ?: matches.singleOrNull()?.category
                ?: matches.firstOrNull { it.category.id == choices[key] }?.category
        }

    fun canAdd(choices: Map<CsvCategory, Int>): Boolean =
        csv.errors.isEmpty() && csv.operations.isNotEmpty() && categories.all { (key, matches) ->
            matches.size <= 1 || matches.any { it.category.id == choices[key] }
        }
}

internal class CsvCurrencyPreview(operations: List<CsvOperation>) {
    val startDay = operations.minOf { it.day }
    val endDay = operations.maxOf { it.day }
    val operationsByDirection = operations.groupBy { it.category.direction }
        .mapValues { (_, rows) -> rows.sortedWith(compareByDescending<CsvOperation> { it.day }.thenByDescending { it.line }) }
    val categoryAmounts = operations.groupingBy { it.category }
        .fold(BigDecimal.ZERO) { amount, row -> amount + row.amount.abs() }
    val incomeCount = operationsByDirection[FinanceCategoryState.INCOME].orEmpty().size
    val expenseCount = operationsByDirection[FinanceCategoryState.EXPENSE].orEmpty().size
    val incomeTotal = categoryAmounts.entries.filter { it.key.direction == FinanceCategoryState.INCOME }.sumOf { it.value }
    val expenseTotal = categoryAmounts.entries.filter { it.key.direction == FinanceCategoryState.EXPENSE }.sumOf { it.value }
}

internal data class CsvImportedPeriod(
    val currency: String,
    val start: String,
    val end: String,
    val direction: FinanceCategoryState,
) : Serializable

internal sealed interface CsvCommit {
    data class Saved(val periods: List<CsvImportedPeriod>) : CsvCommit
    data class Changed(val preview: CsvPreview) : CsvCommit
}

internal class FinanceCsvImport(
    private val finances: FinanceRepository,
    private val categories: FinanceCategoryRepository,
    private val transaction: DataTransaction,
    private val history: database.BankDao? = null,
    private val categoryLabel: (FinanceCategory) -> String,
) {
    @Inject constructor(
        finances: FinanceRepository,
        categories: FinanceCategoryRepository,
        transaction: DataTransaction,
        @ApplicationContext context: Context,
    ) : this(finances, categories, transaction, database.AppDataBase(context).bankDao(), { category ->
        GetFinanceCategoryNameInLocalLanguage().execute(category, context)
    })

    fun preview(filename: String, csv: FinanceCsv): CsvPreview =
        preview(filename, csv, categories.getAllFinanceCategories())

    private fun preview(filename: String, csv: FinanceCsv, existing: List<FinanceCategory>): CsvPreview {
        val matches = existing.sortedBy { it.id }.map { CsvCategoryMatch(it, categoryLabel(it)) }
        val byName = matches.flatMap { match ->
            match.category.nameKeys { match.label }.map { key -> (match.category.state to key) to match }
        }.groupBy({ it.first }, { it.second })
        val colorUse = existing.groupingBy { it.state to it.color.uppercase() }.eachCount().toMutableMap()
        val existingIds = existing.mapTo(mutableSetOf()) { it.id }
        var previewId = -1
        val mapping = mutableMapOf<CsvCategory, List<CsvCategoryMatch>>()
        val newCategories = mutableMapOf<CsvCategory, FinanceCategory>()
        val staged = mutableMapOf<Pair<FinanceCategoryState, String>, FinanceCategory>()
        csv.operations.map { it.category }.distinct().forEach { key ->
            val draft = FinanceCategory(
                name = key.name, state = key.direction, color = "",
                image = if (key.direction == FinanceCategoryState.INCOME) 0x1F4B0 else 0x1F4DD,
            )
            val keys = draft.nameKeys(categoryLabel).map { key.direction to it }
            val found = keys.flatMap { byName[it].orEmpty() }.distinctBy { it.category.id }.sortedBy { it.category.id }
            mapping[key] = found
            if (found.isNotEmpty()) return@forEach
            val category = keys.firstNotNullOfOrNull(staged::get) ?: run {
                while (previewId in existingIds) previewId--
                val color = categoryColorList.minBy { colorUse[key.direction to it] ?: 0 }
                val colorKey = key.direction to color
                colorUse[colorKey] = (colorUse[colorKey] ?: 0) + 1
                draft.copy(id = previewId--, color = color)
            }
            newCategories[key] = category
            keys.forEach { staged[it] = category }
        }
        val previous = csv.fingerprint?.let { history?.hasDigest(it) } == true
        return CsvPreview(filename, previous, csv, mapping, newCategories)
    }

    fun add(preview: CsvPreview, choices: Map<CsvCategory, Int>, repeatId: String? = null): CsvCommit = transaction.run {
        val existing = categories.getAllFinanceCategories()
        val checked = preview(preview.filename, preview.csv, existing)
        if (!checked.canAdd(choices) || checked.categories != preview.categories ||
            checked.newCategories != preview.newCategories
        ) {
            return@run CsvCommit.Changed(checked)
        }
        checked.csv.fingerprint?.let { fingerprint ->
            val ledger = requireNotNull(history)
            val digest = if (checked.previouslyImported) {
                if (repeatId == null || !preview.previouslyImported) return@run CsvCommit.Changed(checked)
                com.breckneck.deptbook.domain.bank.bankKey(fingerprint, repeatId)
            } else fingerprint
            if (ledger.hasDigest(digest)) return@run CsvCommit.Changed(checked)
            ledger.insertCsvBatch(com.breckneck.deptbook.domain.bank.BankBatch(
                java.util.UUID.randomUUID().toString(), null, digest, "csv", System.currentTimeMillis(),
            ))
        }
        val inserted = mutableMapOf<Int, Int>()
        val categoryIds = checked.resolvedCategories(choices).mapValues { (key, category) ->
            val resolved = requireNotNull(category)
            if (key in checked.newCategories) {
                inserted.getOrPut(resolved.id) { categories.setFinanceCategory(resolved.copy(id = 0)).toInt() }
            } else resolved.id
        }
        finances.appendHistoricalFinances(checked.csv.operations.map { row ->
            Finance(
                sum = row.amount.abs(), date = requireNotNull(LedgerDate.localDate(row.day)),
                calendarDay = row.day, info = row.comment, currency = row.currency,
                financeCategoryId = categoryIds.getValue(row.category),
            )
        })
        if (checked.csv.fingerprint != null) history?.ensureCsvCapacity()
        // The finance screen keeps this range when switching to another imported currency.
        val start = checked.byCurrency.values.minOf { it.startDay }
        val end = checked.byCurrency.values.maxOf { it.endDay }
        CsvCommit.Saved(checked.byCurrency.map { (currency, summary) ->
            val direction = if (summary.expenseCount > 0) FinanceCategoryState.EXPENSE else FinanceCategoryState.INCOME
            CsvImportedPeriod(currency, start, end, direction)
        })
    }
}
