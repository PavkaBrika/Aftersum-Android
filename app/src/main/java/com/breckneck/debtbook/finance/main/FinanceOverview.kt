package com.breckneck.debtbook.finance.main

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BalanceDirection
import com.breckneck.debtbook.core.ui.components.BalanceFlow
import com.breckneck.debtbook.core.ui.components.BalanceSummaryCard
import com.breckneck.debtbook.finance.moneyLabel
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.math.BigDecimal

@Composable
internal fun FinanceOverview(state: FinanceSummary, onCurrencyClick: (() -> Unit)?, showBreakdown: Boolean) {
    val income = state.totalsFor(FinanceCategoryState.INCOME).total.takeIf { state.hasTotals }
    val expenses = state.totalsFor(FinanceCategoryState.EXPENSE).total.takeIf { state.hasTotals }
    FinanceOverview(state.currency, income, expenses, onCurrencyClick, showBreakdown)
}

@Composable
internal fun FinanceOverview(
    currency: String,
    income: BigDecimal?,
    expenses: BigDecimal?,
    onCurrencyClick: (() -> Unit)?,
    showBreakdown: Boolean,
    title: String = stringResource(R.string.finance_period_total),
) {
    val net = if (income != null && expenses != null) income - expenses else null
    val formatted = net?.let { it.moneyLabel(currency, signed = true) } ?: MoneyDisplay.Label("…")

    BalanceSummaryCard(
        title = title,
        balance = net,
        formattedBalance = formatted,
        currency = currency,
        first = BalanceFlow(
            stringResource(R.string.revenues), income, income?.moneyLabel(currency) ?: MoneyDisplay.Label("…"), BalanceDirection.Incoming,
        ),
        second = BalanceFlow(
            stringResource(R.string.expenses), expenses, expenses?.moneyLabel(currency) ?: MoneyDisplay.Label("…"), BalanceDirection.Outgoing,
        ),
        onCurrencyClick = onCurrencyClick,
        modifier = Modifier.testTag("financeBalance"),
        showBreakdown = showBreakdown,
        singleLineAmounts = true,
    )
}
