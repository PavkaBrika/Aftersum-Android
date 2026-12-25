package com.breckneck.debtbook.reminders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.text.util.LocalePreferences
import androidx.core.text.util.LocalePreferences.FirstDayOfWeek
import com.breckneck.debtbook.common.regionalDateLocale
import java.text.DateFormatSymbols
import java.util.Locale

internal data class ReminderWeekday(val isoDay: Int, val shortName: String, val name: String) {
    fun selected(mask: Int) = mask and (1 shl (isoDay - 1)) != 0
}

@Composable
internal fun reminderWeek(): List<ReminderWeekday> {
    val locale = regionalDateLocale()
    return remember(locale) { reminderWeek(locale) }
}

internal fun reminderWeek(locale: Locale): List<ReminderWeekday> {
    // Only rotate the presentation. HabitRule always stores Monday in bit zero.
    val first = listOf(
        FirstDayOfWeek.MONDAY, FirstDayOfWeek.TUESDAY, FirstDayOfWeek.WEDNESDAY,
        FirstDayOfWeek.THURSDAY, FirstDayOfWeek.FRIDAY, FirstDayOfWeek.SATURDAY, FirstDayOfWeek.SUNDAY,
    ).indexOf(LocalePreferences.getFirstDayOfWeek(locale)).coerceAtLeast(0)
    val names = DateFormatSymbols(locale)
    val short = names.shortWeekdays
    val full = names.weekdays
    return List(7) { offset ->
        val day = (first + offset) % 7 + 1
        val index = day % 7 + 1
        ReminderWeekday(day, short[index].trimEnd('.').replaceFirstChar { it.titlecase(locale) }, full[index])
    }
}
