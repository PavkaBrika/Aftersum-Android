package com.breckneck.debtbook.app

import android.app.Application
import android.content.Context
import android.util.Log
import com.breckneck.debtbook.BuildConfig
import com.yandex.mobile.ads.common.YandexAds
import dagger.hilt.android.HiltAndroidApp
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import kotlinx.coroutines.CompletableDeferred

@HiltAndroidApp
class App: Application() {
    internal val debugAds by lazy { DebugAdsSettings(this) }
    private var adsInitialization: CompletableDeferred<Unit>? = null

    override fun onCreate() {
        super.onCreate()

        com.breckneck.debtbook.debt.reminders.DebtReminders.get(this).start()

        if (!BuildConfig.DEBUG) activateAppMetrica()
    }

    internal suspend fun awaitAdsInitialization() {
        val initialization = adsInitialization ?: CompletableDeferred<Unit>().also {
            adsInitialization = it
            YandexAds.setUserConsent(false)
            YandexAds.setAppAdAnalyticsReporting(false)
            YandexAds.initialize(this) {
                Log.i("YandexAds", "Yandex initialized")
                it.complete(Unit)
            }
        }
        initialization.await()
    }

    private fun activateAppMetrica() {
        val config = AppMetricaConfig.newConfigBuilder(BuildConfig.APPMETRICA_API_KEY)
            .handleFirstActivationAsUpdate(wasUpdated())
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
