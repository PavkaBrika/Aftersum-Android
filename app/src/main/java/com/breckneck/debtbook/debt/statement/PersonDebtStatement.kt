package com.breckneck.debtbook.debt.statement

import android.content.res.Resources
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.model.CardStatement
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Locale

internal fun formatPersonDebtStatement(
    resources: Resources,
    name: String,
    currency: String,
    statement: CardStatement,
    dateLocale: Locale,
): String = buildString {
    val locale = resources.statementLocale()
    fun appendEntry(day: String, label: String) {
        append(LedgerDate.display(day, dateLocale)).append(" · ").append(label)
    }

    appendLine(resources.getString(R.string.statement_title))
    appendLine(name)
    appendLine(statement.balanceLabel(resources, currency))
    appendLine()
    appendLine(resources.getString(R.string.statement_all))
    val originals = statement.movements.filter { it.kind != JournalKind.REPAYMENT }
    val hasAdjustment = statement.openingAdjustment.signum() != 0
    if (hasAdjustment) append(resources.openingAdjustmentLabel(statement.openingAdjustment, currency))
    if (originals.isEmpty() && !hasAdjustment) append(resources.getString(R.string.statement_empty))

    for ((index, row) in originals.withIndex()) {
        if (index > 0 || hasAdjustment) append("\n\n")
        val loan = (row as? JournalMovement.Debt)?.loan
        if (loan == null) {
            val amount = row.amount.statementMoney(currency, locale, signed = true)
            appendEntry(row.day, resources.getString(R.string.statement_entry, amount))
            row.comment?.takeIf { it.isNotBlank() }?.let { append('\n').append(it) }
            continue
        }
        val principal = if (row.amount.signum() > 0) R.string.statement_lent else R.string.statement_borrowed
        appendEntry(row.day, resources.getString(principal, row.amount.abs().statementMoney(currency, locale)))
        for (payment in loan.repayments) {
            val label = if (payment.cancelled) R.string.statement_cancelled else R.string.statement_payment
            append('\n')
            appendEntry(payment.date, resources.getString(label, payment.sum.abs().statementMoney(currency, locale)))
        }
        val repaid = row.amount.abs() - loan.remaining
        append('\n').append(resources.getString(R.string.statement_repaid, repaid.statementMoney(currency, locale)))
        append('\n').append(resources.getString(R.string.statement_remaining, loan.remaining.statementMoney(currency, locale)))
    }
}
