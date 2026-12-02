package com.breckneck.debtbook.debt.statement

import android.content.res.Resources
import androidx.core.os.ConfigurationCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.details.historyTitle
import com.breckneck.deptbook.domain.model.CardJournal
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.util.Locale

internal fun formatCardJournalStatement(
    resources: Resources,
    name: String,
    currency: String,
    journal: CardJournal,
    movements: List<JournalMovement>,
    filter: Filter,
): String = buildString {
    val locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
    appendLine(resources.getString(R.string.statement_title))
    appendLine(name)
    appendLine("${resources.getString(R.string.card_balance)} · ${journal.displayBalance.signedStatementMoney(currency, locale)}")
    appendLine()
    appendLine(resources.getString(when (filter) {
        Filter.ALL -> R.string.journal_all_entries
        Filter.POSITIVE -> R.string.statement_positive_entries
        Filter.NEGATIVE -> R.string.statement_negative_entries
    }))
    if (movements.isEmpty()) append(resources.getString(R.string.statement_empty))
    for ((index, row) in movements.withIndex()) {
        if (index > 0) appendLine().appendLine()
        append(LedgerDate.display(row.day, locale)).append(" · ").append(row.amount.signedStatementMoney(currency, locale))
        for (line in row.statementDescription(resources, currency)) appendLine().append(line)
    }
}

internal fun JournalMovement.statementDescription(resources: Resources, currency: String): List<String> = buildList {
    val locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
    when (val movement = this@statementDescription) {
        is JournalMovement.Entry -> add(resources.getString(R.string.journal_entry))
        is JournalMovement.Debt -> {
            add(resources.getString(movement.row.historyTitle(earlyEntry = kind == JournalKind.EARLY)))
            if (kind == JournalKind.LOAN) {
                movement.loan?.let {
                    add(resources.getString(R.string.debt_remaining, MoneyDisplay.formatExact(it.remaining, currency, locale), currency))
                }
            }
            if (kind == JournalKind.REPAYMENT) {
                movement.loan?.original?.let { original ->
                    add(resources.getString(R.string.repayment_context, MoneyDisplay.formatExact(original.sum.abs(), currency, locale),
                        currency, LedgerDate.display(original.date, locale)))
                    original.info?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
    }
    comment?.takeIf { it.isNotBlank() }?.let(::add)
}

private fun java.math.BigDecimal.signedStatementMoney(currency: String, locale: Locale): String {
    val sign = if (signum() > 0) "+" else ""
    return "$sign${MoneyDisplay.formatExact(this, currency, locale)} $currency"
}
