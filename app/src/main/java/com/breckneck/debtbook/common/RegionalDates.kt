package com.breckneck.debtbook.common

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.LocaleManagerCompat
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Date
import java.util.Locale

internal fun Context.regionalDateLocale(): Locale {
    val locale = LocaleManagerCompat.getSystemLocales(this)[0] ?: Locale.getDefault()
    return Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("ca", "gregory").build()
}

@Composable
internal fun regionalDateLocale(): Locale {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { context.regionalDateLocale() }
}

@Composable
internal fun regionalDate(day: String): String = LedgerDate.display(day, regionalDateLocale())

@Composable
internal fun regionalDate(date: Date): String = regionalDate(LedgerDate.fromDate(date))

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
