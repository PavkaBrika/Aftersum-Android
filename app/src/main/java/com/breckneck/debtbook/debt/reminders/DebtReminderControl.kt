package com.breckneck.debtbook.debt.reminders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
import com.breckneck.debtbook.reminders.HabitReminderUi
import com.breckneck.deptbook.domain.util.DebtReminderPolicy

/** Show the effective switch without converting a default into an individual reminder on save. */
internal fun HabitReminderUi.inheritedMinute(day: String?, choice: Int, debtId: Int?): Int? {
    val now = System.currentTimeMillis()
    if (day == null || !DebtReminderPolicy.canSchedule(day, now)) return null
    val since = if (choice == DeadlineChoice.ENABLE) now else state.debtDue ?: return null
    val at = DebtReminderPolicy.trigger(day, state.debtMinute)
    if (at <= since) return null
    return state.debtMinute.takeIf { minute ->
        at > now || dues.any { it.debtId == debtId && it.day == day && !it.custom && it.minute == minute }
    }
}

@Composable
internal fun DebtReminderControl(
    custom: Boolean,
    off: Boolean,
    inherited: Int?,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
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
            stringResource(when {
                !checked -> R.string.reminder_off
                !custom -> R.string.follow_default
                inherited != null -> R.string.custom_time
                else -> R.string.reminder_on
            }),
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) colors.action else colors.ink,
        )
    }
}

@Composable
internal fun DebtReminderTime(
    minute: Int,
    inherited: Int?,
    custom: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    error: (@Composable () -> Unit)? = null,
) {
    val colors = bubbleColors()
    val effective = if (custom) minute else inherited ?: minute
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.border)
        BubbleFieldRow(
            Icons.Outlined.Schedule, stringResource(if (inherited == null) R.string.debt_time else R.string.this_debt_time),
            modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.edit), onClick = onEdit),
            trailing = { Icon(Icons.Outlined.Edit, null, Modifier.size(20.dp), tint = colors.action) },
        ) { Text(formatMinute(effective), color = colors.action) }
        error?.invoke()
        AnimatedVisibility(custom && inherited != null, modifier = Modifier.align(Alignment.End),
            enter = inlineEnter(), exit = inlineExit) {
            TextButton(onReset, Modifier.testTag("resetDebtTime").padding(end = 4.dp), enabled = enabled) {
                Text(stringResource(R.string.reset_debt_reminder, formatMinute(inherited ?: effective)), color = colors.action)
            }
        }
    }
}
