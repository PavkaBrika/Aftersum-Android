package com.breckneck.debtbook.finance.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PieChartOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.*
import com.breckneck.debtbook.core.ui.components.*
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.CategoryBadge
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.localizedName
import com.breckneck.deptbook.domain.model.LimitProgress
import java.math.BigDecimal

@Composable
internal fun PurchaseLimitChoice(
    limits: List<LimitProgress>,
    selected: LimitProgress?,
    select: (Int?) -> Unit,
) {
    if (limits.isEmpty()) return
    var picking by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val title = stringResource(R.string.purchase_limit)
    val none = stringResource(R.string.purchase_without_limit)
    BubbleFieldRow(
        Icons.Outlined.PieChartOutline, title,
        Modifier.planExposure(PlanAction.CHOOSE_LIMIT).clickable(role = Role.Button, onClick = planClick(PlanAction.CHOOSE_LIMIT) {
            focus.clearFocus()
            picking = true
        }),
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
    ) { Text(selected?.category?.localizedName() ?: none) }
    if (!picking) return
    PlanTracking(PlanScreen.PURCHASE_LIMITS) {
        BubbleBottomSheet({ picking = false }, scrollState = null) { enabled, close ->
            BubbleSheetHeader(title, planClick(PlanAction.CLOSE, close), enabled = enabled)
            LazyColumn {
                item {
                    BubbleOutlinedButton(planClick(PlanAction.REMOVE_SELECTION) { select(null); close() },
                        Modifier.fillMaxWidth(), enabled = enabled) { Text(none) }
                    Spacer(Modifier.height(10.dp))
                }
                itemsIndexed(limits, key = { _, row -> row.category.id }) { index, row ->
                    BubbleGroupedRow(index, limits.size) {
                        val events = LocalPlanEvents.current
                        LimitRow(row) {
                            if (enabled) {
                                events?.press(PlanAction.SELECT_LIMIT)
                                select(row.category.id)
                                close()
                            }
                        }
                    }
                }
            }
        }
    }

}

/** A second, independent comparison. A limit is not another bill to deduct from available cash. */
@Composable
internal fun PurchaseLimitResult(row: LimitProgress, price: BigDecimal) {
    val left = row.remaining - price
    val over = left.signum() < 0
    val currency = row.limit.currency
    BubbleGroup(Modifier.padding(top = 12.dp)) {
        BubbleListRow(Modifier.padding(14.dp), leading = { CategoryBadge(row.category) }) {
            Text(stringResource(R.string.purchase_if_today, row.category.localizedName()))
            Text(
                stringResource(if (over) R.string.limit_over else R.string.limit_left, left.abs().financeMoney(currency)),
                color = if (over) bubbleColors().danger else bubbleColors().action,
            )
            PlanHint(stringResource(R.string.purchase_limit_independent))
        }
    }
}
