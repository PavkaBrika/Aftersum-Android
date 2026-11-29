package com.breckneck.debtbook.debt.reminders

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.util.LedgerDate

internal class DebtDateInputFormat(localizedPattern: String) {
    val pattern = localizedPattern
        .filter { it in "dMy/.-" }
        .replace(Regex("d+"), "dd")
        .replace(Regex("M+"), "MM")
        .replace(Regex("y+"), "yyyy")
        .removeSuffix(".")
        .replace(Regex("(?<=d)(?=[My])|(?<=M)(?=[dy])|(?<=y)(?=[dM])"), "/")
    val separators = pattern.indices.filter { pattern[it] !in "dMy" }
    private val fields = pattern.filter { it in "dMy" }

    fun digits(day: String): String {
        val parts = mapOf('y' to day.substring(0, 4), 'M' to day.substring(5, 7), 'd' to day.substring(8, 10))
        return fields.toSet().joinToString("") { parts.getValue(it) }
    }

    fun validate(input: String, years: IntRange, minDay: String?, maxDay: String?): DebtDateInputResult {
        val raw = input.trim()
        if (raw.isEmpty() || (raw.length < fields.length && raw.all(Char::isDigit))) {
            return DebtDateInputResult.Incomplete
        }
        val digits = when {
            raw.length == fields.length && raw.all(Char::isDigit) -> raw
            raw.length == pattern.length && raw.indices.all {
                if (pattern[it] in "dMy") raw[it].isDigit() else raw[it] == pattern[it]
            } -> raw.filter(Char::isDigit)
            else -> return DebtDateInputResult.Format
        }.map { '0' + it.digitToInt() }.joinToString("")
        val year = digits.substring(fields.indexOf('y'), fields.indexOf('y') + 4)
        val month = digits.substring(fields.indexOf('M'), fields.indexOf('M') + 2)
        val day = digits.substring(fields.indexOf('d'), fields.indexOf('d') + 2)
        val iso = LedgerDate.canonical("$year-$month-$day") ?: return DebtDateInputResult.Nonexistent
        if (year.toInt() !in years || (minDay != null && iso < minDay) || (maxDay != null && iso > maxDay)) {
            return DebtDateInputResult.OutOfRange
        }
        return DebtDateInputResult.Day(iso)
    }
}

internal sealed interface DebtDateInputResult {
    data class Day(val iso: String) : DebtDateInputResult
    data object Incomplete : DebtDateInputResult
    data object Format : DebtDateInputResult
    data object Nonexistent : DebtDateInputResult
    data object OutOfRange : DebtDateInputResult
}

@Composable
internal fun DebtDateInputField(
    state: TextFieldState,
    format: DebtDateInputFormat,
    result: DebtDateInputResult,
    enabled: Boolean,
) {
    val colors = bubbleColors()
    val message = when (result) {
        DebtDateInputResult.Format -> stringResource(R.string.debt_date_input_format, format.pattern)
        DebtDateInputResult.Nonexistent -> stringResource(R.string.debt_date_input_nonexistent)
        DebtDateInputResult.OutOfRange -> stringResource(R.string.debt_date_input_range)
        else -> null
    }
    val transformation = remember(format) {
        OutputTransformation {
            if (asCharSequence().all(Char::isDigit)) {
                for (position in format.separators) {
                    if (position < length) replace(position, position, format.pattern[position].toString())
                }
            }
        }
    }
    OutlinedTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)
            .semantics { if (message != null) error(message) },
        enabled = enabled,
        label = { Text(stringResource(R.string.date)) },
        supportingText = { Text(message ?: format.pattern) },
        isError = message != null,
        outputTransformation = transformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        lineLimits = TextFieldLineLimits.SingleLine,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.action,
            focusedLabelColor = colors.action,
            cursorColor = colors.action,
            errorBorderColor = colors.danger,
            errorLabelColor = colors.danger,
            errorSupportingTextColor = colors.danger,
            errorCursorColor = colors.danger,
        ),
    )
}
