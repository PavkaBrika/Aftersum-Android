package com.breckneck.debtbook.finance.csv

import com.breckneck.debtbook.core.ui.components.isKnownCurrencyCode
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.util.Locale

internal const val CSV_TEMPLATE = """date,amount,currency,category,comment
2026-10-01,15000,RUB,Freelance,
2026-10-10,-2900,RUB,Groceries,
2026-10-31,-340,RUB,Cafe,Coffee
2026-10-31,-340,RUB,Cafe,Coffee
"""
internal const val CSV_MAX_BYTES = 8 * 1024 * 1024
internal const val CSV_MAX_ROWS = 50_000

internal enum class CsvProblem { HEADER, CSV, EMPTY, DATE, AMOUNT, CURRENCY, MIXED_CURRENCY, CATEGORY, COMMENT, OVERLAP, TOO_LARGE }
internal data class CsvError(val line: Int?, val problem: CsvProblem)

internal data class CsvCategory(val name: String, val direction: FinanceCategoryState)
internal data class CsvOperation(
    val line: Int,
    val day: String,
    val amount: BigDecimal,
    val category: CsvCategory,
    val comment: String?,
)
internal data class FinanceCsv(
    val currency: String?,
    val operations: List<CsvOperation>,
    val errors: List<CsvError>,
)

private val header = listOf("date", "amount", "currency", "category")
private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val currencyPattern = Regex("[A-Z]{3}")

internal fun parseFinanceCsv(text: String): FinanceCsv {
    val records = csvRecords(text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')).iterator()
    if (!records.hasNext()) return FinanceCsv(null, emptyList(), listOf(CsvError(null, CsvProblem.EMPTY)))
    val first = records.next()
    val columns = first.fields?.map { it.trim().lowercase(Locale.ROOT) }
    if (columns != header && columns != header + "comment") {
        return FinanceCsv(null, emptyList(), listOf(CsvError(first.line, CsvProblem.HEADER)))
    }
    val columnCount = requireNotNull(columns).size
    val rows = mutableListOf<CsvOperation>()
    val errors = mutableListOf<CsvError>()
    var currency: String? = null
    var count = 0
    while (records.hasNext()) {
        val (line, fields) = records.next()
        if (++count > CSV_MAX_ROWS) return FinanceCsv(null, emptyList(), listOf(CsvError(line, CsvProblem.TOO_LARGE)))
        if (fields == null || fields.size !in 4..columnCount) {
            errors += CsvError(line, CsvProblem.CSV)
            continue
        }
        val (day, rawAmount, code, name) = fields.map(String::trim)
        val comment = fields.getOrNull(4)?.takeUnless(String::isBlank)
        val currencyCode = code.uppercase(Locale.ROOT)
        val validCurrency = currencyPattern.matches(currencyCode) && isKnownCurrencyCode(currencyCode)
        val amount = if (validCurrency) MoneyPolicy.parse(rawAmount, currencyCode) else null
        val problem = when {
            !datePattern.matches(day) || LedgerDate.localDate(day) == null -> CsvProblem.DATE
            !validCurrency -> CsvProblem.CURRENCY
            currency != null && currency != currencyCode -> CsvProblem.MIXED_CURRENCY
            amount == null || amount.signum() == 0 -> CsvProblem.AMOUNT
            name.isBlank() || name.length > 60 || name.any(Char::isISOControl) -> CsvProblem.CATEGORY
            comment != null && comment.length > 10_000 -> CsvProblem.COMMENT
            else -> null
        }
        if (problem != null) {
            errors += CsvError(line, problem)
            continue
        }
        val signedAmount = requireNotNull(amount)
        currency = currencyCode
        val direction = if (signedAmount.signum() < 0) FinanceCategoryState.EXPENSE else FinanceCategoryState.INCOME
        rows += CsvOperation(line, day, signedAmount, CsvCategory(name, direction), comment)
    }
    if (rows.isEmpty() && errors.isEmpty()) errors += CsvError(null, CsvProblem.EMPTY)
    return FinanceCsv(currency, rows, errors)
}

private data class CsvRecord(val line: Int, val fields: List<String>?)
private enum class FieldState { START, UNQUOTED, QUOTED, AFTER_QUOTE, INVALID }

private fun csvRecords(text: String): Sequence<CsvRecord> = sequence {
    val field = StringBuilder()
    val fields = mutableListOf<String>()
    var state = FieldState.START
    var line = 1
    var startLine = 1
    fun finishField() {
        // Six columns are enough to report an invalid column count.
        if (fields.size < 6) fields += field.toString()
        field.setLength(0)
        state = FieldState.START
    }
    fun finishRecord(): CsvRecord? {
        val record = when {
            state == FieldState.INVALID || state == FieldState.QUOTED -> CsvRecord(startLine, null)
            fields.isEmpty() && field.isBlank() && state != FieldState.AFTER_QUOTE -> null
            else -> {
                finishField()
                CsvRecord(startLine, fields.toList())
            }
        }
        fields.clear()
        field.setLength(0)
        state = FieldState.START
        return record
    }
    for (char in text) {
        when {
            char == '\n' && state != FieldState.QUOTED -> {
                finishRecord()?.let { yield(it) }
                startLine = line + 1
            }
            state == FieldState.INVALID -> Unit
            state == FieldState.QUOTED -> {
                if (char == '"') state = FieldState.AFTER_QUOTE else field.append(char)
            }
            char == ',' -> finishField()
            char == '"' && state == FieldState.START -> state = FieldState.QUOTED
            char == '"' && state == FieldState.AFTER_QUOTE -> {
                field.append(char)
                state = FieldState.QUOTED
            }
            char == '"' || state == FieldState.AFTER_QUOTE -> state = FieldState.INVALID
            else -> {
                field.append(char)
                state = FieldState.UNQUOTED
            }
        }
        if (char == '\n') line++
    }
    finishRecord()?.let { yield(it) }
}
