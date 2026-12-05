package com.breckneck.debtbook.finance.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.theme.homeAccent
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.FinanceCategoryState

private val balanceSurface = Color(0xFF162F26)
private val balanceInk = Color(0xFFF4F9EF)
private val balanceSecondary = Color(0xFFC0D1C5)

@Composable
internal fun FinanceOverview(state: FinanceSummary, compact: Boolean) {
    val income = state.totalsFor(FinanceCategoryState.INCOME).total
    val expenses = state.totalsFor(FinanceCategoryState.EXPENSE).total
    val net = income - expenses

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (compact) 20.dp else 28.dp),
        color = balanceSurface,
        contentColor = balanceInk,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(
                horizontal = if (compact) 12.dp else 16.dp,
                vertical = if (compact) 6.dp else 16.dp,
            ),
        ) {
            val inline = compact && maxWidth >= 280.dp && LocalDensity.current.fontScale <= 1.15f
            val netAmount = if (state.hasTotals) (if (net.signum() > 0) "+" else "") + net.financeMoney(state.currency) else "…"
            val displayStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge
            val netStyle = displayStyle.copy(
                fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum", letterSpacing = (-0.7).sp,
                color = if (net.signum() < 0) Color(0xFFFFBEA6) else homeAccent,
            )
            val netValue: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.finance_period_total),
                        Modifier.semantics { heading() },
                        color = balanceSecondary, style = MaterialTheme.typography.labelMedium,
                    )
                    if (state.hasTotals) key(state.currency) { AnimatedAmount(net, netAmount, style = netStyle) }
                    else Text(netAmount, style = netStyle)
                }
            }
            val breakdown: @Composable RowScope.() -> Unit = {
                OverviewValue(
                    stringResource(R.string.expenses), if (state.hasTotals) expenses.financeMoney(state.currency) else "…",
                    Modifier.weight(1f), compact,
                )
                OverviewValue(
                    stringResource(R.string.revenues), if (state.hasTotals) income.financeMoney(state.currency) else "…",
                    Modifier.weight(1f), compact,
                )
            }
            if (inline) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    netValue(Modifier.weight(1.35f))
                    breakdown()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                    netValue(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        breakdown()
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewValue(label: String, value: String, modifier: Modifier, compact: Boolean) {
    val panel = if (compact) modifier else modifier.background(Color(0xFF294438), RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 6.dp)
    Column(panel) {
        Text(label, color = balanceSecondary, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
    }
}
