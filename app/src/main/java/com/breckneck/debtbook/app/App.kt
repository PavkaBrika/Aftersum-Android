package com.breckneck.debtbook.app

import android.app.Application
import android.content.Context
import android.util.Log
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.core.onboarding.FirstRunState
import com.breckneck.debtbook.settings.ads.PurchaseAnalytics
import com.yandex.mobile.ads.common.YandexAds
import dagger.hilt.android.HiltAndroidApp
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import kotlinx.coroutines.CompletableDeferred
import javax.inject.Inject

@HiltAndroidApp
class App: Application() {
    @Inject lateinit var debtUsageAnalytics: DebtUsageAnalytics
    @Inject internal lateinit var entryAnalytics: EntryAnalytics
    @Inject internal lateinit var purchaseAnalytics: PurchaseAnalytics
    @Inject internal lateinit var onboarding: FirstRunState

    private val debugAds by lazy { DebugAdsSettings(this) }
    internal val testAdsEnabled get() = debugAds.enabled
    internal val debugMaxAdStage get() = debugAds.maxStage
    internal val debugAdRemovalBannerEnabled get() = debugAds.adRemovalBannerEnabled
    internal val debugInterstitialPaywallEnabled get() = debugAds.interstitialPaywallEnabled
    private var adsInitialization: CompletableDeferred<Unit>? = null

    override fun onCreate() {
        super.onCreate()

        com.breckneck.debtbook.debt.reminders.DebtReminders.get(this).start()
        com.breckneck.debtbook.reminders.HabitReminders.get(this).start()

        YandexAds.setUserConsent(false)
        YandexAds.setAppAdAnalyticsReporting(false)
        if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) {
            try {
                activateAppMetrica()
            } catch (_: Exception) {
                Log.w("AppMetrica", "Unable to initialize analytics")
            }
        }
    }

    internal fun setTestAdsEnabled(enabled: Boolean) {
        if (BuildConfig.DEBUG) debugAds.setEnabled(enabled)
    }

    internal fun setDebugMaxAdStage(enabled: Boolean) {
        if (BuildConfig.DEBUG) debugAds.setMaxStage(enabled)
    }

    internal fun setDebugAdRemovalBannerEnabled(enabled: Boolean) {
        if (BuildConfig.DEBUG) debugAds.setAdRemovalBannerEnabled(enabled)
    }

    internal fun setDebugInterstitialPaywallEnabled(enabled: Boolean) {
        if (BuildConfig.DEBUG) debugAds.setInterstitialPaywallEnabled(enabled)
    }

    internal suspend fun awaitAdsInitialization() {
        val initialization = adsInitialization ?: CompletableDeferred<Unit>().also {
            adsInitialization = it
            YandexAds.initialize(this) {
                Log.i("YandexAds", "Yandex initialized")
                it.complete(Unit)
            }
        }
        initialization.await()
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
        purchaseAnalytics.requestDeviceId(this)
    }
}

internal fun Context.wasUpdated(): Boolean {
    val packageInfo = packageManager.getPackageInfo(packageName, 0)
    return packageInfo.firstInstallTime != packageInfo.lastUpdateTime
}
