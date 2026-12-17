package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.LocalMainTabStyle
import java.math.BigDecimal
import java.math.MathContext

internal enum class BalanceDirection(val icon: ImageVector, val color: Color, val tabColor: Color) {
    Incoming(Icons.Outlined.SouthWest, Color(0xFFDDF58A), Color(0xFFD8EE7D)),
    Outgoing(Icons.Outlined.NorthEast, Color(0xFFFFB297), Color(0xFFFFB393)),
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
    val startShare = rememberAnimatedProgress(share)
    val endShare = rememberAnimatedProgress(if (hasAmounts) 1f - share else 0f)

    val track = modifier.fillMaxWidth().height(8.dp)
    if (LocalMainTabStyle.current) {
        Spacer(track.ribbon(startDirection.tabColor, trackColor, startShare, endDirection.tabColor, endShare))
        return
    }

    Spacer(
        track.clip(CircleShape).background(trackColor).drawBehind {
            val leftToRight = layoutDirection == LayoutDirection.Ltr
            val startWidth = size.width * startShare.value
            val endWidth = size.width * endShare.value
            drawRect(
                color = endDirection.color,
                topLeft = Offset(if (leftToRight) size.width - endWidth else 0f, 0f),
                size = Size(endWidth, size.height),
            )
            drawRect(
                color = startDirection.color,
                topLeft = Offset(if (leftToRight) 0f else size.width - startWidth, 0f),
                size = Size(startWidth, size.height),
            )
        },
    )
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
            val tint = if (LocalMainTabStyle.current) flow.direction.tabColor else flow.direction.color
            Icon(flow.direction.icon, contentDescription = null, Modifier.size(16.dp), tint = tint)
            Text(flow.label, style = MaterialTheme.typography.labelMedium, color = labelColor)
        }
        val style = valueStyle.copy(fontFeatureSettings = "tnum")
        val amount = flow.amount
        if (amount == null) {
            Text(flow.formattedAmount, style = style)
        } else {
            AnimatedAmount(amount, flow.formattedAmount, style = style, singleLine = singleLineAmount)
        }
    }
}
