package com.breckneck.debtbook.reminders

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.LocalRouteActive
import com.breckneck.debtbook.core.ui.components.BubbleButton
import com.breckneck.debtbook.core.ui.components.BubbleDirectionTabs
import com.breckneck.debtbook.core.ui.components.BubbleFormScroll
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleOutlinedButton
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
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
            androidx.compose.animation.AnimatedVisibility(debtsOn, enter = inlineEnter(), exit = inlineExit) {
                SettingsRow(stringResource(R.string.debt_time), value = formatMinute(ui.state.debtMinute)) { picking = true }
            }
        }
        if (picking) ReminderTimeDialog(ui.state.debtMinute, { picking = false }) {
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
    val colors = bubbleColors()
    BubbleScaffold(
        hostInsets = hostInsets,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        topBar = { BubbleTopBar(stringResource(R.string.reminder_goal), onBack, hostInsets) },
        bottomAction = {
            BubbleButton(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), onClick = {
                if (!activity.canAccessApp()) return@BubbleButton
                val target = ReminderTarget(ReminderKind.GOAL, goalId)
                val day = if (cadence == ReminderCadence.MONTHLY) monthDay else weekDay
                reminders.saveRule(target, cadence, day, minute)
                activity.requestReminderPermission()
                onBack()
            }) { Text(stringResource(if (original == null) R.string.reminder_enable else R.string.due_apply)) }
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        BubbleFormScroll(
            padding = PaddingValues(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding(),
            ),
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReminderTime(minute, { minute = it }, Modifier.testTag("goalReminderTime"))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 290.dp * LocalDensity.current.fontScale
                val frequency = stringResource(R.string.reminder_frequency)
                BubbleDirectionTabs(
                    modifier = Modifier.semantics { contentDescription = frequency },
                    directions = cadences, selected = cadence, indicatorColor = colors.action, enabled = true,
                    orientation = if (compact) Orientation.Vertical else Orientation.Horizontal,
                    onSelect = { cadence = it },
                ) { option, selected ->
                    Text(stringResource(option.label()), Modifier.padding(horizontal = 6.dp),
                        color = if (selected) colors.onAction else colors.ink, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            BubbleGroup {
                AnimatedContent(cadence, label = "Goal reminder frequency") { frequency ->
                    if (frequency == ReminderCadence.MONTHLY) {
                        MonthDayPicker(monthDay, { monthDay = it })
                    } else {
                        WeekdayPicker(1 shl (weekDay - 1), multiple = false, onSelect = { weekDay = it })
                    }
                }
            }
            if (!ui.allowed && (ui.state.permissionRequested || original != null || !reminders.needsPermission())) {
                NotificationSettings(activity, R.string.reminder_notifications_off)
            }
            if (original != null) {
                BubbleOutlinedButton({ reminders.removeRule(original.target); onBack() }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.reminder_disable), color = colors.danger)
                }
            }
        }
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
@Composable internal fun reminderLocale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
@Composable internal fun localNumber(n: Int): String = NumberFormat.getIntegerInstance(reminderLocale()).format(n)
@Composable internal fun weekday(n: Int): String = DateFormatSymbols(reminderLocale()).weekdays[n % 7 + 1]
private fun ReminderCadence.label() = when (this) {
    ReminderCadence.DAILY -> R.string.reminder_daily
    ReminderCadence.WEEKLY -> R.string.reminder_weekly
    ReminderCadence.MONTHLY -> R.string.reminder_monthly
}
