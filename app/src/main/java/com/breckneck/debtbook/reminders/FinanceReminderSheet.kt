package com.breckneck.debtbook.reminders

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.components.BubbleBottomSheet
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleSheetHeader
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinanceReminderSheet(activity: MainActivity, onDismiss: () -> Unit, offerFirst: Boolean = false) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    val original = ui.state.financeRule
    var askPermissionOnDismiss by rememberSaveable { mutableStateOf(false) }
    var offering by rememberSaveable { mutableStateOf(offerFirst && original == null) }
    val target = rememberSaveable { original?.target?.kind ?: ui.state.financeKind ?: ReminderKind.EXPENSE }
    val initialMinute = rememberSaveable { original?.minute ?: 20 * 60 }
    val time = rememberTimePickerState(initialMinute / 60, initialMinute % 60, is24Hour = true)
    val colors = bubbleColors()
    val animate = activity.screenAnimationsEnabled()
    var dismissOnOutsideTap by rememberSaveable { mutableStateOf(!offerFirst) }
    LaunchedEffect(Unit) {
        if (!dismissOnOutsideTap) {
            delay(2_000)
            dismissOnOutsideTap = true
        }
    }

    BubbleBottomSheet(
        onDismiss = {
            onDismiss()
            if (askPermissionOnDismiss) activity.requestReminderPermission()
        },
        modifier = Modifier.testTag("financeReminderSheet"),
        dismissOnOutsideTap = dismissOnOutsideTap,
    ) { enabled, close ->
        BubbleSheetHeader(
            title = stringResource(if (offering) R.string.reminder_finance_offer_title else R.string.reminder_finance),
            onClose = close,
            enabled = enabled,
        )
        val body: @Composable (Boolean) -> Unit = { showOffer ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                if (showOffer) {
                    Text(
                        stringResource(R.string.reminder_finance_offer_detail),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.muted,
                    )
                    BubbleButton(onClick = { offering = false }, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                        Text(stringResource(R.string.reminder_configure))
                    }
                    TextButton(onClick = close, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                        Text(stringResource(R.string.reminder_not_now))
                    }
                } else {
                    val focus = LocalFocusManager.current
                    Text(
                        stringResource(if (target == ReminderKind.INCOME) R.string.reminder_daily_income else R.string.reminder_daily_expense),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted,
                    )
                    if (!ui.allowed && (ui.state.permissionRequested || original != null || !reminders.needsPermission())) {
                        NotificationSettings(activity, R.string.reminder_notifications_off)
                    }
                    TimeInput(time, Modifier.testTag("financeReminderTime"), colors = TimePickerDefaults.colors(
                        containerColor = colors.paper,
                        timeSelectorSelectedContainerColor = colors.mint,
                        timeSelectorSelectedContentColor = colors.onMint,
                        timeSelectorUnselectedContainerColor = colors.fill,
                        timeSelectorUnselectedContentColor = colors.ink,
                    ))
                    BubbleButton(
                        onClick = {
                            if (!activity.canAccessApp()) return@BubbleButton
                            focus.clearFocus()
                            reminders.saveRule(ReminderTarget(target), ReminderCadence.DAILY, 1, time.hour * 60 + time.minute)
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
        }
        if (animate) {
            AnimatedContent(
                targetState = offering,
                transitionSpec = { fadeIn(tween(180, delayMillis = 40)) togetherWith fadeOut(tween(100)) },
                label = "finance reminder sheet content",
            ) { body(it) }
        } else body(offering)
    }
}
