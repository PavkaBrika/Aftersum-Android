package com.breckneck.debtbook.reminders

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.inlineEnter
import com.breckneck.debtbook.core.ui.components.inlineExit
import com.breckneck.debtbook.core.ui.components.BubbleGroup
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.formatMinute
import java.text.DateFormatSymbols

@Composable
internal fun ReminderTime(minute: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val colors = bubbleColors()
    BubbleGroup(modifier) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.edit)) { picking = true }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.reminder_time), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                Text(formatMinute(minute), style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Medium, letterSpacing = 0.sp, color = colors.ink)
            }
            Box(Modifier.size(42.dp).background(colors.mint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(20.dp), tint = colors.onMint)
            }
        }
    }
    if (picking && enabled) {
        ReminderTimeDialog(minute, { picking = false }, startWithDial = true) {
            picking = false
            onChange(it)
        }
    }
}

@Composable
internal fun WeekdayPicker(
    selectedDays: Int,
    multiple: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val locale = reminderLocale()
    val names = remember(locale) { DateFormatSymbols(locale) }
    val selected = (1..7).filter { selectedDays and (1 shl (it - 1)) != 0 }
    val summary = when {
        selected.size == 7 -> stringResource(R.string.reminder_daily)
        selected.size == 1 -> weekday(selected.single()).replaceFirstChar { it.titlecase(locale) }
        else -> stringResource(R.string.reminder_days_selected, selected.size)
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)) {
        DayHeading(stringResource(if (multiple) R.string.reminder_repeat else R.string.reminder_weekday), summary)
        Row(if (multiple) Modifier else Modifier.selectableGroup()) {
            for (day in 1..7) {
                val bit = 1 shl (day - 1)
                val active = day in selected
                val index = day % 7 + 1
                val shortName = names.shortWeekdays[index].trimEnd('.').replaceFirstChar { it.titlecase(locale) }
                val selection = if (multiple) Modifier.toggleable(active, enabled && selectedDays != bit, Role.Checkbox) {
                    onSelect(day)
                } else Modifier.selectable(active, enabled, Role.RadioButton) { onSelect(day) }
                DayCell(shortName, active, outlined = true, modifier = Modifier.weight(1f)
                    .clip(CircleShape).testTag("weekday$day")
                    .semantics { contentDescription = names.weekdays[index] }
                    .then(selection))
            }
        }
    }
}

@Composable
internal fun MonthDayPicker(day: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 12.dp).selectableGroup()) {
        DayHeading(stringResource(R.string.reminder_monthday), localNumber(day))
        for (row in 0..4) {
            Row {
                for (column in 1..7) {
                    val number = row * 7 + column
                    if (number <= 31) {
                        DayCell(localNumber(number), day == number, outlined = false, modifier = Modifier.weight(1f)
                            .clip(CircleShape).testTag("monthDay$number")
                            .selectable(day == number, role = Role.RadioButton) { onSelect(number) })
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
        val hint = remember { MutableTransitionState(false) }
        val requester = remember { BringIntoViewRequester() }
        hint.targetState = day > 28
        LaunchedEffect(hint.isIdle, hint.currentState) {
            if (hint.isIdle && hint.currentState) requester.bringIntoView()
        }
        Column(Modifier.bringIntoViewRequester(requester).padding(bottom = 12.dp)) {
            AnimatedVisibility(visibleState = hint, enter = inlineEnter(), exit = inlineExit) {
                Text(stringResource(R.string.reminder_short_month), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = bubbleColors().muted)
            }
        }
    }
}

@Composable
private fun DayHeading(label: String, summary: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = bubbleColors().action, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DayCell(label: String, selected: Boolean, outlined: Boolean, modifier: Modifier = Modifier) {
    val colors = bubbleColors()
    val background by animateColorAsState(if (selected) colors.action else colors.paper, label = "Day fill")
    val ink by animateColorAsState(if (selected) colors.onAction else colors.ink, label = "Day label")
    BoxWithConstraints(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        val diameter = (maxWidth - 4.dp).coerceAtMost(44.dp)
        val size = if (outlined) 13.sp else 16.sp
        val limit = with(LocalDensity.current) { (diameter / (label.length * .68f + .4f)).toSp() }
        val fontSize = if (size > limit) limit else size
        Box(Modifier.size(diameter).clip(CircleShape).background(background)
            .then(if (outlined && !selected) Modifier.border(1.dp, colors.border, CircleShape) else Modifier),
            contentAlignment = Alignment.Center) {
            Text(label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                fontSize = fontSize, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderTimeDialog(
    minute: Int,
    onDismiss: () -> Unit,
    startWithDial: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    val colors = bubbleColors()
    val time = rememberTimePickerState(minute / 60, minute % 60, is24Hour = true)
    var dial by rememberSaveable { mutableStateOf(startWithDial) }
    val mode = if (dial) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input
    val palette = TimePickerDefaults.colors(
        clockDialColor = colors.fill,
        clockDialSelectedContentColor = colors.onAction,
        clockDialUnselectedContentColor = colors.ink,
        selectorColor = colors.action,
        containerColor = colors.paper,
        timeSelectorSelectedContainerColor = colors.mint,
        timeSelectorSelectedContentColor = colors.onMint,
        timeSelectorUnselectedContainerColor = colors.fill,
        timeSelectorUnselectedContentColor = colors.ink,
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TimePickerDialogDefaults.Title(mode) }
                TimePickerDialogDefaults.DisplayModeToggle({ dial = !dial }, mode, Modifier.testTag("timeMode"))
            }
        },
        confirmButton = {
            // Material measures the action row against the clock/input, not the window.
            // Let whole buttons wrap on narrow screens or at large font scales.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = colors.action) }
                TextButton({ onSelect(time.hour * 60 + time.minute) }, Modifier.testTag("timeConfirm")) {
                    Text(stringResource(R.string.due_apply), color = colors.action)
                }
            }
        },
    ) {
        if (dial) TimePicker(time, Modifier.testTag("timeDial"), colors = palette)
        else Box(Modifier.widthIn(min = 256.dp), contentAlignment = Alignment.Center) {
            TimeInput(time, Modifier.testTag("timeInput"), colors = palette)
        }
    }
}
