package com.breckneck.debtbook.core

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.key
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.wasUpdated
import androidx.navigation.NavHostController
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.ActivityAuthGate
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.navigation.DebtBookHost
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.selectTab
import com.breckneck.debtbook.core.notice.EmergencyNoticeViewModel
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.openSettingsIntent
import com.breckneck.debtbook.settings.rating.appReviewIntent
import com.yandex.mobile.ads.common.AdError
import com.yandex.mobile.ads.common.AdRequest
import com.yandex.mobile.ads.common.AdRequestError
import com.yandex.mobile.ads.common.ImpressionData
import com.yandex.mobile.ads.interstitial.InterstitialAd
import com.yandex.mobile.ads.interstitial.InterstitialAdEventListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoadListener
import com.yandex.mobile.ads.interstitial.InterstitialAdLoader
import dagger.hilt.android.AndroidEntryPoint
import database.AppDataBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private var interstitialAd: InterstitialAd? = null
    private var interstitialAdLoader: InterstitialAdLoader? = null
    private var vib: Vibrator? = null
    private val interstitialTAG = "INTERSTITIAL AD"

    private val vm by viewModels<MainViewModel>()
    private val emergencyNotice by viewModels<EmergencyNoticeViewModel>()
    private val authGate = ActivityAuthGate(this,
        pinEnabled = {
            vm.getIsPINCodeEnabled()
            vm.isPINCodeEnabled.value == true
        },
        lockDelayMillis = { vm.pinLockDelayMillis() },
    )
    @get:VisibleForTesting
    internal var navController: NavHostController? = null
        private set
    private var openingReminder = false
    private var handledReminder: String? = null
    private var resumeChecksCompleted = CompletableDeferred<Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authGate.onCreate(savedInstanceState)
        handledReminder = savedInstanceState?.getString(HANDLED_REMINDER)
        enableBubbleEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splash ->
                splash.animate().alpha(0f).setDuration(150).withEndAction { splash.remove() }.start()
            }
        }
        vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }

        val preferences = getPreferences(MODE_PRIVATE)
        val restoreNavigation = savedInstanceState?.getBoolean(TAB_ROOT_STATE) == true
        val fromLauncher = intent.action == ACTION_OPEN_FROM_LAUNCHER ||
            (savedInstanceState != null && intent.action == null)

        vm.getAppTheme()
        vm.appTheme.observe(this) { theme ->
            AppCompatDelegate.setDefaultNightMode(AppTheme.fromPreference(theme).nightMode)
        }

        lifecycleScope.launch {
            (application as App).adsReady.collect { ready ->
                if (!ready) {
                    stopLoadingInterstitials()
                } else if (BuildConfig.DEBUG || vm.adsDisabled.value != true) {
                    interstitialAdLoader = InterstitialAdLoader(applicationContext)
                    loadInterstitialAd()
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { openReminderWhenUnlocked() }
        }
        lifecycleScope.launch {
            val launchTab = if (!restoreNavigation && fromLauncher) {
                val lastTab = preferences.getString(LAST_TAB, null)
                when {
                    lastTab != null -> MainTab.entries.firstOrNull { it.persisted && it.key == lastTab }
                        ?: MainTab.FINANCES
                    wasUpdated() -> hasExistingDebtBook()?.let { hasPeople ->
                        if (hasPeople) MainTab.DEBTS else MainTab.FINANCES
                    }
                    else -> MainTab.FINANCES
                }
            } else null
            setContent {
                // Saved stacks from older versions contain a fixed root under the current tab.
                key(TAB_ROOT_STATE) {
                    DebtBookHost(this@MainActivity, vm, launchTab, preferences, emergencyNotice)
                }
            }
        }
    }

    private suspend fun hasExistingDebtBook(): Boolean? = withContext(Dispatchers.IO) {
        try {
            AppDataBase(this@MainActivity).appDao().hasDebtPeople()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("MainActivity", "Unable to read the existing debt book at launch", error)
            null
        }
    }

    internal fun onGraphReady(controller: NavHostController) {
        navController = controller
        openReminderWhenUnlocked()
    }

    override fun onStart() {
        super.onStart()
        authGate.onStart()
        emergencyNotice.refresh()
    }

    override fun onResume() {
        super.onResume()
        DebtReminders.get(this).refresh()
    }

    override fun onPostResume() {
        super.onPostResume()
        authGate.onPostResume()
        resumeChecksCompleted.complete(Unit)
    }

    override fun onPause() {
        resumeChecksCompleted = CompletableDeferred()
        super.onPause()
    }

    internal fun canAccessApp() = authGate.canAccess()

    internal suspend fun awaitResumeAfterPinCheck() = resumeChecksCompleted.await()

    internal fun prepareSystemPickerIntent(picker: SystemPicker, intent: Intent): Intent {
        val handler = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        if (handler != null && handler.exported && handler.packageName != "android" &&
            handler.applicationInfo.flags and systemFlags != 0
        ) {
            authGate.beginSystemPicker(picker)
            return intent.setComponent(ComponentName(handler.packageName, handler.name))
        }
        return intent
    }

    internal fun completeSystemPicker(picker: SystemPicker, resumeSession: Boolean) =
        authGate.completeSystemPicker(picker, resumeSession)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        authGate.cancelSystemPicker()
        setIntent(intent)
        openReminderWhenUnlocked()
    }

    private fun openReminderWhenUnlocked() {
        val nav = navController ?: return
        if (openingReminder || intent.action != DebtReminders.ACTION_OPEN ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()) return

        val request = intent
        val token = request.getStringExtra(REMINDER_REQUEST)
        if (token != null && token == handledReminder) return
        val id = request.getIntExtra(DebtReminders.EXTRA_DEBT, -1)
        openingReminder = true
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val dao = AppDataBase(this@MainActivity).appDao()
                    val row = dao.getAllDebts().firstOrNull { it.id == id && it.repaymentOfId == null }
                    row?.let { dao.getHuman(it.idHuman) }
                }
                if (intent !== request || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    !canAccessApp()) return@launch
                handledReminder = token
                request.action = null
                request.removeExtra(DebtReminders.EXTRA_DEBT)
                if (result == null) {
                    Toast.makeText(this@MainActivity, R.string.due_missing, Toast.LENGTH_SHORT).show()
                } else {
                    nav.popBackStack<Debts>(inclusive = false)
                    nav.selectTab(MainTab.DEBTS)
                    nav.navigate(DebtPerson(result.id, result.currency, result.name, openDebtId = id))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, R.string.repayment_save_failed, Toast.LENGTH_SHORT).show()
            } finally {
                openingReminder = false
                if (intent !== request) openReminderWhenUnlocked()
            }
        }
    }

    override fun onStop() {
        authGate.onStop()
        super.onStop()
    }

    internal fun maybeShowInterstitial() {
        if (!(application as App).adsReady.value ||
            (!BuildConfig.DEBUG && vm.adsDisabled.value == true) || interstitialAd == null ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !canAccessApp() || vm.appRating != null) return
        if (adPolicy.tryStart(SystemClock.elapsedRealtime())) showInterstitialAd()
    }

    private fun loadInterstitialAd() {
        val loader = interstitialAdLoader ?: return
        val request = AdRequest.Builder(if (BuildConfig.DEBUG) "demo-interstitial-yandex" else "R-M-1753297-2").build()
        loader.loadAd(request, object : InterstitialAdLoadListener {
            override fun onAdLoaded(interstitialAd: InterstitialAd) {
                if (loader !== interstitialAdLoader) return
                Log.i(interstitialTAG, "Interstitial ad load success")
                this@MainActivity.interstitialAd = interstitialAd
            }

            override fun onAdFailedToLoad(error: AdRequestError) {
                Log.e(interstitialTAG, "Interstitial ad load failed: ${error.description}")
            }
        })
    }

    private fun showInterstitialAd() {
        interstitialAd?.apply {
            setAdEventListener(object : InterstitialAdEventListener {
                override fun onAdShown() {
                    Log.e(interstitialTAG, "Interstitial ad shown")
                    vm.onAdShow()
                }

                override fun onAdFailedToShow(adError: AdError) {
                    Log.e(interstitialTAG, "Interstitial ad failed to show: ${adError.description}")
                    adPolicy.finish()
                    destroyInterstitialAd()
                    loadInterstitialAd()
                }

                override fun onAdDismissed() {
                    Log.e(interstitialTAG, "Interstitial ad dismissed")
                    adPolicy.finish()
                    destroyInterstitialAd()
                    loadInterstitialAd()
                }

                override fun onAdClicked() {
                    Log.e(interstitialTAG, "Interstitial ad clicked")
                }

                override fun onAdImpression(impressionData: ImpressionData?) {
                    Log.e(interstitialTAG, "Interstitial ad impression")
                }
            })
            show(this@MainActivity)
        }
    }

    override fun onDestroy() {
        authGate.cancelSystemPicker()
        stopLoadingInterstitials()
        adPolicy.finish()
        super.onDestroy()
    }

    internal fun startTickVibration() {
        try {
            if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) && (vib != null)) {
                vib!!.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.EFFECT_TICK))
            }
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
    }

    internal fun startClickVibration() {
        try {
            if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) && (vib != null)) {
                vib!!.vibrate(
                    VibrationEffect.createOneShot(
                        100,
                        VibrationEffect.EFFECT_DOUBLE_CLICK
                    )
                )
            }
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }
    }

    private fun stopLoadingInterstitials() {
        val loader = interstitialAdLoader
        interstitialAdLoader = null
        loader?.cancelLoading()
        destroyInterstitialAd()
    }

    private fun destroyInterstitialAd() {
        interstitialAd?.setAdEventListener(null)
        interstitialAd = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        authGate.onSaveInstanceState(outState)
        outState.putString(HANDLED_REMINDER, handledReminder)
        outState.putBoolean(TAB_ROOT_STATE, navController != null)
    }

    internal fun onFilterButtonLongClick() {
        if (BuildConfig.DEBUG) return
        vm.toggleAdsDisabled()
        Toast.makeText(this, if (vm.adsDisabled.value == true) "✓" else "✗", Toast.LENGTH_SHORT).show()
    }

    internal fun continueAppRating() {
        val rating = vm.appRating ?: return
        if (!rating.writingReview && rating.rating in 1..5) vm.confirmAppRating()
        when {
            rating.writingReview -> {
                if (openSettingsIntent(appReviewIntent(this, rating.rating, rating.reviewText))) {
                    vm.closeAppRating()
                }
            }
            rating.rating in 1..3 -> vm.showAppReview()
            rating.rating in 4..5 -> {
                launchMarketIntent()
                vm.closeAppRating()
            }
        }
    }

    private fun launchMarketIntent() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri()))
        } catch (_: ActivityNotFoundException) {
            openSettingsIntent(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$packageName".toUri()))
        }
    }

    companion object {
        internal const val ACTION_OPEN_FROM_LAUNCHER = "com.breckneck.debtbook.action.OPEN_FROM_LAUNCHER"
        internal const val LAST_TAB = "last_tab"
        internal const val REMINDER_REQUEST = "reminderRequest"
        private const val HANDLED_REMINDER = "handledReminder"
        private const val TAB_ROOT_STATE = "tabRootState"
        private val adPolicy = InterstitialPolicy(SystemClock.elapsedRealtime())
    }
}
