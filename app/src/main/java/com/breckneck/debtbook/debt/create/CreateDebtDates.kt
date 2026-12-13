package com.breckneck.debtbook.debt.create

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.common.regionalDate
import com.breckneck.debtbook.core.ui.components.BubbleFieldRow
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.DebtDateSheet
import com.breckneck.debtbook.debt.reminders.DebtReminderControl
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.debt.reminders.formatMinute
import com.breckneck.debtbook.debt.reminders.inheritedMinute
import com.breckneck.debtbook.debt.reminders.openNotificationSettings
import com.breckneck.debtbook.reminders.*
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.LedgerDate

@Composable
internal fun DebtEntryDate(vm: CreateDebtViewModel, journalEntry: Boolean = false) {
    val date by vm.date.observeAsState()
    val due by vm.dueDay.observeAsState()
    val saving by vm.isSaving.observeAsState(false)
    var open by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val title = stringResource(if (journalEntry) R.string.journal_entry_date else R.string.debt_entry_date)
    BubbleFieldRow(Icons.Outlined.DateRange, title, Modifier.testTag("createDebtDate")
        .clickable(enabled = !saving && !vm.hasRepayments) { focus.clearFocus(); open = true }) {
        Text(date?.let { regionalDate(it) }.orEmpty())
    }
    if (open) {
        val today = LedgerDate.today()
        val lastDay = if (journalEntry) today else due?.let { minOf(today, it) } ?: today
        DebtDateSheet(title = title, initialDay = date, maxDay = lastDay,
            confirmText = stringResource(R.string.due_apply), onDismiss = { open = false }
        ) { day, _ -> day?.let(vm::setStoredDate) }
    }
}

@Composable
internal fun DebtDueFields(vm: CreateDebtViewModel, revealFormEnd: suspend () -> Unit) {
    val due by vm.dueDay.observeAsState()
    if (!vm.canRemind) {
        BubbleFieldRow(Icons.Outlined.DateRange, stringResource(R.string.debt_deadline), Modifier.testTag("createDebtDue")) {
            Text(due?.let { regionalDate(it) } ?: stringResource(R.string.debt_no_due))
        }
        return
    }
    val date by vm.date.observeAsState()
    val minute by vm.minute.observeAsState(DebtReminderPolicy.DEFAULT_MINUTE)
    val reminder by vm.remind.observeAsState(false)
    val saving by vm.isSaving.observeAsState(false)
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    var timeOpen by rememberSaveable { mutableStateOf(false) }
    var revealTime by rememberSaveable { mutableStateOf(false) }
    var requestedPermission by rememberSaveable { mutableStateOf(false) }
    val colors = bubbleColors()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val keyboard = LocalSoftwareKeyboardController.current
    val reminders = remember(context) { DebtReminders.get(context) }
    var allowed by remember { mutableStateOf(reminders.allowed()) }
    val schedulable = due?.let(DebtReminderPolicy::canSchedule) == true

    fun enableReminder() {
        if (due != null && schedulable) {
            vm.setDueDraft(due, minute)
            revealTime = true
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        reminderAnalytics.event(ReminderEvent.PERMISSION, Scenario.DEBT_DUE, Origin.ANDROID,
            outcome = if (it) Outcome.GRANTED else Outcome.DENIED)
        allowed = reminders.allowed()
        if (allowed) enableReminder()
    }
    DisposableEffect(lifecycle, reminders) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = reminders.allowed()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    BubbleFieldRow(
        Icons.Outlined.DateRange,
        stringResource(R.string.debt_deadline),
        Modifier.testTag("createDebtDue").clickable(enabled = !saving, role = Role.Button) { focus.clearFocus(); calendarOpen = true },
    ) { Text(due?.let { regionalDate(it) } ?: stringResource(R.string.debt_no_due)) }

    val habits = HabitReminders.get(context)
    val rules by habits.ui.collectAsState()
    var choice by rememberSaveable { mutableStateOf(vm.deadlineChoice) }
    val showOffer = schedulable && ReminderSection.DEBTS.name !in rules.state.dueAsked &&
        (!calendarOpen || choice != DeadlineChoice.UNSEEN)
    DeadlineFormOffer(ReminderSection.DEBTS, showOffer, choice, !saving, revealFormEnd) {
        choice = it
        vm.deadlineChoice = it
    }
    HorizontalDivider(color = colors.border)
    var off by rememberSaveable { mutableStateOf(vm.overrideOff ?: (vm.existingId in rules.state.dueOff)) }
    val inherited = rules.state.inheritedMinute(due, choice)
    DebtReminderControl(
        custom = reminder,
        off = off,
        inherited = inherited,
        onEditTime = { focus.clearFocus(); timeOpen = true },
        modifier = Modifier.testTag("createDebtReminder"),
        enabled = !saving && (schedulable || reminder),
        onReset = {
            off = false
            vm.overrideOff = false
            vm.setDueDraft(due, null)
        },
        onToggle = { checked ->
            off = !checked
            vm.overrideOff = !checked
            if (!checked) {
                revealTime = false
                vm.setDueDraft(due, null)
            } else {
                allowed = reminders.allowed()
                enableReminder()
                if (!allowed) {
                    requestedPermission = true
                    if (!rules.state.permissionRequested && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            context, Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        habits.markPermissionRequested()
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
        },
    )
    val timeVisibility = remember { MutableTransitionState(reminder) }
    timeVisibility.targetState = reminder
    LaunchedEffect(revealTime, timeVisibility.isIdle, timeVisibility.currentState) {
        if (revealTime && timeVisibility.isIdle && timeVisibility.currentState) {
            withFrameNanos {}
            revealFormEnd()
            revealTime = false
        }
    }
    AnimatedVisibility(visibleState = timeVisibility, enter = inlineEnter(), exit = inlineExit) {
        Column {
            HorizontalDivider(color = colors.border)
            BubbleFieldRow(
                Icons.Outlined.Schedule,
                stringResource(R.string.debt_time),
                Modifier.testTag("createDebtReminderTime").clickable(enabled = !saving, role = Role.Button) {
                    focus.clearFocus()
                    timeOpen = true
                },
            ) { Text(formatMinute(minute)) }
            if (vm.hasPastReminder()) Text(
                stringResource(R.string.debt_future_time),
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp).testTag("debtReminderTimeError")
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (requestedPermission && !allowed) {
        Text(
            stringResource(R.string.due_permission_denied),
            Modifier.padding(horizontal = 14.dp, vertical = 6.dp).testTag("duePermissionStatus"),
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { openNotificationSettings(context) }, enabled = !saving) {
            Text(stringResource(R.string.due_notification_settings))
        }
    }

    if (calendarOpen) {
        DebtDateSheet(
            title = stringResource(R.string.debt_deadline),
            initialDay = due,
            minDay = date?.let(LedgerDate::canonical),
            clearable = true,
            confirmText = stringResource(R.string.due_apply),
            onDismiss = { calendarOpen = false; keyboard?.hide() },
        ) { day, _ ->
            val retainedMinute = minute.takeIf { reminder && day?.let(DebtReminderPolicy::canSchedule) == true }
            vm.setDueDraft(day, retainedMinute)
        }
    }
    if (timeOpen) {
        ReminderTimeDialog(if (reminder) minute else inherited ?: minute, { timeOpen = false }) {
            off = false
            vm.overrideOff = false
            vm.setDueDraft(due, it)
            timeOpen = false
        }
    }
}
