package com.breckneck.debtbook.finance.main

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedAmount
import com.breckneck.debtbook.core.ui.components.BalanceDirection
import com.breckneck.debtbook.core.ui.components.BalanceFlowValue
import com.breckneck.debtbook.core.ui.components.BalanceSplitTrack
import com.breckneck.debtbook.core.ui.components.bubbleBalancePalette
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.FinanceCategoryState

@Composable
internal fun FinanceOverview(state: FinanceSummary, compact: Boolean) {
    val palette = bubbleBalancePalette()
    val income = state.totalsFor(FinanceCategoryState.INCOME).total.takeIf { state.hasTotals }
    val expenses = state.totalsFor(FinanceCategoryState.EXPENSE).total.takeIf { state.hasTotals }
    val net = if (income != null && expenses != null) income - expenses else null
    val displayStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge
    val netStyle = displayStyle.copy(
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        letterSpacing = (-0.7).sp,
    )
    val netValue: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Text(
                stringResource(R.string.finance_period_total),
                Modifier.semantics { heading() },
                color = palette.muted,
                style = MaterialTheme.typography.labelMedium,
            )
            if (net == null) {
                Text("…", style = netStyle)
            } else {
                val formatted = (if (net.signum() > 0) "+" else "") + net.financeMoney(state.currency)
                key(state.currency) { AnimatedAmount(net, formatted, style = netStyle) }
            }
        }
    }
    val breakdown: @Composable RowScope.() -> Unit = {
        val valueStyle = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
        BalanceFlowValue(
            stringResource(R.string.expenses), expenses?.financeMoney(state.currency) ?: "…",
            BalanceDirection.Outgoing, palette.muted, Modifier.weight(1f), valueStyle,
        )
        BalanceFlowValue(
            stringResource(R.string.revenues), income?.financeMoney(state.currency) ?: "…",
            BalanceDirection.Incoming, palette.muted, Modifier.weight(1f), valueStyle,
        )
    }
    val split: @Composable () -> Unit = {
        BalanceSplitTrack(expenses, BalanceDirection.Outgoing, income, BalanceDirection.Incoming, palette.border)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (compact) 20.dp else 28.dp),
        color = palette.container,
        contentColor = palette.content,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(
                horizontal = if (compact) 12.dp else 16.dp,
                vertical = if (compact) 6.dp else 12.dp,
            ),
        ) {
            val inline = compact && maxWidth >= 280.dp && LocalDensity.current.fontScale <= 1.15f
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                if (inline) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        netValue(Modifier.weight(1.35f))
                        breakdown()
                    }
                    split()
                } else {
                    netValue(Modifier.fillMaxWidth())
                    split()
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        content = breakdown,
                    )
                }
            }
        }
    }
}
