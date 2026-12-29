package com.breckneck.debtbook.common

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.core.os.ConfigurationCompat
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.util.LedgerDate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal fun Context.regionalDateLocale(): Locale = resources.configuration.regionalDateLocale()

private fun Configuration.regionalDateLocale(): Locale {
    val locale = ConfigurationCompat.getLocales(this)[0] ?: Locale.getDefault()
    return Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("ca", "gregory").build()
}

@Composable
internal fun regionalDateLocale(): Locale {
    val configuration = LocalConfiguration.current
    return remember(configuration) { configuration.regionalDateLocale() }
}

@Composable
internal fun regionalDate(day: String): String = LedgerDate.display(day, regionalDateLocale())

@Composable
internal fun regionalDate(date: Date): String = regionalDate(LedgerDate.fromDate(date))

@Composable
internal fun dayHeading(day: String, today: String): String {
    if (day == today) return stringResource(R.string.finance_today)
    val yesterday = remember(today) {
        val calendar = Calendar.getInstance().apply {
            time = requireNotNull(LedgerDate.localDate(today))
            add(Calendar.DATE, -1)
        }
        LedgerDate.fromDate(calendar.time)
    }
    if (day == yesterday) return stringResource(R.string.finance_yesterday)
    if (day.take(4) != today.take(4)) return regionalDate(day)
    val locale = regionalDateLocale()
    return remember(day, locale) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale)
            .format(requireNotNull(LedgerDate.localDate(day)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WithRegionalCalendarLocale(content: @Composable (DatePickerFormatter) -> Unit) {
    val regionalLocale = regionalDateLocale()
    val configuration = LocalConfiguration.current
    val calendarConfiguration = remember(configuration, regionalLocale) {
        // java.time defaults to ISO without a calendar keyword. Keep the regional week rules.
        val pickerLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Locale.Builder().setLocale(regionalLocale).setUnicodeLocaleKeyword("ca", null).build()
        } else {
            regionalLocale
        }
        Configuration(configuration).apply {
            setLocale(pickerLocale)
            screenLayout = configuration.screenLayout
        }
    }
    val dateFormatter = remember(regionalLocale) {
        // Use Gregorian labels even in regions whose ICU default calendar differs.
        val formatter = DatePickerDefaults.dateFormatter()
        object : DatePickerFormatter {
            override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? =
                formatter.formatMonthYear(monthMillis, regionalLocale)

            override fun formatDate(dateMillis: Long?, locale: Locale, forContentDescription: Boolean): String? =
                formatter.formatDate(dateMillis, regionalLocale, forContentDescription)
        }
    }
    CompositionLocalProvider(LocalConfiguration provides calendarConfiguration) {
        content(dateFormatter)
    }
}
