package com.breckneck.debtbook.debt.statement

import android.content.res.Resources
import androidx.core.os.ConfigurationCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.details.historyTitle
import com.breckneck.deptbook.domain.model.CardStatement
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal
import java.util.Locale

internal fun formatCardJournalStatement(
    resources: Resources,
    name: String,
    currency: String,
    statement: CardStatement,
    dateLocale: Locale,
    fullJournal: Boolean,
): String = buildString {
    val locale = resources.statementLocale()
    appendLine(resources.getString(R.string.statement_title))
    appendLine(name.statementPart(locale))
    appendLine(statement.balanceLabel(resources, currency))
    appendLine()
    appendLine(resources.getString(if (fullJournal) R.string.journal_all_entries else R.string.statement_all))
    val hasAdjustment = statement.openingAdjustment.signum() != 0
    if (hasAdjustment) append(resources.openingAdjustmentLabel(statement.openingAdjustment, currency))
    if (statement.movements.isEmpty() && !hasAdjustment) append(resources.getString(R.string.statement_empty))
    for ((index, row) in statement.movements.withIndex()) {
        if (index > 0 || hasAdjustment) appendLine().appendLine()
        append(LedgerDate.display(row.day, dateLocale).statementPart(locale)).append(" · ")
            .append(row.effectiveAmount.statementMoney(currency, locale, signed = true).statementPart(locale))
        for (line in row.statementDescription(resources, currency, dateLocale)) appendLine().append(line)
    }
}

internal fun JournalMovement.statementDescription(resources: Resources, currency: String, dateLocale: Locale): List<String> = buildList {
    val movement = this@statementDescription
    if (movement is JournalMovement.Debt && kind != JournalKind.EARLY) {
        val locale = resources.statementLocale()
        add(resources.getString(movement.row.historyTitle()))
        if (kind == JournalKind.LOAN) {
            movement.loan?.let {
                add(resources.getString(R.string.debt_remaining, MoneyDisplay.formatExact(it.remaining, currency, locale), currency))
            }
        }
        if (kind == JournalKind.REPAYMENT) {
            movement.loan?.original?.let { original ->
                add(resources.getString(R.string.repayment_context, MoneyDisplay.formatExact(original.sum.abs(), currency, locale),
                    currency, LedgerDate.display(original.date, dateLocale)))
                original.info?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }
    comment?.takeIf { it.isNotBlank() }?.let(::add)
}

// Isolate whole fields only in the text being shared. Never change stored names or numeric cells.
internal fun String.statementPart(locale: Locale): String =
    if (locale.language == "ar") "\u2068$this\u2069" else this

internal fun Resources.statementLocale(): Locale = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()

internal fun BigDecimal.statementMoney(currency: String, locale: Locale, signed: Boolean = false): String {
    val sign = if (signed && signum() > 0) "+" else ""
    return "$sign${MoneyDisplay.formatExact(this, currency, locale)} $currency"
}

internal fun Resources.openingAdjustmentLabel(amount: BigDecimal, currency: String): String {
    val signed = MoneyDisplay.formatExact(amount, currency, statementLocale())
    return getString(R.string.opening_adjustment, if (amount.signum() > 0) "+$signed" else signed, currency)
}

internal fun CardStatement.balanceLabel(resources: Resources, currency: String): String {
    val label = when (balance.signum()) {
        1 -> R.string.statement_you_owe
        -1 -> R.string.statement_i_owe
        else -> R.string.statement_even
    }
    return resources.getString(label, balance.abs().statementMoney(currency, resources.statementLocale()))
}
