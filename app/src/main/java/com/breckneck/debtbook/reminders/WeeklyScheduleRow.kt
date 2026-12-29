package com.breckneck.debtbook.reminders

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleListRow
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.debt.reminders.formatMinute
import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence

@Composable
internal fun ReminderSettingsRow(title: String, rule: HabitRule?, onClick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        // Finance rules use DAILY even when they apply to just a few weekdays.
        if (rule == null || rule.cadence == ReminderCadence.MONTHLY || rule.dayMask == 127) {
            ScheduleRow(title, rule, onClick)
            return@BoxWithConstraints
        }
        val week = reminderWeek()
        val label = MaterialTheme.typography.bodySmall
        val bold = label.copy(fontWeight = FontWeight.Bold)
        val measurer = rememberTextMeasurer()
        val gap = 6.dp
        val padding = 16.dp
        val cellWidth = with(LocalDensity.current) {
            (constraints.maxWidth - padding.roundToPx() * 2 - gap.roundToPx() * 6) / 7
        }
        if (week.any { measurer.measure(it.shortName, bold).size.width > cellWidth }) {
            ScheduleRow(title, rule, onClick)
            return@BoxWithConstraints
        }

        val colors = bubbleColors()
        val time = formatMinute(rule.minute)
        val days = week.filter { it.selected(rule.dayMask) }.joinToString(", ") { it.name }
        val detail = stringResource(R.string.reminder_schedule_detail, days, time)
        val enabled = stringResource(R.string.reminder_on)
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .semantics { stateDescription = "$detail, $enabled" }
                .padding(horizontal = padding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BubbleListRow(spacing = gap, trailing = {
                Text(time, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = colors.ink)
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.muted)
            }) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (day in week) {
                    WeekdayMark(day.shortName, day.selected(rule.dayMask), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun WeekdayMark(name: String, active: Boolean, modifier: Modifier) {
    val colors = bubbleColors()
    val thickness by animateDpAsState(if (active) 6.dp else 2.dp, label = "Weekday thickness")
    val mark by animateColorAsState(if (active) colors.action else colors.action.copy(alpha = .32f),
        label = "Weekday mark")
    val ink by animateColorAsState(if (active) colors.ink else colors.muted, label = "Weekday text")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp), contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxWidth().height(thickness).background(mark, CircleShape))
        }
        Text(name, style = MaterialTheme.typography.bodySmall, color = ink,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}
