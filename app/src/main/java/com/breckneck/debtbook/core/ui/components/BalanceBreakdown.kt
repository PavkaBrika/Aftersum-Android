package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import java.math.BigDecimal
import java.math.MathContext

internal enum class BalanceDirection(val icon: ImageVector) {
    Incoming(Icons.Outlined.SouthWest),
    Outgoing(Icons.Outlined.NorthEast);

    @Composable
    fun onPaper() = with(bubbleColors()) { if (this@BalanceDirection == Incoming) incomingOnPaper else outgoingOnPaper }

    @Composable
    fun onHero() = with(bubbleColors()) { if (this@BalanceDirection == Incoming) incomingOnHero else outgoingOnHero }
}

/** Labels and amounts alongside the track convey the same information as its segments. */
@Composable
internal fun BalanceSplitTrack(
    startAmount: BigDecimal?,
    startDirection: BalanceDirection,
    endAmount: BigDecimal?,
    endDirection: BalanceDirection,
    trackColor: Color,
    modifier: Modifier = Modifier,
    onPaper: Boolean = false,
) {
    val start = startAmount?.abs() ?: BigDecimal.ZERO
    val total = start + (endAmount?.abs() ?: BigDecimal.ZERO)
    val hasAmounts = total.signum() > 0
    val share = if (hasAmounts) start.divide(total, MathContext.DECIMAL64).toFloat() else 0f
    val startShare = rememberAnimatedProgress(share)
    val endShare = rememberAnimatedProgress(if (hasAmounts) 1f - share else 0f)

    val track = modifier.fillMaxWidth().height(8.dp)
    val first = if (onPaper) startDirection.onPaper() else startDirection.onHero()
    val last = if (onPaper) endDirection.onPaper() else endDirection.onHero()
    Spacer(track.ribbon(first, trackColor, startShare, last, endShare))
}

@Composable
internal fun BalanceFlowValue(
    flow: BalanceFlow,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueStyle: TextStyle = MaterialTheme.typography.titleMedium,
    singleLineAmount: Boolean = false,
) {
    Column(modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = flow.direction.onHero()
            Icon(flow.direction.icon, contentDescription = null, Modifier.size(16.dp), tint = tint)
            Text(flow.label, style = MaterialTheme.typography.labelMedium, color = labelColor)
        }
        val style = valueStyle.copy(fontFeatureSettings = "tnum")
        val amount = flow.amount
        if (amount == null) {
            Text(flow.formattedAmount.text, style = style)
        } else {
            AnimatedAmount(amount, flow.formattedAmount, style = style, singleLine = singleLineAmount)
        }
    }
}
