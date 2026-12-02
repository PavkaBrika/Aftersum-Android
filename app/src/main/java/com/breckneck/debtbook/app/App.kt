package com.breckneck.debtbook.app

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.breckneck.debtbook.BuildConfig
import com.yandex.mobile.ads.common.YandexAds
import dagger.hilt.android.HiltAndroidApp
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltAndroidApp
class App: Application() {
    @Inject lateinit var debtUsageAnalytics: DebtUsageAnalytics

    private val _adsReady = MutableStateFlow(false)
    internal val adsReady = _adsReady.asStateFlow()

    private val testAdsPreferences by lazy { getSharedPreferences("dev_ads", MODE_PRIVATE) }
    private val _testAdsEnabled = MutableStateFlow(false)
    internal val testAdsEnabled = _testAdsEnabled.asStateFlow()
    private var adsInitializationStarted = false
    private var adsSdkReady = false

    override fun onCreate() {
        super.onCreate()

        com.breckneck.debtbook.debt.reminders.DebtReminders.get(this).start()

        if (BuildConfig.DEBUG) {
            _testAdsEnabled.value = testAdsPreferences.getBoolean("enabled", BuildConfig.DEMO_ADS)
        }
        updateAdAvailability()
        if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) activateAppMetrica()
    }

    internal fun setTestAdsEnabled(enabled: Boolean) {
        check(BuildConfig.DEBUG)
        testAdsPreferences.edit { putBoolean("enabled", enabled) }
        _testAdsEnabled.value = enabled
        updateAdAvailability()
    }

    private fun updateAdAvailability() {
        val enabled = !BuildConfig.DEBUG || _testAdsEnabled.value
        _adsReady.value = enabled && adsSdkReady
        if (enabled && !adsInitializationStarted) {
            adsInitializationStarted = true
            YandexAds.setUserConsent(false)
            YandexAds.setAppAdAnalyticsReporting(false)
            YandexAds.initialize(this) {
                ContextCompat.getMainExecutor(this).execute {
                    adsSdkReady = true
                    updateAdAvailability()
                    Log.i("YandexAds", "Yandex initialized")
                }
            }
        }
    }

    private fun activateAppMetrica() {
        val updated = wasUpdated()
        debtUsageAnalytics.initialize(updated)
        val config = AppMetricaConfig.newConfigBuilder(BuildConfig.APPMETRICA_API_KEY)
            .handleFirstActivationAsUpdate(updated)
            .withSessionsAutoTrackingEnabled(true)
            .withLocationTracking(false)
            .withAdvIdentifiersTracking(false)
            .withAppOpenTrackingEnabled(false)
            .withCrashReporting(false)
            .withNativeCrashReporting(false)
            .withAnrMonitoring(false)
            .withRevenueAutoTrackingEnabled(false)
            .build()
        AppMetrica.activate(this, config)
    }
}

internal fun Context.wasUpdated(): Boolean {
    val packageInfo = packageManager.getPackageInfo(packageName, 0)
    return packageInfo.firstInstallTime != packageInfo.lastUpdateTime
}
