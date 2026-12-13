package com.breckneck.debtbook.debt.reminders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.components.bubbleSwitchColors
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.reminders.DeadlineChoice
import com.breckneck.debtbook.reminders.HabitReminderState
import com.breckneck.deptbook.domain.util.DebtReminderPolicy

/** Show the effective switch without converting a default into an individual reminder on save. */
internal fun HabitReminderState.inheritedMinute(day: String?, choice: Int): Int? {
    if (day == null || !DebtReminderPolicy.canSchedule(day)) return null
    val since = if (choice == DeadlineChoice.ENABLE) System.currentTimeMillis() else debtDue ?: return null
    return debtMinute.takeIf { DebtReminderPolicy.trigger(day, it) > since }
}

@Composable
internal fun DebtReminderControl(
    custom: Boolean,
    off: Boolean,
    inherited: Int?,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onReset: () -> Unit,
    onEditTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val checked = custom || (!off && inherited != null)
    val colors = bubbleColors()
    BubbleFieldRow(
        Icons.Outlined.Notifications, stringResource(R.string.this_debt),
        modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle),
        trailing = { Switch(checked, null, enabled = enabled, colors = bubbleSwitchColors()) },
    ) {
        Text(
            when {
                custom -> stringResource(R.string.custom_time)
                off || inherited == null -> stringResource(R.string.reminder_off)
                else -> stringResource(R.string.reminder_schedule_detail, stringResource(R.string.follow_default),
                    formatMinute(inherited))
            },
            Modifier.animateContentSize(), style = MaterialTheme.typography.bodyMedium,
            color = if (checked) colors.action else colors.ink,
        )
    }
    val hasOverride = custom || off
    AnimatedVisibility(enabled && (hasOverride || inherited != null), enter = inlineEnter(), exit = inlineExit) {
        TextButton(if (hasOverride) onReset else onEditTime, Modifier.padding(start = 48.dp), enabled = enabled) {
            Text(stringResource(if (hasOverride) R.string.reset_debt_reminder else R.string.custom_time),
                color = colors.action)
        }
    }
}
