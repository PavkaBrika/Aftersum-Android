package com.breckneck.debtbook.reminders

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget

@Composable
internal fun FinanceReminderSheet(activity: MainActivity, onDismiss: () -> Unit) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    val original = ui.state.financeRule
    var askPermissionOnDismiss by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableIntStateOf(original?.weekdays ?: 127) }
    var minute by rememberSaveable { mutableIntStateOf(original?.minute ?: 20 * 60) }
    BubbleBottomSheet(
        onDismiss = {
            onDismiss()
            if (askPermissionOnDismiss) activity.requestReminderPermission()
        },
        modifier = Modifier.testTag("financeReminderSheet"),
    ) { enabled, close ->
        BubbleSheetHeader(
            title = stringResource(R.string.reminder_finance),
            onClose = close,
            enabled = enabled,
        )
        ReminderTime(minute, { minute = it }, Modifier.testTag("financeReminderTime"), enabled)
        BubbleGroup {
            WeekdayPicker(days, multiple = true, enabled = enabled, onSelect = { day ->
                val selection = days xor (1 shl (day - 1))
                if (selection != 0) days = selection
            })
        }
        if (!ui.allowed && (ui.state.permissionRequested || original != null || !reminders.needsPermission())) {
            NotificationSettings(activity, R.string.reminder_notifications_off)
        }
        BubbleButton(
            onClick = {
                if (!activity.canAccessApp()) return@BubbleButton
                reminders.saveRule(ReminderTarget(ReminderKind.FINANCE), ReminderCadence.DAILY, 1, minute, days)
                askPermissionOnDismiss = true
                close()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
        ) { Text(stringResource(if (original == null) R.string.reminder_enable else R.string.due_apply)) }
        if (original != null) {
            TextButton(onClick = { reminders.removeRule(original.target); close() },
                modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                Text(stringResource(R.string.reminder_disable))
            }
        }
    }
}
