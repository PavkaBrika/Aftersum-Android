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
    private val _maxStage = MutableStateFlow(preferences.getBoolean(MAX_STAGE, false))
    val maxStage = _maxStage.asStateFlow()
    private val _adRemovalBannerEnabled = MutableStateFlow(preferences.getBoolean(AD_REMOVAL_BANNER, false))
    val adRemovalBannerEnabled = _adRemovalBannerEnabled.asStateFlow()
    private val _interstitialPaywallEnabled = MutableStateFlow(preferences.getBoolean(INTERSTITIAL_PAYWALL, false))
    val interstitialPaywallEnabled = _interstitialPaywallEnabled.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(ADS_ENABLED, enabled) }
        _enabled.value = enabled
    }

    fun setMaxStage(enabled: Boolean) {
        preferences.edit { putBoolean(MAX_STAGE, enabled) }
        _maxStage.value = enabled
    }

    fun setAdRemovalBannerEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(AD_REMOVAL_BANNER, enabled) }
        _adRemovalBannerEnabled.value = enabled
    }

    fun setInterstitialPaywallEnabled(enabled: Boolean) {
        preferences.edit { putBoolean(INTERSTITIAL_PAYWALL, enabled) }
        _interstitialPaywallEnabled.value = enabled
    }

    private companion object {
        const val AD_REMOVAL_BANNER = "ad_removal_banner_enabled"
        const val INTERSTITIAL_PAYWALL = "interstitial_paywall_enabled"
        const val ADS_ENABLED = "enabled"
        const val MAX_STAGE = "max_stage"
    }
}
