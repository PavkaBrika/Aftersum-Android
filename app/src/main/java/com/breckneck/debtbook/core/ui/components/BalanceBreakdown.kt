package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.SouthWest
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.MathContext

internal enum class BalanceDirection(val icon: ImageVector, val color: Color) {
    Incoming(Icons.Outlined.SouthWest, Color(0xFFDDF58A)),
    Outgoing(Icons.Outlined.NorthEast, Color(0xFFFFB297)),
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
) {
    val start = startAmount?.abs() ?: BigDecimal.ZERO
    val total = start + (endAmount?.abs() ?: BigDecimal.ZERO)
    val hasAmounts = total.signum() > 0
    val share = if (hasAmounts) start.divide(total, MathContext.DECIMAL64).toFloat() else 0f

    Row(
        modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
            .background(if (hasAmounts) endDirection.color else trackColor),
    ) {
        if (share > 0f) {
            Spacer(Modifier.fillMaxWidth(share).fillMaxHeight().background(startDirection.color))
        }
    }
}

@Composable
internal fun BalanceFlowValue(
    label: String,
    amount: String,
    direction: BalanceDirection,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Column(modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(direction.icon, contentDescription = null, Modifier.size(16.dp), tint = direction.color)
            Text(label, style = MaterialTheme.typography.labelMedium, color = labelColor)
        }
        Text(amount, style = valueStyle.copy(fontFeatureSettings = "tnum"))
    }
}
