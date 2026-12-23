package com.breckneck.debtbook.finance.limits

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedLinearProgressIndicator
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.LimitProgress
import java.math.RoundingMode

@Composable
internal fun LimitRow(row: LimitProgress, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val colors = bubbleColors()
    val currency = row.limit.currency
    val over = row.remaining.signum() < 0
    val tint by animateColorAsState(if (over) colors.danger else colors.action)
    BubbleListRow(
        modifier.clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        leading = { CategoryBadge(row.category) },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
    ) {
        val name = row.category.localizedName()
        val label = if (row.category.archived) stringResource(R.string.finance_name_match_archived, name) else name
        Text(label, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(if (over) R.string.limit_over else R.string.limit_left, row.remaining.abs().financeMoney(currency)),
            color = tint, style = MaterialTheme.typography.titleMedium,
        )
        AnimatedLinearProgressIndicator(
            row.spent.divide(row.limit.amount, 4, RoundingMode.HALF_UP).toFloat(),
            Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp),
            color = tint, trackColor = colors.fill,
        )
        Text(
            stringResource(R.string.limit_progress, row.spent.financeMoney(currency), row.limit.amount.financeMoney(currency)),
            style = MaterialTheme.typography.bodySmall, color = colors.muted,
        )
    }
}
