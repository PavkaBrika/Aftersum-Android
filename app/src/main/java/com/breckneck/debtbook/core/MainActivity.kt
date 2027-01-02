package com.breckneck.debtbook.core

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.reminders.*
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import com.breckneck.debtbook.core.navigation.Banks
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.wasUpdated
import com.breckneck.debtbook.auth.ActivityAuthGate
import com.breckneck.debtbook.auth.SystemPicker
import com.breckneck.debtbook.core.navigation.isScreen
import com.breckneck.debtbook.core.navigation.DebtBookHost
import com.breckneck.debtbook.core.navigation.DebtForm
import com.breckneck.debtbook.core.navigation.DebtPerson
import com.breckneck.debtbook.core.navigation.Debts
import com.breckneck.debtbook.core.navigation.FinanceForm
import com.breckneck.debtbook.core.navigation.Finances
import com.breckneck.debtbook.core.navigation.GoalDetails
import com.breckneck.debtbook.core.navigation.GoalForm
import com.breckneck.debtbook.core.navigation.Goals
import com.breckneck.debtbook.overview.OverviewGreetings
import com.breckneck.debtbook.core.navigation.FINANCE_REMINDER_DIRECTION
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.openExpenseShortcut
import com.breckneck.debtbook.finance.main.ExpenseShortcut
import com.breckneck.debtbook.core.navigation.RemoveAds
import com.breckneck.debtbook.core.navigation.RemoveAdsPaywall
import com.breckneck.debtbook.core.navigation.Settings
import com.breckneck.debtbook.core.navigation.adScreen
import com.breckneck.debtbook.core.navigation.allowsInterstitial
import com.breckneck.debtbook.core.navigation.mainTab
import com.breckneck.debtbook.core.navigation.isRecordScreen
import com.breckneck.debtbook.core.navigation.selectTab
import com.breckneck.debtbook.core.notice.EmergencyNoticeViewModel
import com.breckneck.debtbook.core.onboarding.consumeDevOnboardingReplay
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.reminders.HabitReminders
import com.breckneck.debtbook.reminders.ReminderSection
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.debtbook.settings.ads.PaymentAvailability
import com.breckneck.debtbook.settings.ads.PaywallPlacement
import com.breckneck.debtbook.settings.ads.PurchaseScreenReason
import com.breckneck.debtbook.settings.ads.RemoveAdsPurchase
import com.breckneck.debtbook.settings.ads.remainingPaymentConfirmationMillis
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.openSettingsIntent
import com.breckneck.debtbook.settings.rating.appReviewIntent
import com.yandex.mobile.ads.common.AdError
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject internal lateinit var overviewGreetings: OverviewGreetings
    @Inject internal lateinit var removeAdsPurchase: RemoveAdsPurchase

    @Inject internal lateinit var paymentAvailability: PaymentAvailability
    @Inject internal lateinit var interstitialActions: InterstitialActionCounter
    @Inject internal lateinit var getFinanceCurrency: com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
    @Inject internal lateinit var getDefaultCurrency: com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
    internal val habitReminders get() = HabitReminders.get(this)
    internal val onboarding get() = (application as App).onboarding
    internal val entryAnalytics get() = (application as App).entryAnalytics

    private val _bannerPlacement = MutableStateFlow(BannerPlacement.Hidden)
    internal val bannerPlacement = _bannerPlacement.asStateFlow()
    private val updatedInstallation by lazy { wasUpdated() }
    private val promotions by lazy {
        AdRemovalPromotionStore(
            getSharedPreferences("ad_removal_promotions", MODE_PRIVATE),
            existingInstallation = updatedInstallation || getPreferences(MODE_PRIVATE).contains(LAST_TAB),
        )
    }
    private val adStage get() = if (BuildConfig.DEBUG && (application as App).debugMaxAdStage.value) {
        AdStage.Inline
    } else promotions.schedule.progress.stage
    private var canPromoteAdRemoval by mutableStateOf<Boolean?>(null)
    private val canPurchaseAdRemoval get() = canPromoteAdRemoval == true && !removeAdsPurchase.owned.value
    internal val canOfferAdRemoval get() = canPurchaseAdRemoval && !removeAdsPurchase.isAwaitingPaymentConfirmation
    private var adInitializationJob: Job? = null
    private var adNetwork: AdNetworkSupport? = null
    private var interstitialAd: InterstitialAd? = null
    private var interstitialAdLoader: InterstitialAdLoader? = null
    internal val adAnalytics = AdAnalytics(audience = {
        AdAudience(existing = promotions.schedule.progress.existing, stage = adStage)
    })
    private val loads by lazy {
        AdLoads(lifecycleScope, adAnalytics, AdFormat.Interstitial, allowed = {
            interstitialAdLoader != null && interstitialAd == null && !adPolicy.atLimit &&
                adsEnabled() && !interstitialPaywallPreviewEnabled() &&
                promotions.schedule.progress.canLoadFullscreen(System.currentTimeMillis(), adStage)
        }, load = ::requestAd)
    }
    private var pendingOpportunity by mutableStateOf(false)
    private var interstitialRequestJob: Job? = null
    private var interstitialTarget: NavBackStackEntry? = null
    private var interstitialAttempt by mutableStateOf<InterstitialPolicy.Attempt?>(null)
    internal val fullscreenReserved get() = pendingOpportunity || interstitialAttempt != null
    private var vib: Vibrator? = null

    private val vm by viewModels<MainViewModel>()
    private val emergencyNotice by viewModels<EmergencyNoticeViewModel>()
    private var pinEntryVisible = false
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
    private var notificationRequestStarted = false
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        reminderAnalytics.event(ReminderEvent.PERMISSION, Scenario.SYSTEM, Origin.ANDROID,
            outcome = if (it) Outcome.GRANTED else Outcome.DENIED)
        habitReminders.refresh()
        DebtReminders.get(this).refresh()
    }

    internal fun requestReminderPermission() {
        if (!notificationRequestStarted && canAccessApp() && habitReminders.needsPermission() &&
            !habitReminders.ui.value.state.permissionRequested &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            notificationRequestStarted = true
            habitReminders.markPermissionRequested()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private var openingReminder = false
    private var handledReminder: String? = null
    private var resumeChecksCompleted = CompletableDeferred<Unit>()
    private val welcomeFrameCommitted = CompletableDeferred<Unit>()
    private val launchSplashDismissed = CompletableDeferred<Unit>()
    private var launchSplashExiting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authGate.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean("statementHandled") == true && intent.action == Intent.ACTION_SEND) {
            intent.action = null
        }
        updateWindowPrivacy()
        vm.isPINCodeEnabled.observe(this) { updateWindowPrivacy() }
        handledReminder = savedInstanceState?.getString(HANDLED_REMINDER)
        // A task restored by Android may still have its original launcher intent.
        if (intent.action == ExpenseShortcut.ACTION && savedInstanceState?.getBoolean(SHORTCUT_HANDLED) == true) {
            intent.action = null
        }
        darkTheme = isNightMode()
        enableBubbleEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splash ->
                launchSplashExiting = true
                val dismiss = Runnable {
                    splash.remove()
                    launchSplashDismissed.complete(Unit)
                }
                if (screenAnimationsEnabled()) {
                    splash.animate().alpha(0f).setDuration(150).withEndAction(dismiss).start()
                } else {
                    dismiss.run()
                }
            }
        }
        vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            getSystemService(VIBRATOR_SERVICE) as Vibrator
        }

        val preferences = getPreferences(MODE_PRIVATE)
        val restoreNavigation = savedInstanceState?.getBoolean(TAB_ROOT_STATE) == true
        // Read the legacy visit marker before onStart records this visit.
        val hadPreviousVisit = promotions.schedule.lastVisitActivityAt != 0L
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
                    val app = application as App
                    launch { app.testAdsEnabled.collect { updateAds() } }
                    launch { app.debugMaxAdStage.collect { updateAds() } }
                    launch {
                        app.debugInterstitialPaywallEnabled.collect { preview ->
                            if (preview) {
                                loads.cancel()
                                interstitialAdLoader?.cancelLoading()
                            } else loads.request()
                        }
                    }
                }
                launch { removeAdsPurchase.owned.collect { updateAds() } }
                removeAdsPurchase.checkoutStartedAt.collectLatest { started ->
                    updateAds()
                    val remaining = remainingPaymentConfirmationMillis(started)
                    if (remaining > 0) {
                        delay(remaining)
                        updateAds()
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                openExternalDestination()
            }
        }
        lifecycleScope.launch {
            val lastTab = preferences.getString(LAST_TAB, null)
            val updated = updatedInstallation
            val existingInstallation = lastTab != null || (updated && hadPreviousVisit)
            val coldLauncherEntry = !restoreNavigation && intent.action == ACTION_OPEN_FROM_LAUNCHER
            val replayOnboarding = coldLauncherEntry && canAccessApp() && consumeDevOnboardingReplay()
            val needsFirstRunCheck = coldLauncherEntry && !replayOnboarding &&
                onboarding.couldShowChoice(existingInstallation)
            val showOnboarding = if (needsFirstRunCheck) {
                onboarding.load(existingInstallation) &&
                    intent.action == ACTION_OPEN_FROM_LAUNCHER && canAccessApp()
            } else {
                launch { onboarding.load(existingInstallation) }
                replayOnboarding
            }
            val launchTab = if (showOnboarding || restoreNavigation) null else when (intent.action) {
                Intent.ACTION_SEND, ExpenseShortcut.ACTION -> MainTab.FINANCES
                DebtReminders.ACTION_OPEN -> MainTab.DEBTS
                HabitReminders.OPEN -> when (intent.reminderKind()) {
                    ReminderKind.DEBT_REVIEW -> MainTab.DEBTS
                    ReminderKind.GOAL -> MainTab.GOALS
                    ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> MainTab.FINANCES
                    null -> null
                }
                else -> when {
                    !fromLauncher -> null
                    lastTab != null -> MainTab.entries.firstOrNull { it.persisted && it.key == lastTab }
                        ?: MainTab.FINANCES
                    updated -> hasExistingDebtBook()?.let { hasPeople ->
                        if (hasPeople) MainTab.DEBTS else MainTab.FINANCES
                    }
                    else -> MainTab.FINANCES
                }
            }
            val decor = window.decorView
            if (showOnboarding && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && decor.isHardwareAccelerated) {
                decor.viewTreeObserver.registerFrameCommitCallback { welcomeFrameCommitted.complete(Unit) }
            } else {
                welcomeFrameCommitted.complete(Unit)
            }
            setContent {
                // Saved stacks from older versions contain a fixed root under the current tab.
                key(TAB_ROOT_STATE) {
                    DebtBookHost(
                        this@MainActivity, vm, launchTab, preferences, emergencyNotice,
                        startOnboarding = showOnboarding,
                    )
                }
            }
        }
    }

    internal var darkTheme by mutableStateOf(false)
        private set

    private fun isNightMode() =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // AppCompat applies overrides directly to the activity. Read the resolved mode after super.
        val dark = isNightMode()
        if (darkTheme == dark) return
        darkTheme = dark
        enableBubbleEdgeToEdge()
        if (interstitialAdLoader != null && interstitialAttempt == null) {
            loads.cancel()
            interstitialAdLoader?.cancelLoading()
            destroyInterstitialAd()
            loads.request()
        }
    }

    internal suspend fun awaitWelcomeSplash() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || launchSplashDismissed.isCompleted) return
        welcomeFrameCommitted.await()
        // Some entry paths have no system splash. Allow the first committed frame to dispatch an exit.
        if (withTimeoutOrNull(300) { launchSplashDismissed.await() } == null && launchSplashExiting) {
            launchSplashDismissed.await()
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
        openExternalDestination()
        updateBannerPlacement()
    }

    override fun onStart() {
        promotions.update(promotions.schedule.enterVisit(System.currentTimeMillis(), onboarding.history().hasAny))
        super.onStart()
        authGate.onStart()
        loads.foreground(true)
        habitReminders.visit()
        updateAds()
        emergencyNotice.refresh()
    }

    override fun onLocalesChanged(locales: LocaleListCompat) {
        super.onLocalesChanged(locales)
        // Before Android 13 AppCompat updates the Activity resources without notifying the view tree.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val decor = window.peekDecorView() ?: return
            val configuration = resources.configuration
            decor.layoutDirection = configuration.layoutDirection
            decor.dispatchConfigurationChanged(configuration)
        }
    }

    override fun onResume() {
        super.onResume()
        MoneyRegion.refresh(this)
        DebtReminders.get(this).refresh()
        habitReminders.refresh()
        if (removeAdsPurchase.available && navController?.currentDestination?.isScreen<RemoveAds>() != true) {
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
        cancelInterstitialRequest()
        resumeChecksCompleted = CompletableDeferred()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showInterstitialIfReady()
    }

    internal fun canAccessApp() = authGate.canAccess()

    internal fun setPinEntryVisible(visible: Boolean) {
        pinEntryVisible = visible
        updateWindowPrivacy()
    }

    private fun updateWindowPrivacy() {
        val pinEnabled = vm.isPINCodeEnabled.value == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!pinEnabled)
        }
        // Older Android versions need a secure window before the system takes the thumbnail.
        if (pinEntryVisible || (pinEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)) {
            window.addFlags(FLAG_SECURE)
        } else {
            window.clearFlags(FLAG_SECURE)
        }
    }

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
        openExternalDestination()
    }

    internal var statementRequest by androidx.compose.runtime.mutableStateOf<android.net.Uri?>(null)

    private fun openExternalDestination() {
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val nav = navController ?: return
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()) return
                val uri = intent.data?.takeIf { it.scheme == "content" } ?: return
                intent.action = null
                intent.data = null
                statementRequest = uri
                if (nav.currentDestination?.isScreen<Banks>() != true) nav.navigate(Banks)
            }
            ExpenseShortcut.ACTION -> {
                val nav = navController ?: return
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()) return
                intent.action = null
                nav.openExpenseShortcut(this)
            }
            ACTION_OPEN_PAYMENT_RETURN -> openPaymentReturnWhenUnlocked()
            else -> openReminderWhenUnlocked()
        }
    }

    private fun openPaymentReturnWhenUnlocked() {
        val nav = navController ?: return
        if (intent.action != ACTION_OPEN_PAYMENT_RETURN ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()
        ) return
        intent.action = null
        if (!removeAdsPurchase.available || nav.currentDestination?.isScreen<RemoveAds>() == true) return
        if (!nav.popBackStack<Settings>(inclusive = false)) nav.selectTab(MainTab.SETTINGS)
        nav.navigate(RemoveAds(PurchaseScreenReason.BrowserReturn)) { launchSingleTop = true }
    }

    private fun openReminderWhenUnlocked() {
        val nav = navController ?: return
        if (openingReminder || intent.action !in setOf(DebtReminders.ACTION_OPEN, HabitReminders.OPEN) ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()) return

        val request = intent
        if (request.getStringExtra("reminderBook") != habitReminders.bookId) {
            request.action = null
            return
        }
        val token = request.getStringExtra(REMINDER_REQUEST)
        if (token != null && token == handledReminder) return
        val id = request.getIntExtra(DebtReminders.EXTRA_DEBT, -1)
        reminderAnalytics.end()
        openingReminder = true
        lifecycleScope.launch {
            try {
                if (request.action == HabitReminders.OPEN) {
                    openHabitReminder(request, nav, token)
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    val dao = AppDataBase(this@MainActivity).appDao()
                    val row = dao.getAllDebts().firstOrNull { it.id == id && it.repaymentOfId == null &&
                        (request.getStringExtra(DebtReminders.EXTRA_TOKEN)?.let { token -> token == it.reminderToken } != false) }
                    row?.let { dao.getHuman(it.idHuman) }
                }
                if (intent !== request || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    !canAccessApp()) return@launch
                handledReminder = token
                request.action = null
                request.removeExtra(DebtReminders.EXTRA_DEBT)
                if (result == null) {
                    nav.selectTab(MainTab.DEBTS)
                    nav.popBackStack<Debts>(inclusive = false)
                    Toast.makeText(this@MainActivity, R.string.due_missing, Toast.LENGTH_SHORT).show()
                } else {
                    nav.popBackStack<Debts>(inclusive = false)
                    nav.selectTab(MainTab.DEBTS)
                    if (!BuildConfig.DEBUG || request.getStringExtra(DebtReminders.EXTRA_TOKEN) != null) {
                        reminderAnalytics.opened(Scenario.DEBT_DUE, ReminderSection.DEBTS, setOf(id))
                    }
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

    private fun Intent.reminderKind() = ReminderKind.entries.firstOrNull {
        it.name == getStringExtra(HabitReminders.EXTRA_KIND)
    }

    private suspend fun openHabitReminder(request: Intent, nav: NavHostController, token: String?) {
        val kind = request.reminderKind()
        val afterPause = request.getBooleanExtra(HabitReminders.EXTRA_PAUSE, false)
        val key = request.getStringExtra("delivery")
        val (delivery, goalIds) = withContext(Dispatchers.IO) {
            val line = habitReminders.resolve(key)
            line to (line?.slots?.map { it.target.goalId }?.distinct() ?: previewGoalIds(key))
        }
        if (intent !== request || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp()) return
        handledReminder = token
        request.action = null
        val addExpense = kind == ReminderKind.FINANCE && !afterPause &&
            request.getBooleanExtra(HabitReminders.ADD_EXPENSE, false)
        if (delivery != null) reminderAnalytics.opened(delivery.scenario, delivery.first.target.kind.section,
            goalIds.filter { it > 0 }.toSet(), entry = when {
                addExpense -> ReminderEntry.EXPENSE
                delivery.offersExpense -> ReminderEntry.SUMMARY
                else -> null
            })
        when (kind) {
            ReminderKind.GOAL -> {
                nav.selectTab(MainTab.GOALS)
                nav.popBackStack<Goals>(inclusive = false)
                if (goalIds.size == 1) nav.navigate(GoalDetails(goalIds.single()))
                else if (goalIds.size > 1) nav.navigate(com.breckneck.debtbook.core.navigation.ReminderGoals(
                    habitReminders.bookId, goalIds.joinToString(","),
                ))
            }
            ReminderKind.DEBT_REVIEW -> {
                nav.selectTab(MainTab.DEBTS)
                nav.popBackStack<Debts>(inclusive = false)
            }
            ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> {
                nav.selectTab(MainTab.FINANCES)
                nav.popBackStack<Finances>(inclusive = false)
                if (addExpense) {
                    nav.navigate(FinanceForm(
                        FinanceCategoryState.EXPENSE.name, getFinanceCurrency.execute(getDefaultCurrency::execute),
                        LedgerDate.today(), fromReminder = true,
                    ))
                } else {
                    nav.currentBackStackEntry?.savedStateHandle?.set(FINANCE_REMINDER_DIRECTION, if (afterPause) kind.name else "TODAY")
                }
            }
            null -> Unit
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            reminderAnalytics.end()
            overviewGreetings.endVisit()
        }
        promotions.update(promotions.schedule.copy(lastVisitActivityAt = System.currentTimeMillis()))
        loads.foreground(false)
        authGate.onStop()
        super.onStop()
    }

    internal fun inlineAllowed(screen: AdScreen): Boolean =
        bannerPlacement.value.hasInlineAd && !fullscreenReserved && adsEnabled() &&
            canAccessApp() && adScreen() == screen

    private fun adsEnabled() =
        adStage != AdStage.Quiet && !removeAdsPurchase.isAwaitingPaymentConfirmation && adsAllowed()

    private fun adsAllowed(): Boolean {
        if (BuildConfig.DEBUG && !(application as App).testAdsEnabled.value) return false
        return if (removeAdsPurchase.available) !removeAdsPurchase.owned.value else vm.adsDisabled.value != true
    }

    private fun interstitialPaywallPreviewEnabled(): Boolean =
        BuildConfig.DEBUG && (application as App).debugInterstitialPaywallEnabled.value

    private val standardInterstitials get() = adStage == AdStage.Inline || interstitialPaywallPreviewEnabled()

    private fun updateAds() {
        if (!adsEnabled()) {
            stopAds()
            return
        }
        if (adNetwork != null) {
            if (interstitialAd == null) loads.request()
            updateBannerPlacement()
            return
        }
        if (adInitializationJob?.isActive == true) return

        adInitializationJob = lifecycleScope.launch {
            val support = withContext(Dispatchers.IO) { AdNetworkSupport.detect(applicationContext) }
            if (support.banners || support.fullscreen) (application as App).awaitAdsInitialization()
            if (!adsEnabled()) return@launch
            adNetwork = support
            if (support.fullscreen) {
                interstitialAdLoader = InterstitialAdLoader(applicationContext)
                loads.request()
            }
            updateBannerPlacement()
        }
    }

    internal fun updateBannerPlacement() {
        val destination = navController?.currentDestination ?: return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !canAccessApp() ||
            destination.isScreen<RemoveAdsPaywall>() || destination.isScreen<RemoveAds>()
        ) return
        val network = when {
            adNetwork?.banners != true -> BannerPlacement.Hidden
            adStage == AdStage.Inline -> BannerPlacement.BottomAndInline
            else -> BannerPlacement.Bottom
        }
        _bannerPlacement.value = when {
            !adsEnabled() || adNetwork == null -> BannerPlacement.Hidden
            !promotions.schedule.returningAfterUsefulVisit || canPromoteAdRemoval == false -> network
            canPromoteAdRemoval == null -> BannerPlacement.Hidden
            else -> {
                promotions.update(promotions.schedule.chooseBanner())
                if (promotions.schedule.promoteBannerInVisit == true) BannerPlacement.Promotion else network
            }
        }
    }

    internal fun onRecordSaved(
        entry: NavBackStackEntry,
        financeKind: ReminderKind? = null,
        newFinanceEntry: Boolean = false,
    ) {
        val section = when {
            financeKind != null -> ReminderSection.FINANCE
            entry.destination.isScreen<GoalDetails>() || entry.destination.isScreen<GoalForm>() ||
                entry.destination.isScreen<Goals>() -> ReminderSection.GOALS
            entry.destination.isScreen<DebtForm>() ||
                entry.destination.isScreen<DebtPerson>() -> ReminderSection.DEBTS
            else -> null
        }
        section?.let {
            habitReminders.recordUse(it, financeKind, newFinanceEntry = newFinanceEntry)
        }
        val visit = promotions.schedule
        promotions.update(visit.copy(
            actionCompletedInVisit = true,
            progress = visit.progress.copy(lastSaveAt = System.currentTimeMillis()),
        ))
        // A save counts towards the threshold, but its result must stay visible.
        cancelInterstitialRequest()
    }

    internal fun onUserNavigation(entry: NavBackStackEntry) {
        interstitialActions.recordAction()
        if (standardInterstitials ||
            (promotions.schedule.actionCompletedInVisit && entry.destination.mainTab() != null &&
                !entry.destination.isScreen<Settings>())
        ) requestInterstitial(entry)
        else cancelInterstitialRequest()
    }

    internal fun onRecordReviewFinished(entry: NavBackStackEntry) {
        if (!standardInterstitials) requestInterstitial(entry)
    }

    internal fun adScreen(): AdScreen = navController?.currentDestination?.adScreen() ?: AdScreen.Other

    private fun interstitialGate(): InterstitialGate {
        val gate = adPolicy.gate(interstitialActions.actionCount)
        if (gate == InterstitialGate.Showing || interstitialPaywallPreviewEnabled()) return gate
        if (adNetwork?.fullscreen == false) return InterstitialGate.LowMemory
        return promotions.schedule.progress.block(System.currentTimeMillis(), adStage) ?: gate
    }

    private fun blocked(): SkipReason? = when (interstitialGate()) {
        InterstitialGate.Stage, InterstitialGate.Frequency, InterstitialGate.LowMemory -> SkipReason.Limit
        InterstitialGate.QuietTime -> SkipReason.Cooldown
        InterstitialGate.SessionLimit -> SkipReason.Limit
        InterstitialGate.Showing -> SkipReason.Showing
        InterstitialGate.Cooldown -> SkipReason.Cooldown
        is InterstitialGate.ActionsRemaining -> SkipReason.Changed
        InterstitialGate.Ready -> null
    }

    private fun skip(reason: SkipReason) {
        if (pendingOpportunity && !interstitialPaywallPreviewEnabled()) adAnalytics.skipped(reason, adScreen())
        pendingOpportunity = false
    }

    private fun requestInterstitial(target: NavBackStackEntry) {
        cancelInterstitialRequest()
        if (interstitialActions.actionCount < InterstitialPolicy.ACTIONS_REQUIRED ||
            (!interstitialPaywallPreviewEnabled() && !adsEnabled())
        ) return
        pendingOpportunity = true
        blocked()?.let { return skip(it) }
        if (lifecycle.currentState != Lifecycle.State.RESUMED) return skip(SkipReason.Busy)
        val nav = navController ?: return skip(SkipReason.Busy)
        if (nav.currentBackStackEntry != target) return skip(SkipReason.Changed)
        if (!target.destination.allowsInterstitial()) return skip(SkipReason.Screen)
        interstitialRequestJob = lifecycleScope.launch {
            if (!target.awaitVisible() || nav.currentBackStackEntry != target) {
                return@launch skip(SkipReason.Changed)
            }
            interstitialTarget = target
            if (hasWindowFocus()) showInterstitialIfReady()
        }
    }

    private fun cancelInterstitialRequest() {
        interstitialRequestJob?.cancel()
        interstitialRequestJob = null
        interstitialTarget = null
        skip(SkipReason.Changed)
    }

    internal fun recordPromoBannerShown() {
        if (!promotions.schedule.sawPromoBannerInVisit && bannerPlacement.value == BannerPlacement.Promotion && canAccessApp() &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            promotions.update(promotions.schedule.copy(sawPromoBannerInVisit = true))
            adAnalytics.ownBanner(adScreen())
        }
    }

    private fun showInterstitialIfReady() {
        val target = interstitialTarget ?: return
        interstitialTarget = null
        val recordScreen = target.destination.isRecordScreen()
        val paywallPreview = interstitialPaywallPreviewEnabled()
        blocked()?.let { return skip(it) }
        if (navController?.currentBackStackEntry != target) return skip(SkipReason.Changed)
        if (!target.destination.allowsInterstitial() ||
            target.lifecycle.currentState != Lifecycle.State.RESUMED ||
            (!paywallPreview && !adsEnabled()) ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !canAccessApp() || vm.appRating != null || (recordScreen && vm.isAutomaticRatingDue()) ||
            emergencyNotice.current?.isCurrent() == true
        ) return skip(SkipReason.Busy)
        val screen = adScreen()
        val ad = interstitialAd
        if (ad == null && !paywallPreview) {
            skip(if (loads.busy) SkipReason.Loading else SkipReason.Empty)
            loads.request()
            return
        }
        val attempt = adPolicy.tryStart(interstitialActions.actionCount) ?: return skip(SkipReason.Changed)
        pendingOpportunity = false
        interstitialAttempt = attempt

        val now = System.currentTimeMillis()
        val previewBanner = BuildConfig.DEBUG && (application as App).debugAdRemovalBannerEnabled.value
        val showPaywall = paywallPreview ||
            (canOfferAdRemoval && !previewBanner && bannerPlacement.value != BannerPlacement.Promotion &&
                promotions.schedule.automaticPaywall(now) == AutomaticPaywallGate.Ready)
        if (showPaywall && openAdRemovalPromotion(preview = paywallPreview)) {
            val paywall = navController?.currentBackStackEntry
            lifecycleScope.launch {
                try {
                    if (paywall?.awaitVisible() == true && navController?.currentBackStackEntry == paywall &&
                        adPolicy.recordShow(attempt)
                    ) {
                        interstitialActions.recordShow()
                        if (!paywallPreview) {
                            adAnalytics.automatic(screen, attempt.index)
                            recordFullscreen(automatic = true)
                        }
                    }
                } finally {
                    if (!attempt.counted && !paywallPreview) adAnalytics.skipped(SkipReason.Changed, screen)
                    finishInterstitial(attempt)
                }
            }
        } else if (!paywallPreview && ad != null) {
            showInterstitialAd(ad, attempt)
        } else {
            finishInterstitial(attempt)
        }
    }

    private suspend fun NavBackStackEntry.awaitVisible(): Boolean =
        lifecycle.currentStateFlow.first {
            it == Lifecycle.State.RESUMED || it == Lifecycle.State.DESTROYED
        } == Lifecycle.State.RESUMED

    internal fun adPromotionStatus(): AdPromotionStatus = AdPromotionStatus(
        schedule = promotions.schedule,
        availability = when {
            removeAdsPurchase.owned.value -> AdPromotionAvailability.Purchased
            !adsAllowed() -> AdPromotionAvailability.AdsOff
            canPromoteAdRemoval == true -> AdPromotionAvailability.Ready
            canPromoteAdRemoval == false || !removeAdsPurchase.available -> AdPromotionAvailability.CheckoutUnavailable
            else -> AdPromotionAvailability.CheckingCheckout
        },
        checkoutPending = removeAdsPurchase.isAwaitingPaymentConfirmation,
        interstitialLoaded = interstitialAd != null,
        retryPending = loads.waiting,
        interstitialGate = interstitialGate(),
        stage = adStage,
        bannersSupported = adNetwork?.banners != false,
        now = System.currentTimeMillis(),
    )

    internal fun openAdRemovalPromotion(preview: Boolean, fromBanner: Boolean = false): Boolean {
        val nav = navController ?: return false
        val debugPreview = BuildConfig.DEBUG && preview
        if (!debugPreview && (!canPurchaseAdRemoval || !adsEnabled())) return false
        if (!canAccessApp() ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            nav.currentDestination == null || nav.currentDestination?.isScreen<RemoveAdsPaywall>() == true ||
            nav.currentDestination?.isScreen<RemoveAds>() == true
        ) return false
        val awaitingConfirmation = removeAdsPurchase.isAwaitingPaymentConfirmation
        val route = when {
            fromBanner && awaitingConfirmation -> RemoveAds(PurchaseScreenReason.Banner, PaywallPlacement.Banner)
            debugPreview || !awaitingConfirmation -> RemoveAdsPaywall(
                if (fromBanner) PaywallPlacement.Banner else PaywallPlacement.Automatic,
            )
            else -> return false
        }
        nav.navigate(route)
        return true
    }

    private fun requestAd(request: AdLoads.Request) {
        val loader = checkNotNull(interstitialAdLoader)
        val id = if (BuildConfig.DEBUG) "demo-interstitial-yandex" else "R-M-1753297-2"
        loader.loadAd(yandexAdRequest(id, darkTheme), object : InterstitialAdLoadListener {
            override fun onAdLoaded(interstitialAd: InterstitialAd) {
                if (request.loaded()) this@MainActivity.interstitialAd = interstitialAd
            }

            override fun onAdFailedToLoad(error: AdRequestError) = request.failed(error.code)
        })
    }

    private fun recordFullscreen(automatic: Boolean) {
        val now = System.currentTimeMillis()
        val visit = promotions.schedule
        promotions.update(visit.copy(
            progress = visit.progress.shown(now),
            lastAutomaticPaywallAt = if (automatic) now else visit.lastAutomaticPaywallAt,
        ))
    }

    private fun showInterstitialAd(ad: InterstitialAd, attempt: InterstitialPolicy.Attempt) {
        val screen = adScreen()
        fun complete(dismissed: Boolean, exception: Boolean = false) {
            if (!finishInterstitial(attempt, dismissed)) return
            if (dismissed) {
                if (attempt.counted) adAnalytics.dismissed(screen, attempt.index)
            } else {
                adAnalytics.showFailed(screen, exception)
            }
            destroyInterstitialAd()
            loads.request()
        }
        val listener = object : InterstitialAdEventListener {
            override fun onAdShown() {
                if (adPolicy.recordShow(attempt)) {
                    interstitialActions.recordShow()
                    recordFullscreen(automatic = false)
                }
            }

            override fun onAdFailedToShow(adError: AdError) = complete(dismissed = false)
            override fun onAdDismissed() = complete(dismissed = true)
            override fun onAdClicked() = Unit

            override fun onAdImpression(impressionData: ImpressionData?) {
                if (adPolicy.recordImpression(attempt)) {
                    adAnalytics.impression(AdFormat.Interstitial, screen, attempt.index)
                }
            }
        }
        try {
            ad.setAdEventListener(listener)
            ad.show(this)
        } catch (_: RuntimeException) {
            complete(dismissed = false, exception = true)
        }
    }

    private fun finishInterstitial(attempt: InterstitialPolicy.Attempt, dismissed: Boolean = false): Boolean {
        if (!adPolicy.finish(attempt, dismissed)) return false
        interstitialAttempt = null
        return true
    }

    private fun stopAds() {
        cancelInterstitialRequest()
        _bannerPlacement.value = BannerPlacement.Hidden
        adInitializationJob?.cancel()
        adInitializationJob = null
        adNetwork = null
        stopLoadingInterstitials()
        interstitialAttempt?.let(::finishInterstitial)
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
        loads.cancel()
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
        outState.putBoolean(SHORTCUT_HANDLED, intent.action != ExpenseShortcut.ACTION)
        outState.putBoolean("statementHandled", intent.action != Intent.ACTION_SEND)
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
        private const val SHORTCUT_HANDLED = "expenseShortcutHandled"
        private const val TAB_ROOT_STATE = "tabRootState"
        private val adPolicy = InterstitialPolicy()
    }
}

internal enum class BannerPlacement {
    Hidden, Bottom, BottomAndInline, Promotion;

    val hasBottomAd get() = this == Bottom || this == BottomAndInline
    val hasInlineAd get() = this == BottomAndInline
}
