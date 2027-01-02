package com.breckneck.deptbook.domain.bank

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.BitSet
import java.util.Locale

const val MAX_STATEMENT_BYTES = 8 * 1024 * 1024
internal const val MAX_ROWS = 50_000
internal const val MAX_COLUMNS = 128
internal const val MAX_CELLS = 600_000
internal const val MAX_CELL_LENGTH = 4096
internal const val INVALID_CELL = "\u0000"

enum class StatementProblem { FORMAT, SIZE, ENCODING, DATE, AMOUNT, CURRENCY, FORMULA, BALANCE, MAPPING, PDF, LOCKED, SCAN }
class StatementException(val problem: StatementProblem) : IllegalArgumentException()
internal fun checkLimit(ok: Boolean) {
    if (!ok) throw StatementException(StatementProblem.SIZE)
}

/** All parsing runs in a worker. Callers supply a cancellation check. */
class StatementWork(private val cancelled: () -> Unit = {}) {
    private val started = System.nanoTime()
    fun check() {
        cancelled()
        checkLimit(System.nanoTime() - started < 30_000_000_000L)
    }
}

enum class Column {
    NONE, DATE, AMOUNT, DEBIT, CREDIT, CURRENCY, MERCHANT, STATUS, ID, ORIGINAL, ORIGINAL_CURRENCY, POSTED_DATE, OWN_TRANSFER_ID
}

class StatementTable(
    val rows: List<List<String>>,
    val scope: String = "",
    val source: String = "",
    val excel1904: Boolean? = null,
    val fixed: Boolean = false,
    internal val numericCells: BitSet = BitSet(),
) {
    init {
        checkLimit(rows.size in 1..MAX_ROWS + 100)
    }
    val suggestedHeader: Int = rows.take(100).indexOfFirst { row ->
        val roles = row.map(::suggestColumn)
        (Column.DATE in roles || Column.POSTED_DATE in roles) &&
            roles.any { it == Column.AMOUNT || it == Column.DEBIT || it == Column.CREDIT }
    }.takeIf { it >= 0 } ?: rows.indexOfFirst { it.size >= 2 }.coerceIn(0, 99)

    fun profileKey(accountKey: String, currency: String, header: Int): String =
        bankKey(listOf("v1", accountKey, currency, scope, header.toString()).plus(rows[header]).joinToString("\u0000"))

    fun mapping(header: Int): List<Column> = rows[header].map(::suggestColumn)
}

private fun suggestColumn(header: String): Column = when (header.trim().lowercase(Locale.ROOT)) {
    "date", "transaction date", "started date", "дата", "дата операции", "дата покупки", "data", "datum", "fecha", "tarih", "дата операції" -> Column.DATE
    "дата платежа", "дата проводки", "completed date", "booking date", "posted date" -> Column.POSTED_DATE
    "amount", "transaction amount", "сумма", "сумма платежа", "valor", "kwota", "betrag", "importe", "tutar", "сума" -> Column.AMOUNT
    "расход", "списание", "списано", "дебет", "debit", "withdrawal", "money out", "débito", "витрати" -> Column.DEBIT
    "приход", "зачисление", "зачислено", "доход", "кредит", "credit", "deposit", "money in", "crédito", "надходження" -> Column.CREDIT
    "валюта", "валюта платежа", "currency", "moeda", "währung", "waluta", "moneda", "para birimi" -> Column.CURRENCY
    "merchant", "description", "payee", "описание", "магазин", "продавец", "название", "опис", "descrição", "título", "title", "описание операции", "descripción" -> Column.MERCHANT
    "статус", "status", "state", "estado" -> Column.STATUS
    "own transfer id", "id перевода между своими счетами" -> Column.OWN_TRANSFER_ID
    "transaction id", "идентификатор операции", "fitid" -> Column.ID
    "сумма операции", "original amount" -> Column.ORIGINAL
    "валюта операции", "original currency" -> Column.ORIGINAL_CURRENCY
    else -> Column.NONE
}

data class StatementResult(
    val rows: List<BankRow>,
    val errors: Map<Int, StatementProblem>,
    val skipped: Int,
)

private val transfer = Regex("""(?i)\b(?:перевод|переказ|transfer|transferência|überweisung|переводом|transferencia|сбп)\b""")
private val refund = Regex("""(?i)\b(?:возврат|повернення|refund|estorno|reembolso)\b""")
private val hold = Regex("""(?i)\b(?:pending|hold|холд|ожидает|авторизация|processando)\b""")
private val reversed = Regex("""(?i)\b(?:отмена|отмен[ёе]н[ао]?|отказ|cancelled|canceled|declined|reversed|reverted|cancelado)\b""")
private val ownReference = Regex("[A-Za-z0-9_.:-]{8,128}")
private val posted = setOf("", "ok", "posted", "completed", "complete", "processed",
    "успешно", "проведена", "выполнена", "завершена", "concluído")
private val total = setOf("total", "итого", "всего", "итог", "saldo", "balance", "остаток")
private val opening = setOf("opening balance", "начальный остаток", "входящий остаток", "saldo inicial")
private val closing = setOf("closing balance", "конечный остаток", "исходящий остаток", "saldo final")
private val whitespace = Regex("""[\s\p{Z}]+""")
private val privateData = Regex("""[\p{N}\p{Cf}\p{Cc}]|\S+@\S+""")

fun statementKind(status: String, description: String): String {
    val words = "$status $description".lowercase(Locale.ROOT)
    return when {
        hold.containsMatchIn(words) -> "hold"
        reversed.containsMatchIn(words) -> "reversal"
        refund.containsMatchIn(words) -> "refund"
        transfer.containsMatchIn(words) -> "transfer"
        status.lowercase(Locale.ROOT) !in posted -> "review"
        else -> "posted"
    }
}

internal fun merchantLabel(value: String): String = value.take(160)
    .replace(privateData, " ").replace(whitespace, " ").trim().take(60)

private fun excelDay(value: String, date1904: Boolean): String? {
    val serial = value.takeIf { it.length in 1..30 }?.toBigDecimalOrNull() ?: return null
    if (serial.scale() !in 0..24 || serial < BigDecimal.ZERO || serial > BigDecimal(2958465)) return null
    val days = serial.toInt()
    if (!date1904 && (days == 60 || days == 0)) return null
    val epoch = if (date1904) "1904-01-01" else if (days < 60) "1899-12-31" else "1899-12-30"
    return LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(epoch) + days * 86_400_000L).takeIf { it.length == 10 }
}

// Local, bounded per import. Reuse parsed values, never collapse row multiplicity.
private inline fun <K, V : Any> MutableMap<K, V>.cached(key: K, parse: () -> V): V =
    this[key] ?: parse().also {
        if (size >= 256) clear()
        this[key] = it
    }

/** Omitted rows are always counted. Malformed data blocks the whole confirmation. */
fun StatementTable.read(
    header: Int,
    mapping: List<Column>,
    currency: String,
    order: DateOrder = DateOrder.REQUIRE_EXPLICIT,
    work: StatementWork = StatementWork(),
): StatementResult {
    val roles = mapping.filter { it != Column.NONE }
    val signed = Column.AMOUNT in roles
    val split = Column.DEBIT in roles || Column.CREDIT in roles
    if (header !in rows.indices || mapping.size != rows[header].size ||
        roles.distinct().size != roles.size || signed == split ||
        (Column.DATE !in roles && Column.POSTED_DATE !in roles) ||
        (Column.ORIGINAL in roles) != (Column.ORIGINAL_CURRENCY in roles) ||
        fixed && (header != 0 || mapping != mapping(0))) throw StatementException(StatementProblem.MAPPING)
    checkLimit(rows.lastIndex - header <= MAX_ROWS)
    val indexes = Column.entries.associateWith(mapping::indexOf)
    if (currency !in statementCurrencyCodes) throw StatementException(StatementProblem.CURRENCY)
    val result = ArrayList<BankRow>(rows.lastIndex - header)
    val dates = hashMapOf<String, String>()
    val prices = hashMapOf<String, BigDecimal>()
    val descriptions = hashMapOf<Pair<String, String>, Pair<String, String>>()
    val errors = linkedMapOf<Int, StatementProblem>()
    var skipped = header
    var start: BigDecimal? = null
    var end: BigDecimal? = null
    var net = BigDecimal.ZERO
    for (index in header + 1 until rows.size) {
        if (index % 128 == 0) work.check()
        val row = rows[index]
        fun field(role: Column) = row.getOrNull(indexes.getValue(role))?.trim().orEmpty()
        fun numeric(role: Column): Boolean {
            val column = indexes.getValue(role)
            return column >= 0 && numericCells[index * MAX_COLUMNS + column]
        }
        fun fail(problem: StatementProblem): Nothing = throw StatementException(problem)
        try {
            if (INVALID_CELL in row) fail(StatementProblem.FORMULA)
            if (row == rows[header] || row.all(String::isBlank)) {
                skipped++
                continue
            }
            val first = row.firstOrNull(String::isNotBlank)?.trim()?.lowercase(Locale.ROOT)
            if ((first in total || first in opening || first in closing) &&
                listOf(Column.DATE, Column.POSTED_DATE).all { field(it).let { date -> date.isBlank() || date.lowercase(Locale.ROOT) == first } }) {
                if (first !in total) {
                    val balance = row.lastOrNull(String::isNotBlank)?.let { parseBankAmount(it, currency) }
                        ?: fail(StatementProblem.BALANCE)
                    if (first in opening && start == null) start = balance
                    else if (first in closing && end == null) end = balance
                    else fail(StatementProblem.BALANCE)
                }
                skipped++
                continue
            }
            if (row.size > mapping.size && row.subList(mapping.size, row.size).any(String::isNotBlank))
                fail(StatementProblem.FORMAT)
            if (Column.CURRENCY in roles && field(Column.CURRENCY).uppercase(Locale.ROOT) != currency)
                fail(StatementProblem.CURRENCY)
            val dateRole = if (field(Column.DATE).isBlank()) Column.POSTED_DATE else Column.DATE
            val rawDay = field(dateRole)
            val day = if (numeric(dateRole) && excel1904 != null) {
                excelDay(rawDay, excel1904) ?: fail(StatementProblem.DATE)
            } else dates.cached(rawDay) { parseBankDay(rawDay, order) ?: fail(StatementProblem.DATE) }
            fun amount(role: Column, code: String = currency): BigDecimal {
                val raw = field(role)
                if (raw.isEmpty()) return BigDecimal.ZERO
                if (numeric(role)) {
                    // OOXML decimal point is never a thousands separator.
                    val number = raw.takeIf { it.length <= 40 }?.toBigDecimalOrNull() ?: fail(StatementProblem.AMOUNT)
                    if (number.scale() !in -20..40) fail(StatementProblem.AMOUNT)
                    return MoneyPolicy.parse(number.stripTrailingZeros().toPlainString(), code) ?: fail(StatementProblem.AMOUNT)
                }
                if (code != currency) return parseBankAmount(raw, code) ?: fail(StatementProblem.AMOUNT)
                return prices.cached(raw) { parseBankAmount(raw, code) ?: fail(StatementProblem.AMOUNT) }
            }
            val value = if (signed) amount(Column.AMOUNT) else {
                val debit = amount(Column.DEBIT)
                val credit = amount(Column.CREDIT)
                if (credit.signum() < 0 || credit.signum() != 0 && debit.signum() != 0) fail(StatementProblem.AMOUNT)
                credit - debit.abs()
            }
            if (value.signum() == 0) fail(StatementProblem.AMOUNT)
            val originalCode = field(Column.ORIGINAL_CURRENCY).uppercase(Locale.ROOT).ifBlank { null }
            if (originalCode != null && originalCode !in statementCurrencyCodes) fail(StatementProblem.CURRENCY)
            val original = originalCode?.let { amount(Column.ORIGINAL, it).abs() }
            if (original?.signum() == 0 || originalCode == null && field(Column.ORIGINAL).isNotEmpty())
                fail(StatementProblem.AMOUNT)
            val merchant = field(Column.MERCHANT)
            // Only an explicitly mapped, shared own-transfer ID column may assert ownership.
            val transfer = field(Column.OWN_TRANSFER_ID).takeUnless { numeric(Column.OWN_TRANSFER_ID) }
                ?.takeIf { ownReference.matches(it) && it.any { c -> c != '0' } }
            val state = field(Column.STATUS)
            val (status, label) = descriptions.cached(merchant to state) {
                statementKind(state, merchant) to merchantLabel(merchant)
            }
            val kind = if (transfer != null && status in setOf("posted", "transfer")) "own" else status
            val id = field(Column.ID).takeUnless { it.isBlank() || numeric(Column.ID) }
            // Shared XLSX strings can reference a long value from every row.
            // Do not expand such values into the observation list.
            if (id != null && id.length > 256) fail(StatementProblem.FORMAT)
            val rowId = id?.takeIf { it != "0" }?.let { "table:$it" }
            if (kind != "hold" && kind != "reversal") net += value
            result += BankRow(day, value.abs(), currency, value.signum() > 0, label,
                rowId, kind, transferRef = transfer?.takeIf { kind == "own" }, originalAmount = original, originalCurrency = originalCode)
        } catch (e: StatementException) {
            errors[index + 1] = e.problem
        }
    }
    if (start != null && end != null && (start + net).compareTo(end) != 0)
        errors[rows.size] = StatementProblem.BALANCE
    return StatementResult(result, errors, skipped)
}

internal fun decode(bytes: ByteArray, charset: Charset): String {
    checkLimit(bytes.size <= MAX_STATEMENT_BYTES)
    val text = try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw StatementException(StatementProblem.ENCODING)
    }
    require('\u0000' !in text)
    return text
}

fun readDelimited(
    bytes: ByteArray,
    windows1251: Boolean = false,
    work: StatementWork = StatementWork(),
): StatementTable {
    val charset = when {
        windows1251 -> charset("windows-1251")
        bytes.size >= 2 && setOf(bytes[0], bytes[1]) == setOf((-1).toByte(), (-2).toByte()) -> Charsets.UTF_16
        else -> Charsets.UTF_8
    }
    val text = decode(bytes, charset)
    val candidates = listOf(';', ',', '\t')
    val sample = text.take(32_768).lineSequence().take(100).toList()
    val delimiter = candidates.maxBy { char ->
        val widths = sample.map { line -> line.count { it == char } }.filter { it > 0 }
        val frequency = widths.groupingBy { it }.eachCount().maxByOrNull { it.value }
        val known = sample.maxOfOrNull { line ->
            line.split(char).count { suggestColumn(it.trim('"')) != Column.NONE }
        } ?: 0
        known * 10_000 + (frequency?.value ?: 0) * 100 + (frequency?.key ?: 0).coerceAtMost(99)
    }
    val rows = mutableListOf<List<String>>()
    val commonValues = hashMapOf<String, String>()
    var row = ArrayList<String>()
    val field = StringBuilder()
    var quoted = false
    var closed = false
    var count = 0
    for (i in 0..text.length) {
        if (i % 8192 == 0) work.check()
        if (i < text.length && text[i] == '\n' && i > 0 && text[i - 1] == '\r') continue
        val c = if (i == text.length || text[i] == '\r') '\n' else text[i]
        when {
            quoted -> if (c == '"') { quoted = false; closed = true } else field.append(c)
            c == delimiter || c == '\n' -> {
                checkLimit(++count <= MAX_CELLS && row.size < MAX_COLUMNS)
                val value = field.toString()
                row += if (value.length <= 64) commonValues.cached(value) { value } else value
                field.setLength(0)
                closed = false
                if (c == '\n') {
                    if (i != text.length || row.size > 1 || row.first().isNotEmpty()) rows += row
                    row = ArrayList()
                    checkLimit(rows.size <= MAX_ROWS + 100)
                }
            }
            c == '"' && closed -> { quoted = true; closed = false; field.append(c) }
            c == '"' && field.isEmpty() -> quoted = true
            c == '"' || closed -> throw StatementException(StatementProblem.FORMAT)
            else -> field.append(c)
        }
        checkLimit(field.length <= MAX_CELL_LENGTH)
    }
    if (quoted || rows.isEmpty()) throw StatementException(StatementProblem.FORMAT)
    return StatementTable(rows)
}
