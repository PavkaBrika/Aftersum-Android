package com.breckneck.debtbook.finance.main

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BalanceDirection
import com.breckneck.debtbook.core.ui.components.BalanceFlow
import com.breckneck.debtbook.core.ui.components.BalanceSummaryCard
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.FinanceCategoryState

@Composable
internal fun FinanceOverview(state: FinanceSummary, onCurrencyClick: (() -> Unit)?, showBreakdown: Boolean) {
    val income = state.totalsFor(FinanceCategoryState.INCOME).total.takeIf { state.hasTotals }
    val expenses = state.totalsFor(FinanceCategoryState.EXPENSE).total.takeIf { state.hasTotals }
    val net = if (income != null && expenses != null) income - expenses else null
    val formatted = net?.let { (if (it.signum() > 0) "+" else "") + it.financeMoney(state.currency) } ?: "…"

    BalanceSummaryCard(
        title = stringResource(R.string.finance_period_total),
        balance = net,
        formattedBalance = formatted,
        currency = state.currency,
        first = BalanceFlow(
            stringResource(R.string.revenues), income, income?.financeMoney(state.currency) ?: "…", BalanceDirection.Incoming,
        ),
        second = BalanceFlow(
            stringResource(R.string.expenses), expenses, expenses?.financeMoney(state.currency) ?: "…", BalanceDirection.Outgoing,
        ),
        onCurrencyClick = onCurrencyClick,
        modifier = Modifier.testTag("financeBalance"),
        showBreakdown = showBreakdown,
    )
}
