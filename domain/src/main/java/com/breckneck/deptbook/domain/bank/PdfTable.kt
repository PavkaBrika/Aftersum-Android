package com.breckneck.deptbook.domain.bank

import java.math.BigDecimal
import java.util.Locale

private val headers = setOf(
    "date description amount currency balance",
    "дата описание сумма валюта остаток",
    "data descrição valor moeda saldo",
)
private val openingBalance = Regex("""(?:opening balance|начальный остаток|saldo inicial) (\S+)""")
private val closingBalance = Regex("""(?:closing balance|конечный остаток|saldo final) (\S+)""")
private val spacing = Regex("""[\s\p{Z}]+""")
private val details = Regex("""(\S+) (.{1,300}) ([+−-]?\d{1,18}(?:[.,]\d{1,4})?) ([A-Z]{3}) (\S+)""")

/** Narrow text profile. Every line must be explained and each running balance
 * must agree, including across page breaks. Never infer tables from loose numbers. */
fun readPdfTable(pages: List<List<String>>, work: StatementWork = StatementWork()): StatementTable {
    val rows = mutableListOf(listOf("Date", "Description", "Amount", "Currency"))
    var opening: String? = null
    var running: BigDecimal? = null
    var closed = false
    var currency: String? = null
    fun unsupported(): Nothing = throw StatementException(StatementProblem.PDF)
    fun mismatch(): Nothing = throw StatementException(StatementProblem.BALANCE)
    for (page in pages) {
        var header = false
        var canContinue = false
        for (raw in page) {
            work.check()
            checkLimit(raw.length <= MAX_CELL_LENGTH && rows.size <= 10_001)
            val line = raw.replace(spacing, " ").trim()
            if (line.isEmpty()) continue
            if (closed) unsupported()
            val lower = line.lowercase(Locale.ROOT)
            val start = openingBalance.matchEntire(lower)
            val end = closingBalance.matchEntire(lower)
            val match = details.matchEntire(line)
            when {
                start != null && opening == null -> opening = start.groupValues[1]
                lower in headers && !header -> header = true
                !header || opening == null -> unsupported()
                end != null -> {
                    val amount = parseBankAmount(end.groupValues[1], currency ?: unsupported()) ?: unsupported()
                    if (running?.compareTo(amount) != 0) mismatch()
                    closed = true
                }
                match != null -> {
                    val (date, merchant, amount, code, balance) = match.destructured
                    if (currency != null && currency != code) unsupported()
                    currency = code
                    val previous = running ?: parseBankAmount(opening, code) ?: unsupported()
                    val change = parseBankAmount(amount, code) ?: unsupported()
                    val actual = parseBankAmount(balance, code) ?: unsupported()
                    if ((previous + change).compareTo(actual) != 0) mismatch()
                    rows += listOf(date, merchant, amount, code)
                    running = actual
                    canContinue = true
                }
                canContinue && line.length <= 100 && line.none(Char::isDigit) -> {
                    val row = rows.last().toMutableList()
                    row[1] += " $line"
                    rows[rows.lastIndex] = row
                    canContinue = false
                }
                else -> unsupported()
            }
        }
        if (!header) unsupported()
    }
    if (!closed || rows.size < 2) unsupported()
    return StatementTable(rows, fixed = true)
}
