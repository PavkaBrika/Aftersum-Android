package com.breckneck.debtbook.finance.create

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.components.BubbleNoticeCard
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.label
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.util.FinanceInterval
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException

internal data class LimitWarning(val previous: BigDecimal, val projected: BigDecimal)

internal fun limitWarning(remaining: BigDecimal, amount: BigDecimal?): LimitWarning? {
    val over = (amount ?: BigDecimal.ZERO) - remaining
    if (over.signum() <= 0) return null
    return LimitWarning(remaining.negate().max(BigDecimal.ZERO), over)
}

@Composable
internal fun ExpenseLimitNotice(
    vm: CreateFinanceViewModel,
    categoryId: Int,
    currency: String,
    amount: BigDecimal?,
) {
    val day by vm.day.observeAsState(requireNotNull(vm.day.value))
    // Only a different category, book currency or month requires a new read. Never keep the
    // previous category's warning while the next query is running.
    val row = key(categoryId, currency, day.take(7)) {
        produceState<LimitProgress?>(null, vm) {
            try {
                value = vm.limitProgress(categoryId, currency, day)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Advice is optional. A read failure must not prevent recording the expense.
                value = null
            }
        }.value
    } ?: return
    val warning = limitWarning(row.remaining, amount)
    val colors = bubbleColors()
    val last = remember { mutableStateOf<LimitWarning?>(null) }
    SideEffect { if (warning != null) last.value = warning }
    AnimatedVisibility(warning != null, enter = inlineEnter(), exit = inlineExit) {
        val visible = warning ?: last.value ?: return@AnimatedVisibility
        val alreadyOver = visible.previous.signum() > 0
        val title = if (alreadyOver)
            stringResource(R.string.limit_already_over, visible.previous.financeMoney(currency))
        else stringResource(R.string.limit_will_exceed, visible.projected.financeMoney(currency))
        val month = FinancePeriod(FinanceInterval.MONTH, day).label(regionalDateLocale())
        val details = if (alreadyOver && visible.projected > visible.previous)
            stringResource(R.string.limit_after, visible.projected.financeMoney(currency))
        else stringResource(R.string.limit_progress, row.spent.financeMoney(currency), row.limit.amount.financeMoney(currency))
        BubbleNoticeCard(
            title, "$month · $details",
            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            containerColor = colors.dangerContainer, contentColor = colors.danger,
        )
    }
}
