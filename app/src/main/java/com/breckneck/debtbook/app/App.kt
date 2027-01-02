package com.breckneck.debtbook.app

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.res.Configuration
import com.breckneck.debtbook.common.MoneyRegion
import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.breckneck.debtbook.finance.bank.hasBankAccess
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
        MoneyRegion.refresh(this)
        // With an app language override, the visible Activity can keep its configuration.
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = MoneyRegion.refresh(context)
        }, IntentFilter(Intent.ACTION_LOCALE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)

        // A listener bind can be the sole reason the process exists. Wait for a real
        // Activity before starting analytics/ads. A reminder receiver starts its own work.
        if (!hasBankAccess()) {
            initializeForActivity()
            return
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                unregisterActivityLifecycleCallbacks(this)
                initializeForActivity()
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private var remindersStarted = false

    internal fun startReminders() {
        if (remindersStarted) return
        remindersStarted = true
        com.breckneck.debtbook.debt.reminders.DebtReminders.get(this).start()
        com.breckneck.debtbook.reminders.HabitReminders.get(this).start()
    }

    private fun initializeForActivity() {
        startReminders()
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        MoneyRegion.refresh(this)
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
