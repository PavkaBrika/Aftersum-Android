package com.breckneck.debtbook.overview

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.finance.tools.LimitRow
import com.breckneck.debtbook.core.subscription.UpcomingCharge
import com.breckneck.debtbook.settings.plus.price
import com.breckneck.debtbook.settings.plus.paymentDate

internal val OverviewData.hasPlanning get() = checkCurrency != null || priorityLimit != null || chooseLimit

@Composable
internal fun PlanningCard(data: OverviewData, navigate: (OverviewTarget) -> Unit) {
    val colors = bubbleColors()
    val events = LocalEvents.current
    BubbleGroup(Modifier.testTag("overviewPlanning")) {
        data.checkCurrency?.let { code ->
            BubbleListRow(
                Modifier.testTag("overviewChecks").action(Action.OPEN_LOAN_CHECKS) {
                    navigate(OverviewTarget.Checks(code))
                }.padding(14.dp),
                leading = { Icon(Icons.Outlined.Checklist, null, tint = colors.action) },
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
            ) {
                Text(stringResource(R.string.loan_checks), style = MaterialTheme.typography.titleMedium.bubbleHeading())
                Text(stringResource(R.string.overview_check_count, data.checkCount, code),
                    style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            if (data.priorityLimit != null || data.chooseLimit) HorizontalDivider(color = colors.border)
        }
        if (data.chooseLimit) {
            BubbleListRow(
                Modifier.action(Action.CHOOSE_LIMIT) { navigate(OverviewTarget.Limit(data.currency)) }.padding(14.dp),
                leading = { Icon(Icons.Outlined.AccountBalanceWallet, null, tint = colors.action) },
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
            ) { Text(stringResource(R.string.limit_choose)) }
        }
        data.priorityLimit?.let { row ->
            Column(Modifier.testTag("overviewLimit").exposure(Action.OPEN_LIMIT)) {
                Text(stringResource(R.string.limits_title), Modifier.padding(start = 14.dp, top = 12.dp),
                    style = MaterialTheme.typography.labelLarge.bubbleHeading(), color = colors.muted)
                LimitRow(row) {
                    events?.press(Action.OPEN_LIMIT)
                    navigate(OverviewTarget.Limit(row.limit.currency, row.category.id))
                }
            }
        }
    }
}

@Composable
internal fun RenewalRow(charge: UpcomingCharge, modifier: Modifier, navigate: (OverviewTarget) -> Unit) {
    val colors = bubbleColors()
    BubbleGroup(modifier) {
        BubbleListRow(
            Modifier.testTag("overviewRenewal").action(Action.MANAGE_PLUS) {
                navigate(OverviewTarget.ManagePlus)
            }.padding(14.dp),
            leading = { Icon(Icons.Outlined.EventRepeat, null, tint = colors.action) },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.muted) },
        ) {
            Text(stringResource(R.string.plus_upcoming), style = MaterialTheme.typography.titleMedium.bubbleHeading())
            Text(stringResource(R.string.plus_next_payment, price(charge.price), paymentDate(charge.time)),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
    }
}
