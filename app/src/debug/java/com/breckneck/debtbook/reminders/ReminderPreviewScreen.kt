package com.breckneck.debtbook.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.BubbleTopBar
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.debt.reminders.openNotificationSettings
import com.breckneck.debtbook.settings.SettingsRow
import com.breckneck.deptbook.domain.reminders.HabitOccurrence
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ReminderPreviewScreen(activity: MainActivity, hostInsets: PaddingValues, onBack: () -> Unit) {
    val ui by activity.habitReminders.ui.collectAsStateWithLifecycle()
    val pending by ReminderPreviews.pending.collectAsStateWithLifecycle()
    var delayed by rememberSaveable { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(emptySet<String>()) }
    LifecycleResumeEffect(Unit) {
        blocked = PreviewCase.entries.map { it.channel }.toSet().filterNot(activity::previewAllowed).toSet()
        onPauseOrDispose {}
    }
    val divider = bubbleColors().border
    BubbleScaffold(
        hostInsets = hostInsets,
        topBar = { BubbleTopBar(stringResource(R.string.dev_preview), onBack, hostInsets) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BubbleGroup {
                SettingsRow(stringResource(R.string.dev_delay), stringResource(R.string.dev_preview_hint),
                    checked = delayed) { delayed = !delayed }
                HorizontalDivider(color = divider)
                SettingsRow(stringResource(R.string.dev_clear_previews), stringResource(R.string.dev_pending, pending)) {
                    ReminderPreviews.clear(activity)
                }
                if (blocked.isNotEmpty()) {
                    HorizontalDivider(color = divider)
                    SettingsRow(stringResource(R.string.reminder_system_settings), stringResource(R.string.dev_blocked)) {
                        openNotificationSettings(activity)
                    }
                }
            }
            val repeats = remember(ui, blocked) { DebtReminders.get(activity).repeatTimes() }
            ScheduleSummary(ui, blocked, repeats)
            PreviewCase.entries.forEach { case ->
                val enabled = case.channel !in blocked
                BubbleSectionTitle(stringResource(case.label))
                BubbleGroup {
                    case.variants.forEachIndexed { index, alternate ->
                        if (index > 0) HorizontalDivider(color = divider)
                        val copy = case.text(alternate)
                        val prefix = when {
                            !enabled -> stringResource(R.string.dev_blocked)
                            case.pause -> stringResource(if (alternate) R.string.dev_day10 else R.string.dev_day7)
                            else -> null
                        }
                        SettingsRow(
                            title = stringResource(copy.title),
                            detail = listOfNotNull(prefix, stringResource(copy.body)).joinToString("\n"),
                            enabled = enabled,
                        ) { ReminderPreviews.send(activity, case, alternate, delayed) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleSummary(ui: HabitReminderUi, blocked: Set<String>, debtRepeats: List<Long>) {
    val formatter = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    val schedule = buildList {
        ui.state.armed?.slot?.let { slot ->
            if ((if (slot.afterPause) HabitReminders.PAUSE else HabitReminders.CHANNEL) !in blocked) {
                add(slot.at to slot.label())
            }
        }
        if (HabitReminders.CHANNEL !in blocked) {
            ui.state.deliveries.forEach { line -> line.snooze?.let { add(it to R.string.snooze_hour) } }
        }
        if (DebtReminders.CHANNEL !in blocked) {
            debtRepeats.forEach { add(it to R.string.dev_repeat_debt) }
            ui.dues.forEach { due ->
                due.minute?.let { add(DebtReminderPolicy.trigger(due.day, it) to R.string.due_notification_title) }
            }
        }
    }.sortedBy { it.first }.take(4)
    BubbleSectionTitle(stringResource(R.string.dev_real_schedule))
    BubbleGroup {
        if (schedule.isEmpty()) {
            val reason = when {
                blocked.isNotEmpty() -> R.string.dev_blocked
                ui.state.rules.isEmpty() && ui.state.goalDue == null && ui.state.debtDue == null ->
                    R.string.dev_rules_off
                else -> R.string.dev_no_eligible
            }
            SettingsRow(stringResource(R.string.dev_no_schedule), stringResource(reason))
        }
        schedule.forEachIndexed { index, (at, label) ->
            if (index > 0) HorizontalDivider(color = bubbleColors().border)
            SettingsRow(stringResource(label), formatter.format(Date(at)))
        }
        val disabled = ui.dues.count { it.minute == null }
        if (disabled > 0) {
            HorizontalDivider(color = bubbleColors().border)
            SettingsRow(stringResource(R.string.dev_disabled_debts, disabled))
        }
    }
}

private fun HabitOccurrence.label() = when {
    afterPause -> R.string.pause_channel
    deadline != null -> R.string.goal_deadlines
    target.kind == ReminderKind.GOAL -> R.string.reminder_goal
    else -> R.string.reminder_finance
}
