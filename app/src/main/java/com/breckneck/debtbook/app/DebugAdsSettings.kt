package com.breckneck.debtbook.app

import android.content.Context
import androidx.core.content.edit
import com.breckneck.debtbook.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class DebugAdsSettings(context: Context) {
    private val preferences = context.getSharedPreferences("dev_ads", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(
        if (preferences.contains(ADS_ENABLED)) {
            preferences.getBoolean(ADS_ENABLED, BuildConfig.DEMO_ADS)
        } else {
            context.getSharedPreferences("debug_ad_settings", Context.MODE_PRIVATE)
                .getBoolean("ads_enabled", BuildConfig.DEMO_ADS)
        }
    )
    val enabled = _enabled.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(ADS_ENABLED, enabled) }
        _enabled.value = enabled
    }

    private companion object {
        const val ADS_ENABLED = "enabled"
    }
}
