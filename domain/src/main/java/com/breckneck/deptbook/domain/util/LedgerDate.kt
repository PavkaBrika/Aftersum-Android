package com.breckneck.deptbook.domain.util

import java.text.DateFormat
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A day has no time zone. Unknown legacy text remains available verbatim. */
object LedgerDate {
    private val utc = TimeZone.getTimeZone("UTC")
    private val isoDay = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    // The same parser is used for every row in a history. Never share mutable formats across threads.
    private val isoFormats = ThreadLocal<SimpleDateFormat>()
    private fun isoFormat() = isoFormats.get()
        ?: formatter("yyyy-MM-dd", Locale.ROOT).also(isoFormats::set)

    private class DisplayFormat(val locale: Locale) {
        val format = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).apply { timeZone = utc }
    }
    private val displayFormats = ThreadLocal<DisplayFormat>()
    private val dottedYearFirst = Regex("[0-9]{4}\\.[0-9]{2}\\.[0-9]{2}")
    private val legacyLocales = listOf(Locale.ENGLISH, Locale.forLanguageTag("ru"), Locale.GERMAN, Locale.FRENCH)
    // Older versions saved the date label, including the localized year suffix.
    private val legacyPatterns = listOf("d MMM yyyy", "d MMM yyyy 'г'.", "d MMM yyyy 'г.'", "d MMM yyyy 'j.'", "d MMM yyyy 'y.'", "d MMM yyyy 'a'")
    private fun formatter(pattern: String, locale: Locale) = SimpleDateFormat(pattern, locale).apply {
        isLenient = false
        timeZone = utc
    }
    private fun parse(text: String, pattern: String, locale: Locale): Date? {
        val position = ParsePosition(0)
        val parser = if (pattern == "yyyy-MM-dd" && locale == Locale.ROOT) isoFormat() else formatter(pattern, locale)
        return parser.parse(text, position)?.takeIf { position.index == text.length }
    }
    fun day(year: Int, month: Int, day: Int): String {
        val calendar = Calendar.getInstance(utc, Locale.ROOT).apply {
            clear()
            isLenient = false
            set(year, month, day)
        }
        return isoFormat().format(calendar.time)
    }
    fun fromDate(date: Date): String = Calendar.getInstance(Locale.ROOT).apply { time = date }.let {
        day(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH))
    }
    fun localDate(day: String): Date? {
        if (canonical(day) != day) return null
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }.parse("$day 12:00")
    }
    fun pickerMillis(day: String): Long {
        require(canonical(day) == day)
        return requireNotNull(parse(day, "yyyy-MM-dd", Locale.ROOT)).time
    }
    fun dayFromPickerMillis(millis: Long): String = isoFormat().format(Date(millis))
    fun fromPickerMillis(millis: Long): Date = requireNotNull(localDate(dayFromPickerMillis(millis)))
    fun today(): String = Calendar.getInstance(Locale.ROOT).let {
        day(it.get(Calendar.YEAR), it.get(Calendar.MONTH), it.get(Calendar.DAY_OF_MONTH))
    }
    fun canonical(text: String): String? {
        if (isoDay.matches(text)) {
            return parse(text, "yyyy-MM-dd", Locale.ROOT)?.let { text }
        }
        // Numeric dates such as 01/02/2024 are deliberately never guessed.
        val candidates = mutableSetOf<String>()
        for (locale in legacyLocales) {
            for (pattern in legacyPatterns) {
                parse(text, pattern, locale)?.let {
                    candidates += isoFormat().format(it)
                }
            }
        }
        return candidates.singleOrNull()
    }
    fun display(text: String, locale: Locale = Locale.getDefault()): String {
        val display = displayFormats.get()?.takeIf { it.locale == locale }
            ?: DisplayFormat(locale).also(displayFormats::set)
        return display(text, display.format)
    }

    fun display(text: String, formatter: DateFormat): String {
        val date = if (dottedYearFirst.matches(text)) text.replace('.', '-') else text
        val iso = if (isoDay.matches(date)) date else canonical(date) ?: return text
        return parse(iso, "yyyy-MM-dd", Locale.ROOT)?.let(formatter::format) ?: text
    }

    // Known days sort chronologically; unresolved legacy strings sort stably after them.
    fun sortKey(text: String): String = canonical(text)?.let { "0:$it" } ?: "1:$text"
}
