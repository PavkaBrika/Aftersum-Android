package com.breckneck.debtbook.common

import android.content.Context
import android.content.res.Configuration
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
        Configuration(configuration).apply {
            setLocale(locale)
            screenLayout = configuration.screenLayout
        }
    }
    CompositionLocalProvider(LocalConfiguration provides calendarConfiguration, content = content)
}
