package com.breckneck.debtbook.common

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.ConfigurationCompat
import java.util.Locale

/** AppCompat can change the process default. Money follows the device even with an app override. */
internal object MoneyRegion {
    var locale by mutableStateOf(Locale.getDefault())
        private set

    fun refresh(context: Context) {
        locale = LocaleManagerCompat.getSystemLocales(context)[0]
            ?: ConfigurationCompat.getLocales(context.resources.configuration)[0]
            ?: Locale.getDefault()
    }
}
