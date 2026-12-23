package com.breckneck.debtbook.goal.details

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.debtbook.goal.ui.GoalDatePickerDialog
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MonthlyGoalContribution

// A CLDR plural category does not tell us whether a payment repeats. For example,
// Indonesian uses "other" for 1 and Ukrainian uses "one" for both 1 and 21.
internal fun Resources.goalContributionCount(count: Int): String =
    if (count == 1) getString(R.string.goal_contribution_single_count, count)
    else getQuantityString(R.plurals.goal_contribution_count, count, count)

@Composable
internal fun MonthlyGoalContributionSheet(
    contribution: MonthlyGoalContribution,
    onDismiss: () -> Unit,
) {
    val colors = bubbleColors()
    var firstDay by rememberSaveable { mutableStateOf(contribution.today) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val day = firstDay.coerceIn(contribution.today, contribution.deadline)
    val plan = remember(contribution, day) { contribution.calculate(day) }
    BubbleBottomSheet(onDismiss = onDismiss) { enabled, close ->
        BubbleSheetHeader(stringResource(R.string.goal_monthly_contribution), onClose = close, enabled = enabled)
        Text(
            stringResource(
                R.string.goal_contribution_remaining,
                contribution.remaining.formatGoalMoney(contribution.currency, exact = true),
                regionalDate(contribution.deadline),
            ),
            color = colors.muted,
        )
        BubbleGroup {
            BubbleFieldRow(
                icon = Icons.Outlined.CalendarMonth,
                label = stringResource(R.string.goal_first_contribution_date),
                modifier = Modifier.clickable(enabled = enabled, role = Role.Button) { showPicker = true },
            ) {
                Text(regionalDate(day), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (plan != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.mint,
                contentColor = colors.onMint,
                shape = RoundedCornerShape(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        plan.amount.formatGoalMoney(contribution.currency, exact = true),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        LocalResources.current.goalContributionCount(plan.count),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (plan.count == 1) {
                            stringResource(R.string.goal_contribution_single_date, regionalDate(plan.firstDay))
                        } else {
                            stringResource(
                                R.string.goal_contribution_period,
                                regionalDate(plan.firstDay),
                                regionalDate(plan.lastDay),
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        Text(stringResource(R.string.goal_contribution_record_hint), color = colors.muted)
    }
    if (showPicker) {
        GoalDatePickerDialog(
            selectedDay = day,
            firstSelectableMillis = LedgerDate.pickerMillis(contribution.today),
            lastSelectableMillis = LedgerDate.pickerMillis(contribution.deadline),
            onSelect = {
                firstDay = it
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}
