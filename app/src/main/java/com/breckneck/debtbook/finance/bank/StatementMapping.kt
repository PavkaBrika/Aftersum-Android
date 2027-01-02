package com.breckneck.debtbook.finance.bank

import android.content.Context
import android.util.AtomicFile
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleListProgress
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.bank.*
import com.breckneck.deptbook.domain.bank.Column as Field
import kotlinx.coroutines.*
import java.io.File

private class Source(
    val names: List<String>,
    val load: (Int, StatementWork) -> StatementTable,
)

private fun source(context: Context, bytes: ByteArray, legacy: Boolean, work: StatementWork): Source {
    require(bytes.isNotEmpty())
    val prefix = String(bytes, 0, minOf(1024, bytes.size), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    if (prefix.startsWith("PK\u0003\u0004")) {
        val workbook = readWorkbook(bytes, work)
        return Source(workbook.names.map { it.masked() }, workbook::sheet)
    }
    val tables = when {
        prefix.startsWith("%PDF-") -> listOf(readBankPdf(context, bytes, work))
        prefix.startsWith("OFXHEADER:", true) || prefix.contains("<OFX>", true) -> readOfx(bytes, work)
        else -> listOf(readDelimited(bytes, legacy, work))
    }
    return Source(tables.map { it.source }) { index, _ -> tables[index] }
}

private class Mapping(val header: Int, val fields: List<Field>, val order: DateOrder) {
    // Only the layout digest and column indexes survive. The file and values never do.
    fun encode(table: StatementTable, account: String, code: String): String =
        listOf(table.profileKey(account, code, header), header, order.name, fields.joinToString(",") { it.name }).joinToString("|")
}

private fun loadMapping(file: AtomicFile, table: StatementTable, account: String, code: String): Mapping? {
    if (table.fixed || !file.baseFile.exists() || file.baseFile.length() > 4096L) return null
    return runCatching {
        val (hash, row, order, names) = file.readFully().decodeToString().split("|")
        val fields = names.split(",").map(Field::valueOf)
        val header = row.toInt()
        if (hash != table.profileKey(account, code, header) || fields.size != table.rows[header].size) null
        else Mapping(header, fields, DateOrder.valueOf(order))
    }.getOrNull()
}

private fun saveMapping(file: AtomicFile, value: String?) {
    if (value == null) {
        file.delete()
        return
    }
    val stream = file.startWrite()
    try {
        stream.write(value.toByteArray())
        file.finishWrite(stream)
    } catch (e: Exception) {
        file.failWrite(stream)
        throw e
    }
}

private fun message(problem: StatementProblem) = when (problem) {
    StatementProblem.DATE -> R.string.bank_date_order
    StatementProblem.ENCODING -> R.string.csv_read_failed
    StatementProblem.AMOUNT -> R.string.csv_error_amount
    StatementProblem.CURRENCY -> R.string.settings_currency
    StatementProblem.SIZE -> R.string.csv_error_size
    StatementProblem.FORMULA -> R.string.bank_formula
    StatementProblem.BALANCE -> R.string.bank_unbalanced
    StatementProblem.MAPPING -> R.string.bank_mapping_hint
    StatementProblem.PDF -> R.string.bank_pdf_unknown
    StatementProblem.LOCKED -> R.string.bank_pdf_locked
    StatementProblem.SCAN -> R.string.bank_pdf_scan
    StatementProblem.FORMAT -> R.string.bank_statement_invalid
}

@Composable
private fun Field.label(): String = when (this) {
    Field.NONE -> stringResource(R.string.first_entry_skip)
    Field.DATE -> stringResource(R.string.date)
    Field.POSTED_DATE -> stringResource(R.string.bank_posted_day)
    Field.AMOUNT -> "± " + stringResource(R.string.sum)
    Field.DEBIT -> "− " + stringResource(R.string.operation_expense)
    Field.CREDIT -> "+ " + stringResource(R.string.operation_income)
    Field.CURRENCY -> stringResource(R.string.settings_currency)
    Field.MERCHANT -> stringResource(R.string.comment)
    Field.STATUS -> stringResource(R.string.bank_statement_status)
    Field.ID -> "ID"
    Field.OWN_TRANSFER_ID -> stringResource(R.string.bank_own_id)
    Field.ORIGINAL -> stringResource(R.string.bank_original) + " · " + stringResource(R.string.sum)
    Field.ORIGINAL_CURRENCY -> stringResource(R.string.bank_original) + " · " + stringResource(R.string.settings_currency)
}

private val clean = Regex("""[\p{Cc}\p{Cf}]""")
private val digits = Regex("""\p{N}""")
private fun String.masked() = take(48).replace(clean, " ").replace(digits, "•")

@Composable
private fun <T> worker(vararg keys: Any?, load: (StatementWork) -> T): Result<T>? = key(keys.asList()) {
    produceState<Result<T>?>(null) {
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(load(StatementWork { ensureActive() }))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: StatementException) {
                Result.failure(e)
            } catch (_: Exception) {
                Result.failure(StatementException(StatementProblem.FORMAT))
            }
        }
    }.value
}

@Composable
internal fun StatementMapping(
    bytes: ByteArray,
    currency: String,
    accountKey: String,
    onReady: (List<BankRow>, String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var legacy by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    val document = worker(bytes, legacy) { source(context, bytes, legacy, it) }
    val source = document?.getOrNull()
    val index = if (source?.names?.size == 1) 0 else selected
    val file = remember(accountKey, currency) { AtomicFile(File(context.noBackupFilesDir, "columns-" + bankKey(accountKey, currency))) }
    val loaded = if (source != null && index in source.names.indices) worker(source, index, accountKey, currency) {
        val table = source.load(index, it)
        table to loadMapping(file, table, accountKey, currency)
    } else null
    val error = (document?.exceptionOrNull() ?: loaded?.exceptionOrNull()) as? StatementException
    val pair = loaded?.getOrNull()
    val table = pair?.first
    var header by rememberSaveable(selected, legacy) { mutableIntStateOf(-1) }
    var roles by rememberSaveable(selected, legacy) { mutableStateOf("") }
    var order by rememberSaveable(selected, legacy) { mutableIntStateOf(-1) }
    var edit by remember { mutableIntStateOf(-1) }
    val row = if (header >= 0) header else pair?.second?.header ?: table?.suggestedHeader ?: 0
    val fields = remember(table, row, roles) {
        if (roles.isNotEmpty()) roles.split(",").map(Field::valueOf)
        else if (header == -1 && pair?.second != null) pair.second!!.fields
        else table?.mapping(row).orEmpty()
    }
    val dateOrder = if (order >= 0) DateOrder.entries[order] else pair?.second?.order ?: DateOrder.REQUIRE_EXPLICIT
    val result = if (table != null) worker(table, row, fields, currency, dateOrder) {
        table.read(row, fields, currency, dateOrder, it)
    } else null
    val parsed = result?.getOrNull()
    val ready = parsed != null && parsed.errors.isEmpty() && parsed.rows.isNotEmpty()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember(table) { mutableStateOf(pair?.second != null) }

    BankPage(stringResource(R.string.bank_columns), "statement_mapping", onBack) {
        if (source != null && source.names.size > 1) {
            if (index == -1) items(source.names.size) { i ->
                BankOption("${i + 1} · " + source.names[i], "select_sheet") { selected = i }
            } else item {
                BankOption("${index + 1} · " + source.names[index], "change_sheet") {
                    selected = -1
                    edit = -1
                }
            }
        }
        if (error != null) {
            item { Text(stringResource(message(error.problem)), color = bubbleColors().danger) }
            if (error.problem == StatementProblem.ENCODING && !legacy) item {
                BankButton("Windows-1251", "change_encoding") { legacy = true }
            }
        } else if (table == null) {
            if (document == null || index >= 0) item { BubbleListProgress() }
        } else {
            if (!table.fixed) {
                item {
                    BankOption(stringResource(R.string.bank_header) + " · ${row + 1}", "select_header",
                        table.rows[row].joinToString(" · ") { it.masked() }.take(90)) {
                        edit = if (edit == -2) -1 else -2
                    }
                }
                if (edit == -2) items(minOf(100, table.rows.size)) { i ->
                    if (i != row) BankOption("${i + 1}", "select_header",
                        table.rows[i].joinToString(" · ") { it.masked() }.take(90)) {
                        header = i
                        roles = table.mapping(i).joinToString(",") { it.name }
                        edit = -1
                    }
                }
                item {
                    val format = when (dateOrder) {
                        DateOrder.DAY_FIRST -> "31/12/2026"
                        DateOrder.MONTH_FIRST -> "12/31/2026"
                        DateOrder.REQUIRE_EXPLICIT -> "2026-12-31"
                    }
                    BankOption(stringResource(R.string.bank_date_order), "select_date_order", format) {
                        order = (dateOrder.ordinal + 1) % DateOrder.entries.size
                    }
                }
                items(fields.size) { i ->
                    val title = table.rows[row][i].masked().ifBlank { "#${i + 1}" }
                    val sample = table.rows.getOrNull(row + 1)?.getOrNull(i)?.masked().orEmpty()
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BankOption(title, "edit_column", fields[i].label() + " · " + sample) {
                            edit = if (edit == i) -1 else i
                        }
                        AnimatedVisibility(edit == i, enter = inlineEnter(), exit = inlineExit) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (field in Field.entries) if (field != fields[i]) {
                                    BankOption(field.label(), "select_column") {
                                        roles = fields.toMutableList().also { it[i] = field }.joinToString(",") { it.name }
                                        edit = -1
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val failure = result?.exceptionOrNull() as? StatementException
            when {
                failure != null -> item { Text(stringResource(message(failure.problem)), color = bubbleColors().danger) }
                parsed == null -> item { BubbleListProgress() }
                else -> {
                    item {
                        Text(stringResource(R.string.csv_operations) + " · ${parsed.rows.size} $currency\n" +
                            stringResource(R.string.bank_skipped) + " · ${parsed.skipped}", color = bubbleColors().ink)
                    }
                    if (ready) item {
                        BankButton(stringResource(R.string.statement_preview), "preview_statement", !saving) {
                            onReady(parsed.rows, table.scope)
                        }
                    } else {
                        item { Text(stringResource(if (parsed.errors.isEmpty()) R.string.csv_error_empty else R.string.csv_errors),
                            color = bubbleColors().danger) }
                        val errors = parsed.errors.entries.take(12)
                        items(errors.size) { i ->
                            Text(stringResource(R.string.csv_error_line, errors[i].key, stringResource(message(errors[i].value))),
                                color = bubbleColors().danger)
                        }
                    }
                    if (!table.fixed && (saved || ready)) item {
                        BankButton(stringResource(if (saved) R.string.bank_mapping_forget else R.string.bank_mapping_save),
                            if (saved) "clear_mapping" else "save_mapping", !saving) {
                            saving = true
                            val value = if (saved) null else Mapping(row, fields, dateOrder).encode(table, accountKey, currency)
                            scope.launch {
                                failed = withContext(Dispatchers.IO) { runCatching { saveMapping(file, value) }.isFailure }
                                if (!failed) saved = !saved
                                saving = false
                            }
                        }
                    }
                    if (failed) item { Text(stringResource(R.string.save_failed_retry), color = bubbleColors().danger) }
                }
            }
        }
    }
}
