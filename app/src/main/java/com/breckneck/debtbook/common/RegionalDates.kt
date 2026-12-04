package com.breckneck.debtbook.common

import android.content.Context
import android.content.res.Configuration
import android.os.Build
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

@Composable
internal fun WithRegionalCalendarLocale(content: @Composable () -> Unit) {
    val locale = regionalDateLocale()
    val configuration = LocalConfiguration.current
    val calendarConfiguration = remember(configuration, locale) {
        // Material 3 uses java.time on API 26+, where the ISO calendar key is iso8601.
        val pickerLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("ca", "iso8601").build()
        } else {
            locale
        }
        Configuration(configuration).apply {
            setLocale(pickerLocale)
            screenLayout = configuration.screenLayout
        }
    }
    CompositionLocalProvider(LocalConfiguration provides calendarConfiguration, content = content)
}
