package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.core.ui.theme.BubbleElevation
import com.breckneck.debtbook.core.ui.theme.LocalMainTabStyle
import com.breckneck.debtbook.core.ui.theme.bubbleDisplayFont
import java.math.BigDecimal

internal val bubbleRootBalanceSpacing = 8.dp

internal data class BalanceFlow(
    val label: String,
    val amount: BigDecimal?,
    val formattedAmount: String,
    val direction: BalanceDirection,
)

@Composable
internal fun BalanceSummaryCard(
    title: String,
    formattedBalance: String,
    balance: BigDecimal?,
    currency: String,
    first: BalanceFlow,
    second: BalanceFlow,
    onCurrencyClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showBreakdown: Boolean = true,
    singleLineAmounts: Boolean = false,
) {
    val palette = bubbleBalancePalette()
    val onTab = LocalMainTabStyle.current
    val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 720.dp }
    val amountStyle = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge
    val balanceStyle = amountStyle.copy(
        fontFamily = if (onTab) bubbleDisplayFont else amountStyle.fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        letterSpacing = (-0.7).sp,
    )
    val valueStyle = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium

    val heading: @Composable (Modifier) -> Unit = { headingModifier ->
        Column(headingModifier) {
            Text(
                title, Modifier.semantics { heading() },
                color = palette.muted, style = MaterialTheme.typography.labelMedium,
            )
            if (balance == null) {
                Text(formattedBalance, style = balanceStyle)
            } else {
                key(currency) { AnimatedAmount(balance, formattedBalance, style = balanceStyle, singleLine = singleLineAmounts) }
            }
        }
    }
    val breakdown: @Composable RowScope.() -> Unit = {
        for (flow in listOf(first, second)) {
            key(currency, flow.direction) {
                BalanceFlowValue(flow, palette.muted, Modifier.weight(1f), valueStyle, singleLineAmounts)
            }
        }
    }
    val split: @Composable () -> Unit = {
        key(currency) {
            BalanceSplitTrack(first.amount, first.direction, second.amount, second.direction, palette.border)
        }
    }

    val radius = when {
        compact && onTab -> 16.dp
        compact || onTab -> 20.dp
        else -> 28.dp
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(radius),
        color = palette.container,
        contentColor = palette.content,
        shadowElevation = if (onTab) 0.dp else BubbleElevation.Balance,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(
                horizontal = if (compact) 12.dp else 16.dp,
                vertical = if (compact) 6.dp else 12.dp,
            ),
        ) {
            // Reserve space for the currency button alongside the three amount columns.
            val inline = showBreakdown && compact && maxWidth >= 344.dp && LocalDensity.current.fontScale <= 1.15f
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
                if (inline) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        heading(Modifier.weight(1.25f).align(Alignment.CenterVertically))
                        breakdown()
                        if (onCurrencyClick != null) BubbleBalanceCurrencyButton(currency, onCurrencyClick, palette)
                    }
                    split()
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        heading(Modifier.weight(1f))
                        if (onCurrencyClick != null) BubbleBalanceCurrencyButton(currency, onCurrencyClick, palette)
                    }
                    if (showBreakdown) {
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
}
