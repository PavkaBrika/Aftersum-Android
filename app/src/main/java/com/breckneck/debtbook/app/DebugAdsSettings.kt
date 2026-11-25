package com.breckneck.debtbook.app

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class DebugAdsSettings(context: Context) {
    private val preferences = context.getSharedPreferences("debug_ad_settings", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(preferences.getBoolean(ADS_ENABLED, true))
    val enabled = _enabled.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(ADS_ENABLED, enabled) }
        _enabled.value = enabled
    }

    private companion object {
        const val ADS_ENABLED = "ads_enabled"
    }
}
