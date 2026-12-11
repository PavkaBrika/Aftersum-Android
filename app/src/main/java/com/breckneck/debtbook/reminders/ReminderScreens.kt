package com.breckneck.debtbook.reminders

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.DebtReminderTimeDialog
import com.breckneck.debtbook.debt.reminders.formatMinute
import com.breckneck.debtbook.debt.reminders.openNotificationSettings
import com.breckneck.debtbook.settings.SettingsRow
import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import com.breckneck.deptbook.domain.util.LedgerDate
import java.text.DateFormatSymbols
import java.text.NumberFormat
import java.util.Locale

internal enum class ReminderEditorKind(@param:StringRes val title: Int) {
    FINANCE(R.string.reminder_finance), DEBT(R.string.reminder_debt), GOAL(R.string.reminder_goal),
}

@Composable
internal fun ReminderOfferRow(activity: MainActivity, ready: Boolean, onConfigureFinance: (() -> Unit)? = null) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    if (!ready || !LocalRouteActive.current || !activity.canAccessApp()) return
    var pauseShown by rememberSaveable { mutableStateOf(false) }
    var dismissed by rememberSaveable { mutableStateOf(false) }
    val offer = when {
        onConfigureFinance != null && ui.state.shouldOffer(ReminderOffer.FINANCE) -> ReminderOffer.FINANCE
        !dismissed && ui.state.pauseEnabledAt == null &&
            (pauseShown || ui.state.shouldOffer(ReminderOffer.PAUSE)) -> ReminderOffer.PAUSE
        else -> return
    }
    var visible by remember(offer) { mutableStateOf(false) }
    LaunchedEffect(offer, visible) {
        if (offer == ReminderOffer.PAUSE && visible && !pauseShown) {
            pauseShown = true
            reminders.markOfferSeen(offer)
        }
    }
    BubbleGroup(Modifier.onGloballyPositioned { visible = it.boundsInWindow().height > 0 }) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.NotificationsNone, null, tint = bubbleColors().action)
                Text(
                    stringResource(if (offer == ReminderOffer.PAUSE) R.string.reminder_pause_offer else R.string.reminder_finance_offer),
                    Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = {
                    dismissed = true
                    reminders.markOfferSeen(offer)
                }, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.reminder_dismiss))
                }
            }
            TextButton(onClick = {
                if (offer == ReminderOffer.FINANCE) onConfigureFinance?.invoke()
                else {
                    reminders.setPause(true)
                    activity.requestReminderPermission()
                }
            }) { Text(stringResource(if (offer == ReminderOffer.PAUSE) R.string.reminder_enable else R.string.reminder_configure)) }
        }
    }
}

@Composable
internal fun RemindersScreen(
    activity: MainActivity,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onEdit: (ReminderEditorKind, Int) -> Unit,
    onDue: (DueReminderRow) -> Unit,
) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    ReminderPage(R.string.reminders_title, hostInsets, onBack) {
        if (!ui.allowed) NotificationSettings(activity, R.string.reminder_notifications_off)
        BubbleGroup {
            ScheduleRow(stringResource(R.string.reminder_finance), ui.state.financeRule) { onEdit(ReminderEditorKind.FINANCE, 0) }
            ReminderDivider()
            ScheduleRow(stringResource(R.string.reminder_debt), ui.state.debtRule) { onEdit(ReminderEditorKind.DEBT, 0) }
            ReminderDivider()
            val enabled = ui.state.pauseEnabledAt != null
            SettingsRow(stringResource(R.string.reminder_pause), detail = stringResource(R.string.reminder_pause_info), checked = enabled) {
                reminders.setPause(!enabled)
                if (!enabled) activity.requestReminderPermission()
            }
        }
        BubbleSectionTitle(stringResource(R.string.reminder_goal_list))
        BubbleGroup {
            val goals = ui.state.rules.filter { it.target.kind == ReminderKind.GOAL }
            if (goals.isEmpty()) SettingsRow(stringResource(R.string.reminder_off), detail = stringResource(R.string.reminder_goals_info))
            goals.forEachIndexed { index, rule ->
                if (index > 0) ReminderDivider()
                ScheduleRow(ui.goalNames[rule.target.goalId] ?: stringResource(R.string.reminder_goal), rule) {
                    onEdit(ReminderEditorKind.GOAL, rule.target.goalId)
                }
            }
        }
        BubbleSectionTitle(stringResource(R.string.reminder_due_list))
        if (!ui.dueAllowed && ui.dues.isNotEmpty()) NotificationSettings(activity, R.string.reminder_due_blocked)
        BubbleGroup {
            if (ui.dues.isEmpty()) SettingsRow(stringResource(R.string.reminder_no_due))
            ui.dues.forEachIndexed { index, row ->
                if (index > 0) ReminderDivider()
                SettingsRow(row.person, detail = LedgerDate.display(row.day, reminderLocale())) { onDue(row) }
            }
        }
    }
}

@Composable
internal fun ReminderEditorScreen(
    activity: MainActivity,
    kind: ReminderEditorKind,
    goalId: Int,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    val original = when (kind) {
        ReminderEditorKind.FINANCE -> ui.state.financeRule
        ReminderEditorKind.DEBT -> ui.state.debtRule
        ReminderEditorKind.GOAL -> ui.state.goalRule(goalId)
    }
    val cadences = when (kind) {
        ReminderEditorKind.FINANCE -> listOf(ReminderCadence.DAILY)
        ReminderEditorKind.DEBT -> listOf(ReminderCadence.WEEKLY, ReminderCadence.FORTNIGHTLY)
        ReminderEditorKind.GOAL -> listOf(ReminderCadence.WEEKLY, ReminderCadence.MONTHLY)
    }
    var selected by rememberSaveable { mutableStateOf(original?.target?.kind ?: ReminderKind.EXPENSE) }
    var cadence by rememberSaveable { mutableStateOf(original?.cadence ?: cadences.first()) }
    var weekDay by rememberSaveable { mutableIntStateOf(original?.takeUnless { it.cadence == ReminderCadence.MONTHLY }?.dayOfPeriod ?: 5) }
    var monthDay by rememberSaveable { mutableIntStateOf(original?.takeIf { it.cadence == ReminderCadence.MONTHLY }?.dayOfPeriod ?: 1) }
    var minute by rememberSaveable { mutableIntStateOf(original?.minute ?: if (kind == ReminderEditorKind.FINANCE) 20 * 60 else 18 * 60) }
    var timePicker by rememberSaveable { mutableStateOf(false) }
    ReminderPage(kind.title, hostInsets, onBack) {
        if (!ui.allowed) NotificationSettings(activity, R.string.reminder_notifications_off)
        BubbleGroup {
            if (kind == ReminderEditorKind.FINANCE) {
                ChoiceRow(R.string.reminder_record_type, selected, listOf(ReminderKind.EXPENSE, ReminderKind.INCOME),
                    label = { stringResource(it.financeLabel()) }) { selected = it }
            } else {
                ChoiceRow(R.string.reminder_frequency, cadence, cadences, label = { stringResource(it.label()) }) { cadence = it }
                ReminderDivider()
                if (cadence == ReminderCadence.MONTHLY) {
                    ChoiceRow(R.string.reminder_monthday, monthDay, (1..31).toList(), label = { localNumber(it) }) { monthDay = it }
                } else {
                    ChoiceRow(R.string.reminder_weekday, weekDay, (1..7).toList(), label = { weekday(it) }) { weekDay = it }
                }
            }
            ReminderDivider()
            SettingsRow(stringResource(R.string.reminder_time), value = formatMinute(minute)) { timePicker = true }
        }
        BubbleButton(modifier = Modifier.fillMaxWidth(), onClick = {
            if (!activity.canAccessApp()) return@BubbleButton
            val target = when (kind) {
                ReminderEditorKind.FINANCE -> ReminderTarget(selected)
                ReminderEditorKind.DEBT -> ReminderTarget(ReminderKind.DEBT_REVIEW)
                ReminderEditorKind.GOAL -> ReminderTarget(ReminderKind.GOAL, goalId)
            }
            val day = when (cadence) {
                ReminderCadence.DAILY -> 1
                ReminderCadence.MONTHLY -> monthDay
                else -> weekDay
            }
            reminders.saveRule(target, cadence, day, minute)
            activity.requestReminderPermission()
            onBack()
        }) { Text(stringResource(if (original == null) R.string.reminder_enable else R.string.due_apply)) }
        if (original != null) {
            TextButton(onClick = { reminders.removeRule(original.target); onBack() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.reminder_disable))
            }
        }
    }
    if (timePicker && LocalRouteActive.current) {
        DebtReminderTimeDialog(minute, onDismiss = { timePicker = false }) { minute = it; timePicker = false }
    }
}

@Composable
internal fun ScheduleRow(title: String, rule: HabitRule?, onClick: () -> Unit) {
    val detail = rule?.let {
        val schedule = when (it.cadence) {
            ReminderCadence.DAILY -> stringResource(R.string.reminder_schedule_detail,
                stringResource(it.target.kind.financeLabel()), stringResource(it.cadence.label()))
            ReminderCadence.MONTHLY -> stringResource(R.string.reminder_schedule_detail,
                stringResource(it.cadence.label()), localNumber(it.dayOfPeriod))
            else -> stringResource(R.string.reminder_schedule_detail, stringResource(it.cadence.label()), weekday(it.dayOfPeriod))
        }
        stringResource(R.string.reminder_schedule_detail, schedule, formatMinute(it.minute))
    }
    SettingsRow(title, detail = detail, value = stringResource(if (rule == null) R.string.reminder_off else R.string.reminder_on),
        onClick = onClick)
}

@Composable
private fun <T> ChoiceRow(@StringRes title: Int, selected: T, values: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SettingsRow(stringResource(title), value = label(selected)) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            values.forEach { value -> DropdownMenuItem(text = { Text(label(value)) }, onClick = {
                expanded = false
                onSelect(value)
            }) }
        }
    }
}

@Composable
private fun ReminderPage(@StringRes title: Int, insets: PaddingValues, back: () -> Unit, content: @Composable () -> Unit) {
    BubbleScaffold(hostInsets = insets, contentPadding = PaddingValues(16.dp), topBar = {
        BubbleTopBar(title = stringResource(title), onBack = back, hostInsets = insets)
    }) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun NotificationSettings(activity: MainActivity, @StringRes description: Int) {
    BubbleGroup {
        SettingsRow(stringResource(R.string.reminder_system_settings), detail = stringResource(description)) {
            openNotificationSettings(activity)
        }
    }
}

@Composable private fun ReminderDivider() = HorizontalDivider(color = bubbleColors().border)
@Composable private fun reminderLocale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
@Composable private fun localNumber(n: Int): String = NumberFormat.getIntegerInstance(reminderLocale()).format(n)
@Composable private fun weekday(n: Int): String = DateFormatSymbols(reminderLocale()).weekdays[n % 7 + 1]
private fun ReminderKind.financeLabel() = if (this == ReminderKind.INCOME) R.string.revenues else R.string.expenses
private fun ReminderCadence.label() = when (this) {
    ReminderCadence.DAILY -> R.string.reminder_daily
    ReminderCadence.WEEKLY -> R.string.reminder_weekly
    ReminderCadence.FORTNIGHTLY -> R.string.reminder_fortnightly
    ReminderCadence.MONTHLY -> R.string.reminder_monthly
}
