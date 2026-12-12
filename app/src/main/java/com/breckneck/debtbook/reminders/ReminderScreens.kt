package com.breckneck.debtbook.reminders

import androidx.annotation.StringRes
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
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

@Composable
internal fun FinanceReminderOffer(activity: MainActivity, ready: Boolean, visit: String, onConfigure: () -> Unit) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    if (!ready || !LocalRouteActive.current || !activity.canAccessApp() || !ui.state.showFinanceOfferCard(visit)) return
    BubbleGroup(Modifier.padding(top = 12.dp).testTag("financeReminderOfferCard").onGloballyPositioned {
        if (ui.state.lastVisitShown != visit && !it.boundsInWindow().isEmpty) reminders.shown(visit)
    }) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.NotificationsNone, null, tint = bubbleColors().action)
                Text(
                    stringResource(R.string.reminder_finance_offer),
                    Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = reminders::dismissFinanceOfferCard, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.reminder_dismiss))
                }
            }
            TextButton(onClick = {
                reminderAnalytics.event(ReminderEvent.CONFIGURE, Scenario.FINANCE, Origin.CARD)
                onConfigure()
            }) { Text(stringResource(R.string.reminder_configure)) }
        }
    }
}

@Composable
internal fun RemindersScreen(
    activity: MainActivity,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    onEditGoal: (Int) -> Unit,
    onDue: (DueReminderRow) -> Unit,
) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    var configuringFinance by rememberSaveable { mutableStateOf(false) }
    ReminderPage(R.string.reminders_title, hostInsets, onBack) {
        if (!ui.allowed) NotificationSettings(activity, R.string.reminder_notifications_off)
        BubbleGroup {
            ScheduleRow(stringResource(R.string.reminder_finance), ui.state.financeRule) { configuringFinance = true }
        }
        val goalsOn = ui.state.goalDue != null
        val debtsOn = ui.state.debtDue != null
        var picking by rememberSaveable { mutableStateOf(false) }
        BubbleGroup {
            SettingsRow(stringResource(R.string.goal_deadlines), stringResource(R.string.goal_deadlines_detail),
                checked = goalsOn) {
                reminders.deadline(ReminderSection.GOALS, !goalsOn)
                if (!goalsOn) activity.requestReminderPermission()
            }
            ReminderDivider()
            SettingsRow(stringResource(R.string.reminder_due_list), stringResource(R.string.debt_deadlines_detail),
                checked = debtsOn) {
                reminders.deadline(ReminderSection.DEBTS, !debtsOn)
                if (!debtsOn) activity.requestReminderPermission()
            }
            androidx.compose.animation.AnimatedVisibility(debtsOn) {
                SettingsRow(stringResource(R.string.debt_time), value = formatMinute(ui.state.debtMinute)) { picking = true }
            }
        }
        if (picking) DebtReminderTimeDialog(ui.state.debtMinute, { picking = false }) {
            reminders.deadline(ReminderSection.DEBTS, true, it)
            picking = false
        }
        BubbleSectionTitle(stringResource(R.string.reminder_goal_list))
        BubbleGroup {
            val goals = ui.state.rules.filter { it.target.kind == ReminderKind.GOAL }
            if (goals.isEmpty()) SettingsRow(stringResource(R.string.reminder_off), detail = stringResource(R.string.reminder_goals_info))
            goals.forEachIndexed { index, rule ->
                if (index > 0) ReminderDivider()
                ScheduleRow(ui.goalNames[rule.target.goalId] ?: stringResource(R.string.reminder_goal), rule) {
                    onEditGoal(rule.target.goalId)
                }
            }
        }
        BubbleSectionTitle(stringResource(R.string.reminder_due_list))
        if (!ui.dueAllowed && (debtsOn || ui.dues.isNotEmpty())) NotificationSettings(activity, R.string.reminder_due_blocked)
        BubbleGroup {
            if (ui.dues.isEmpty()) SettingsRow(stringResource(R.string.reminder_no_due))
            ui.dues.forEachIndexed { index, row ->
                if (index > 0) ReminderDivider()
                val label = stringResource(when {
                    row.minute == null -> R.string.reminder_off
                    row.custom -> R.string.custom_time
                    else -> R.string.follow_default
                })
                SettingsRow(row.person, detail = LedgerDate.display(row.day, reminderLocale()) + " · " + label,
                    value = row.minute?.let(::formatMinute)) { onDue(row) }
            }
        }
    }
    if (configuringFinance && LocalRouteActive.current && activity.canAccessApp()) {
        FinanceReminderSheet(activity, onDismiss = { configuringFinance = false })
    }
}

@Composable
internal fun GoalReminderEditorScreen(
    activity: MainActivity,
    goalId: Int,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    val original = ui.state.goalRule(goalId)
    val cadences = listOf(ReminderCadence.WEEKLY, ReminderCadence.MONTHLY)
    var cadence by rememberSaveable { mutableStateOf(original?.cadence ?: cadences.first()) }
    var weekDay by rememberSaveable { mutableIntStateOf(original?.takeUnless { it.cadence == ReminderCadence.MONTHLY }?.dayOfPeriod ?: 5) }
    var monthDay by rememberSaveable { mutableIntStateOf(original?.takeIf { it.cadence == ReminderCadence.MONTHLY }?.dayOfPeriod ?: 1) }
    var minute by rememberSaveable { mutableIntStateOf(original?.minute ?: 18 * 60) }
    var timePicker by rememberSaveable { mutableStateOf(false) }
    ReminderPage(R.string.reminder_goal, hostInsets, onBack) {
        if (!ui.allowed) NotificationSettings(activity, R.string.reminder_notifications_off)
        BubbleGroup {
            ChoiceRow(R.string.reminder_frequency, cadence, cadences, label = { stringResource(it.label()) }) { cadence = it }
            ReminderDivider()
            if (cadence == ReminderCadence.MONTHLY) {
                ChoiceRow(R.string.reminder_monthday, monthDay, (1..31).toList(), label = { localNumber(it) }) { monthDay = it }
            } else {
                ChoiceRow(R.string.reminder_weekday, weekDay, (1..7).toList(), label = { weekday(it) }) { weekDay = it }
            }
            ReminderDivider()
            SettingsRow(stringResource(R.string.reminder_time), value = formatMinute(minute)) { timePicker = true }
        }
        BubbleButton(modifier = Modifier.fillMaxWidth(), onClick = {
            if (!activity.canAccessApp()) return@BubbleButton
            val target = ReminderTarget(ReminderKind.GOAL, goalId)
            val day = if (cadence == ReminderCadence.MONTHLY) monthDay else weekDay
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
            ReminderCadence.DAILY -> if (it.weekdays == 127) stringResource(it.cadence.label())
                else (1..7).filter { day -> it.weekdays and (1 shl (day - 1)) != 0 }
                    .map { day -> weekday(day) }.joinToString(", ")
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
internal fun ReminderPage(@StringRes title: Int, insets: PaddingValues, back: () -> Unit, content: @Composable () -> Unit) {
    BubbleScaffold(hostInsets = insets, contentPadding = PaddingValues(16.dp), topBar = {
        BubbleTopBar(title = stringResource(title), onBack = back, hostInsets = insets)
    }) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
internal fun NotificationSettings(activity: MainActivity, @StringRes description: Int) {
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
private fun ReminderCadence.label() = when (this) {
    ReminderCadence.DAILY -> R.string.reminder_daily
    ReminderCadence.WEEKLY -> R.string.reminder_weekly
    ReminderCadence.MONTHLY -> R.string.reminder_monthly
}

@Composable
internal fun DeadlineOffer(section: ReminderSection, choice: Int, change: (Int) -> Unit) {
    val reminders = HabitReminders.get(androidx.compose.ui.platform.LocalContext.current)
    val ui by reminders.ui.collectAsStateWithLifecycle()
    if (section.name in ui.state.dueAsked) return
    Column(Modifier.padding(12.dp).onGloballyPositioned {
        if (!it.boundsInWindow().isEmpty && choice == 0) {
            reminderAnalytics.event(ReminderEvent.SHOWN, if (section == ReminderSection.GOALS) Scenario.GOAL_DUE else Scenario.DEBT_DUE, Origin.FORM)
            change(1)
        }
    }) {
        Text(stringResource(if (section == ReminderSection.GOALS) R.string.goal_deadlines_detail
            else R.string.debt_deadlines_detail))
        Row {
            TextButton(onClick = { change(2) }, enabled = choice != 2) { Text(stringResource(R.string.reminder_enable)) }
            TextButton(onClick = {
                reminderAnalytics.event(ReminderEvent.CLOSED,
                    if (section == ReminderSection.GOALS) Scenario.GOAL_DUE else Scenario.DEBT_DUE, Origin.FORM)
                change(3)
            }, enabled = choice != 3) { Text(stringResource(R.string.reminder_not_now)) }
        }
    }
}

internal fun MainActivity.commitDeadline(section: ReminderSection, choice: Int) {
    if (choice == 0 || section.name in habitReminders.ui.value.state.dueAsked) return
    habitReminders.deadline(section, choice == 2, origin = Origin.FORM)
    if (choice == 2) requestReminderPermission()
}

@Composable
internal fun GoalOffer(activity: MainActivity, id: Int, configure: () -> Unit) {
    val reminders = activity.habitReminders
    val ui by reminders.ui.collectAsStateWithLifecycle()
    var visible by rememberSaveable(id) { mutableStateOf(false) }
    val active = LocalRouteActive.current
    androidx.compose.runtime.LaunchedEffect(active) { if (!active) visible = false }
    if (!active || ui.state.goalRule(id) != null || (!visible && id !in ui.state.newGoals)) return
    Row(Modifier.fillMaxWidth().onGloballyPositioned {
        if (!visible && !it.boundsInWindow().isEmpty) {
            visible = true
            reminderAnalytics.event(ReminderEvent.SHOWN, Scenario.TOP_UP, Origin.CARD)
            reminders.goalSeen(id)
        }
    }, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { visible = false; reminderAnalytics.event(ReminderEvent.CONFIGURE, Scenario.TOP_UP, Origin.CARD); configure() }, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.reminder_configure) + " · " + stringResource(R.string.reminder_goal))
        }
        IconButton(onClick = { visible = false; reminderAnalytics.event(ReminderEvent.CLOSED, Scenario.TOP_UP, Origin.CARD) }) {
            Icon(Icons.Outlined.Close, stringResource(R.string.reminder_dismiss))
        }
    }
}
