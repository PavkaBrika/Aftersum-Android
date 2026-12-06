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
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.wasUpdated
import com.breckneck.debtbook.auth.ActivityAuthGate
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.navigation.DebtBookHost
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.RemoveAds
import com.breckneck.debtbook.core.navigation.RemoveAdsPaywall
import com.breckneck.debtbook.core.navigation.Settings
import com.breckneck.debtbook.core.navigation.selectTab
import com.breckneck.debtbook.core.notice.EmergencyNoticeViewModel
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.settings.ads.PaymentAvailability
import com.breckneck.debtbook.settings.ads.RemoveAdsPurchase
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject internal lateinit var removeAdsPurchase: RemoveAdsPurchase

    @Inject internal lateinit var paymentAvailability: PaymentAvailability

    private val _bannerPlacement = MutableStateFlow(BannerPlacement.Hidden)
    internal val bannerPlacement = _bannerPlacement.asStateFlow()
    private val promotions by lazy {
        AdRemovalPromotionStore(getSharedPreferences("ad_removal_promotions", MODE_PRIVATE))
    }
    private var canPromoteAdRemoval: Boolean? = null
    internal val canOfferAdRemoval get() = canPromoteAdRemoval == true &&
        !removeAdsPurchase.owned.value && !removeAdsPurchase.hasPendingOrder
    private var adInitializationJob: Job? = null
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

        vm.adsDisabled.observe(this) { updateAds() }
        lifecycleScope.launch {
            canPromoteAdRemoval = removeAdsPurchase.available && paymentAvailability.canPay()
            updateBannerPlacement()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (BuildConfig.DEBUG) {
                    launch { (application as App).testAdsEnabled.collect { updateAds() } }
                }
                removeAdsPurchase.owned.collect { updateAds() }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                openReminderWhenUnlocked()
                openPaymentReturnWhenUnlocked()
            }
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
        openPaymentReturnWhenUnlocked()
        updateBannerPlacement()
    }

    override fun onStart() {
        promotions.update(promotions.schedule.enterVisit(System.currentTimeMillis()))
        super.onStart()
        authGate.onStart()
        updateAds()
        emergencyNotice.refresh()
    }

    override fun onResume() {
        super.onResume()
        DebtReminders.get(this).refresh()
        if (removeAdsPurchase.available && navController?.currentDestination?.hasRoute<RemoveAds>() != true) {
            lifecycleScope.launch { removeAdsPurchase.refreshSavedPurchase() }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        authGate.onPostResume()
        resumeChecksCompleted.complete(Unit)
        updateBannerPlacement()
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
        openPaymentReturnWhenUnlocked()
    }

    private fun openPaymentReturnWhenUnlocked() {
        val nav = navController ?: return
        if (intent.action != ACTION_OPEN_PAYMENT_RETURN ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()
        ) return
        intent.action = null
        if (!removeAdsPurchase.available || nav.currentDestination?.hasRoute<RemoveAds>() == true) return
        if (!nav.popBackStack<Settings>(inclusive = false)) nav.selectTab(MainTab.SETTINGS)
        nav.navigate(RemoveAds()) { launchSingleTop = true }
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
        promotions.update(promotions.schedule.copy(lastVisitActivityAt = System.currentTimeMillis()))
        authGate.onStop()
        super.onStop()
    }

    private fun adsEnabled(): Boolean {
        if (BuildConfig.DEBUG && !(application as App).testAdsEnabled.value) return false
        return if (removeAdsPurchase.available) !removeAdsPurchase.owned.value else vm.adsDisabled.value != true
    }

    private fun updateAds() {
        if (!adsEnabled()) {
            stopAds()
            return
        }
        if (interstitialAdLoader != null) {
            updateBannerPlacement()
            return
        }
        if (adInitializationJob?.isActive == true) return

        adInitializationJob = lifecycleScope.launch {
            (application as App).awaitAdsInitialization()
            if (!adsEnabled()) return@launch

            interstitialAdLoader = InterstitialAdLoader(applicationContext)
            loadInterstitialAd()
            updateBannerPlacement()
        }
    }

    internal fun updateBannerPlacement() {
        val destination = navController?.currentDestination ?: return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp() ||
            destination.hasRoute<RemoveAdsPaywall>() || destination.hasRoute<RemoveAds>()
        ) return
        _bannerPlacement.value = when {
            !adsEnabled() || interstitialAdLoader == null -> BannerPlacement.Hidden
            !promotions.schedule.returningAfterUsefulVisit || canPromoteAdRemoval == false -> BannerPlacement.Ad
            canPromoteAdRemoval == null -> BannerPlacement.Hidden
            else -> {
                promotions.update(promotions.schedule.chooseBanner())
                if (promotions.schedule.promoteBannerInVisit == true) BannerPlacement.Promotion else BannerPlacement.Ad
            }
        }
    }

    internal fun recordAdPromotionAction() {
        promotions.update(promotions.schedule.copy(actionCompletedInVisit = true))
    }

    internal fun recordPromoBannerShown() {
        if (bannerPlacement.value == BannerPlacement.Promotion && canAccessApp() &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            promotions.update(promotions.schedule.copy(sawPromoBannerInVisit = true))
        }
    }

    internal fun maybeShowInterstitial() {
        if (!adsEnabled() || interstitialAd == null ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !canAccessApp() || vm.appRating != null || emergencyNotice.current?.isCurrent() == true ||
            !adPolicy.tryStart(SystemClock.elapsedRealtime())
        ) return

        val now = System.currentTimeMillis()
        val previewBanner = BuildConfig.DEBUG && (application as App).debugAdRemovalBannerEnabled.value
        val canShowPromotion = canOfferAdRemoval && !previewBanner && bannerPlacement.value != BannerPlacement.Promotion &&
            promotions.schedule.automaticPaywall(now) == AutomaticPaywallGate.Ready
        if (canShowPromotion && openAdRemovalPaywall()) {
            promotions.update(promotions.schedule.copy(lastAutomaticPaywallAt = now))
            adPolicy.finish()
        } else {
            showInterstitialAd()
        }
    }

    internal fun adPromotionStatus(): AdPromotionStatus = AdPromotionStatus(
        schedule = promotions.schedule,
        availability = when {
            removeAdsPurchase.owned.value -> AdPromotionAvailability.Purchased
            !adsEnabled() -> AdPromotionAvailability.AdsOff
            canPromoteAdRemoval == true -> AdPromotionAvailability.Ready
            canPromoteAdRemoval == false || !removeAdsPurchase.available -> AdPromotionAvailability.CheckoutUnavailable
            else -> AdPromotionAvailability.CheckingCheckout
        },
        checkoutPending = removeAdsPurchase.hasPendingOrder,
        interstitialLoaded = interstitialAd != null,
        interstitialGate = adPolicy.gate(SystemClock.elapsedRealtime()),
        now = System.currentTimeMillis(),
    )

    internal fun openAdRemovalPaywall(preview: Boolean = false): Boolean {
        val nav = navController ?: return false
        val debugPreview = BuildConfig.DEBUG && preview
        if (!debugPreview && (!canOfferAdRemoval || !adsEnabled())) return false
        if (!canAccessApp() ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            nav.currentDestination == null || nav.currentDestination?.hasRoute<RemoveAdsPaywall>() == true ||
            nav.currentDestination?.hasRoute<RemoveAds>() == true
        ) return false
        nav.navigate(RemoveAdsPaywall)
        return true
    }

    private fun loadInterstitialAd() {
        if (!adsEnabled()) return
        val loader = interstitialAdLoader ?: return
        val request = AdRequest.Builder(if (BuildConfig.DEBUG) "demo-interstitial-yandex" else "R-M-1753297-2").build()
        loader.loadAd(request, object : InterstitialAdLoadListener {
            override fun onAdLoaded(interstitialAd: InterstitialAd) {
                if (!adsEnabled() || loader !== interstitialAdLoader) return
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

    private fun stopAds() {
        _bannerPlacement.value = BannerPlacement.Hidden
        adInitializationJob?.cancel()
        adInitializationJob = null
        stopLoadingInterstitials()
        adPolicy.finish()
    }

    override fun onDestroy() {
        authGate.cancelSystemPicker()
        stopAds()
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
        if (BuildConfig.DEBUG || removeAdsPurchase.available) return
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
        internal const val ACTION_OPEN_PAYMENT_RETURN = "com.breckneck.debtbook.action.OPEN_PAYMENT_RETURN"
        internal const val LAST_TAB = "last_tab"
        internal const val REMINDER_REQUEST = "reminderRequest"
        private const val HANDLED_REMINDER = "handledReminder"
        private const val TAB_ROOT_STATE = "tabRootState"
        private val adPolicy = InterstitialPolicy(SystemClock.elapsedRealtime())
    }
}

internal enum class BannerPlacement { Hidden, Ad, Promotion }
