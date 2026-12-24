package com.breckneck.debtbook.core.navigation

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.breckneck.debtbook.settings.main.LanguageScreen
import com.breckneck.debtbook.app.EntryScreen
import android.content.Intent
import android.os.Build
import android.provider.Settings as DeviceSettings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.toRoute
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.auth.AuthorizationViewModel
import com.breckneck.debtbook.auth.allowedPINAction
import com.breckneck.debtbook.auth.screen.PinEntryScreen
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.MainViewModel
import com.breckneck.debtbook.core.currency.CurrencyPickerScreen
import com.breckneck.debtbook.core.ui.theme.bubbleColors
import com.breckneck.debtbook.reminders.RemindersScreen
import com.breckneck.debtbook.settings.ads.AdRemovalPaywall
import com.breckneck.debtbook.settings.ads.CheckoutScreen
import com.breckneck.debtbook.settings.ads.PaywallPlacement
import com.breckneck.debtbook.settings.ads.PurchaseScreenReason
import com.breckneck.debtbook.settings.ads.PurchaseSource
import com.breckneck.debtbook.settings.ads.PurchaseState
import com.breckneck.debtbook.settings.ads.RemoveAdsScreen
import com.breckneck.debtbook.settings.ads.RemoveAdsViewModel
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.main.AppearanceScreen
import com.breckneck.debtbook.settings.main.SettingsScreen
import com.breckneck.debtbook.settings.main.SettingsViewModel
import com.breckneck.debtbook.settings.openSettingsIntent
import com.breckneck.debtbook.settings.security.AppSecurityScreen
import com.breckneck.debtbook.settings.synchronization.BackupRoute
import com.breckneck.deptbook.domain.util.PINCodeAction
import kotlinx.coroutines.flow.first

internal const val SETTINGS_TAB_VISIT = "settingsTabVisit"

internal fun NavGraphBuilder.settingsDestinations(
    nav: NavHostController,
    insets: @Composable () -> PaddingValues,
    activity: MainActivity,
    main: MainViewModel,
) {
    val analytics = (activity.application as App).purchaseAnalytics
    destination<Settings>(nav) {
        val vm = hiltViewModel<SettingsViewModel>(entry)
        WhileResumed {
            vm.refreshDefaultCurrency()
            main.getIsPINCodeEnabled()
        }
        val defaultCurrency by vm.defaultCurrency.observeAsState("")
        val theme by main.appTheme.observeAsState()
        val pinEnabled by main.isPINCodeEnabled.observeAsState(false)
        val adRemovalPurchased by activity.removeAdsPurchase.owned.collectAsStateWithLifecycle()
        val price by activity.removeAdsPurchase.offerPrice.collectAsStateWithLifecycle()
        Surface(color = bubbleColors().background, contentColor = bubbleColors().ink) {
            SettingsScreen(
                hostInsets = insets(),
                onReminders = { openFromUser(Reminders, activity) },
                defaultCurrency = defaultCurrency,
                theme = AppTheme.fromPreference(theme),
                pinEnabled = pinEnabled,
                adRemovalPurchased = adRemovalPurchased,
                adRemovalPrice = price.takeIf { activity.canOfferAdRemoval },
                tabVisit = entry.savedStateHandle[SETTINGS_TAB_VISIT] ?: 0,
                analytics = activity.entryAnalytics,
                onBackup = { openFromUser(Backup, activity) },
                onRate = { if (isCurrent) main.showAppRating(fromSettings = true) },
                onAppSecurity = { openFromUser(AppSecurity, activity) },
                onDefaultCurrency = { openFromUser(DefaultCurrency, activity) },
                onAppearance = { openFromUser(Appearance, activity) },
                onLanguage = {
                    if (isCurrent) {
                        activity.entryAnalytics.actionPressed(EntryAction.OPEN_LANGUAGE)
                        openFromUser(Language, activity)
                    }
                },
                onRemoveAds = if (activity.removeAdsPurchase.available) ({
                    if (isCurrent) {
                        if (!adRemovalPurchased) activity.entryAnalytics.actionPressed(EntryAction.OPEN_AD_REMOVAL)
                        open(
                            if (activity.canOfferAdRemoval) RemoveAdsPaywall(PaywallPlacement.Settings)
                            else RemoveAds(placement = PaywallPlacement.Settings),
                        )
                    }
                }) else null,
                devMenuRow = devMenuRow(),
                onExternal = { action -> if (isCurrent) activity.openSettingsLink(action) },
            )
        }
    }

    destination<Reminders>(nav) {
        RemindersScreen(activity, insets(), ::back,
            onDue = { row ->
                if (isCurrent && activity.canAccessApp()) {
                    nav.selectTab(MainTab.DEBTS)
                    nav.popBackStack<Debts>(inclusive = false)
                    nav.navigate(DebtPerson(row.humanId, row.currency, row.person, openDebtId = row.debtId))
                }
            },
        )
    }

    destination<ReminderEditor>(nav) {
        // Older saved back stacks can still contain the full-screen editor.
        WhileResumed { back() }
    }

    destination<RemoveAdsPaywall>(nav) {
        val placement = entry.toRoute<RemoveAdsPaywall>().placement
        val vm = hiltViewModel<RemoveAdsViewModel>(entry)
        val replacePaywall: (RemoveAds) -> Unit = { route ->
            open(route) { popUpTo<RemoveAdsPaywall> { inclusive = true } }
        }
        val openingBrowser by entry.savedStateHandle.getStateFlow(RETURN_FROM_CHECKOUT, false)
            .collectAsStateWithLifecycle()
        val finishCheckoutHandoff = {
            if (isCurrent && entry.savedStateHandle.get<Boolean>(RETURN_FROM_CHECKOUT) == true) {
                replacePaywall(RemoveAds(PurchaseScreenReason.BrowserReturn, placement))
                true
            } else {
                false
            }
        }
        DisposableEffect(activity, entry) {
            val observer = LifecycleEventObserver { _, event ->
                // Leave the paywall visible until the browser covers the app.
                if (event == Lifecycle.Event.ON_STOP) finishCheckoutHandoff()
            }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
        WhileResumed {
            // A browser window may only pause the app. The flag also survives process recreation.
            if (finishCheckoutHandoff()) return@WhileResumed
            if (isCurrent) analytics.paywallShown(entry.savedStateHandle, placement)
            vm.checkout.collect { link ->
                if (isCurrent && activity.canAccessApp() && entry.savedStateHandle.get<Boolean>(RETURN_FROM_CHECKOUT) != true) {
                    entry.savedStateHandle[RETURN_FROM_CHECKOUT] = true
                    if (!vm.openCheckout(link) { activity.openSettingsIntent(Intent(Intent.ACTION_VIEW, it.toUri())) }) {
                        replacePaywall(RemoveAds(PurchaseScreenReason.BrowserError, placement))
                    }
                }
            }
        }
        WhileResumed {
            if (entry.savedStateHandle.get<Boolean>(RETURN_FROM_CHECKOUT) == true) return@WhileResumed
            vm.refresh()
            vm.state.first { it.purchase?.state == PurchaseState.Owned }
            replacePaywall(RemoveAds(PurchaseScreenReason.StatusCheck, placement))
        }
        if (isResumed() && LocalRouteActive.current) {
            DisposableEffect(activity) {
                val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                val lightStatusBars = insetsController.isAppearanceLightStatusBars
                insetsController.isAppearanceLightStatusBars = false
                onDispose { insetsController.isAppearanceLightStatusBars = lightStatusBars }
            }
        }
        AdRemovalPaywall(
            vm,
            openingBrowser = openingBrowser,
            close = {
                if (isCurrent) {
                    activity.onAdRemovalBack(entry)
                    back()
                }
            },
            buy = { price ->
                if (isCurrent) {
                    analytics.paywallShown(entry.savedStateHandle, placement)
                    vm.startCheckout(PurchaseSource(CheckoutScreen.Paywall, placement), price)
                }
            },
            restore = { replacePaywall(RemoveAds(PurchaseScreenReason.Restore, placement)) },
        )
    }

    destination<RemoveAds>(nav) {
        val route = entry.toRoute<RemoveAds>()
        val vm = hiltViewModel<RemoveAdsViewModel>(entry)
        WhileResumed {
            vm.refresh()
            val state = vm.state.first { !it.busy && it.purchase != null }
            if (isCurrent) analytics.purchaseScreenShown(
                entry.savedStateHandle, route.reason, route.placement,
                checkNotNull(state.purchase).state, state.canPay,
            )
            vm.checkout.collect { link ->
                if (isCurrent) vm.openCheckout(link) { activity.openSettingsIntent(Intent(Intent.ACTION_VIEW, it.toUri())) }
            }
        }
        RemoveAdsScreen(
            vm, insets(), openRestore = route.reason == PurchaseScreenReason.Restore, onBack = ::back,
            onCheckout = { vm.startCheckout(PurchaseSource(CheckoutScreen.PurchaseScreen, route.placement)) },
        )
    }

    destination<DefaultCurrency>(nav) {
        val vm = hiltViewModel<SettingsViewModel>(entry)
        val currency by vm.defaultCurrency.observeAsState("")
        CurrencyPickerScreen(
            title = stringResource(R.string.default_currency),
            selectedCode = currency,
            hostInsets = insets(),
            onBack = ::back,
            onCurrencySelected = { code ->
                if (isCurrent) {
                    vm.setDefaultCurrency(code)
                    activity.startTickVibration()
                    back()
                }
            },
        )
    }

    destination<Language>(nav) {
        val active = LocalRouteActive.current && isResumed()
        if (active) {
            WhileResumed {
                if (isCurrent && entry.savedStateHandle.get<Boolean>("languageShown") != true) {
                    entry.savedStateHandle["languageShown"] = true
                    activity.entryAnalytics.screenShown(EntryScreen.LANGUAGE)
                }
            }
        }
        LanguageScreen(
            hostInsets = insets(),
            active = active,
            analytics = activity.entryAnalytics,
            onBack = {
                if (isCurrent) {
                    activity.entryAnalytics.actionPressed(EntryAction.LANGUAGE_BACK)
                    back()
                }
            },
            onSelect = { tag ->
                if (isCurrent) {
                    val action = if (tag.isEmpty()) EntryAction.USE_SYSTEM_LANGUAGE else EntryAction.SELECT_LANGUAGE
                    activity.entryAnalytics.actionPressed(action)
                    activity.startTickVibration()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                }
            },
        )
    }

    destination<Appearance>(nav) {
        val vm = hiltViewModel<SettingsViewModel>(entry)
        val theme by vm.appTheme.observeAsState()
        AppearanceScreen(AppTheme.fromPreference(theme), insets(), ::back) { selection ->
            if (isCurrent) {
                activity.startTickVibration()
                vm.setAppTheme(selection.name)
                main.getAppTheme()
            }
        }
    }

    destination<AppSecurity>(nav) {
        val vm = hiltViewModel<SettingsViewModel>(entry)
        var biometrics by remember { mutableIntStateOf(BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG)) }
        val prompt = remember(activity, vm) {
            BiometricPrompt(activity, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (isCurrent && main.isPINCodeEnabled.value == true) vm.setIsFingerprintAuthEnabled(true)
                }
            })
        }
        WhileResumed {
            main.getIsPINCodeEnabled()
            vm.getIsFingerprintAuthEnabled()
            biometrics = BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG)
        }
        AppSecurityScreen(
            hostInsets = insets(),
            vm = vm,
            pinEnabled = main.isPINCodeEnabled,
            showBiometrics = biometrics == BiometricManager.BIOMETRIC_SUCCESS ||
                (Build.VERSION.SDK_INT >= 30 && biometrics == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED),
            onBack = ::back,
            onPin = { openFromUser(PinManagement(it.name), activity) },
            onBiometrics = {
                if (isCurrent) when {
                    vm.isFingerprintAuthEnabled.value == true -> vm.setIsFingerprintAuthEnabled(false)
                    biometrics == BiometricManager.BIOMETRIC_SUCCESS -> prompt.authenticate(
                        BiometricPrompt.PromptInfo.Builder()
                            .setTitle(activity.getString(R.string.unlock_with_fingerprint))
                            .setAllowedAuthenticators(BIOMETRIC_STRONG)
                            .setNegativeButtonText(activity.getString(R.string.cancel)).build()
                    )
                    Build.VERSION.SDK_INT >= 30 -> activity.openSettingsIntent(Intent(DeviceSettings.ACTION_BIOMETRIC_ENROLL)
                        .putExtra(DeviceSettings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BIOMETRIC_STRONG))
                }
            },
            onTick = activity::startTickVibration,
        )
    }

    destination<PinManagement>(nav) {
        val vm = hiltViewModel<AuthorizationViewModel>(entry)
        val action = remember(vm) {
            allowedPINAction(entry.toRoute<PinManagement>().action, vm.isPINCodeEnabled.value == true, trustedCaller = true)
                .also {
                    vm.setPINCodeAction(it)
                    if (it != PINCodeAction.CHECK) vm.loadStoredPIN(activity)
                }
        }
        DisposableEffect(activity) {
            activity.setPinEntryVisible(true)
            onDispose { activity.setPinEntryVisible(false) }
        }
        if (action == PINCodeAction.CHECK) {
            WhileResumed { back() }
        } else {
            val title = when (action) {
                PINCodeAction.ENABLE -> R.string.enable_pin
                PINCodeAction.CHANGE -> R.string.change_pin_code
                PINCodeAction.DISABLE -> R.string.disable_pin
                PINCodeAction.CHECK -> R.string.change_pin_code
            }
            PinEntryScreen(vm, insets(), title = stringResource(title), onBack = ::back, onAuthenticated = {
                main.getIsPINCodeEnabled()
                back()
            })
        }
    }

    destination<Backup>(nav) {
        BackupRoute(hiltViewModel(entry), insets(), activity, ::back)
    }

    devMenuDestination(nav, insets, activity)
}

internal fun MainActivity.onAdRemovalBack(entry: NavBackStackEntry) {
    if (!entry.destination.hasRoute<RemoveAdsPaywall>() ||
        entry.savedStateHandle.get<Boolean>(RETURN_FROM_CHECKOUT) == true
    ) return
    val placement = entry.toRoute<RemoveAdsPaywall>().placement
    val analytics = (application as App).purchaseAnalytics
    analytics.paywallShown(entry.savedStateHandle, placement)
    analytics.paywallDismissed(entry.savedStateHandle, placement)
}

private const val RETURN_FROM_CHECKOUT = "remove_ads_return_from_checkout"

private fun MainActivity.openSettingsLink(action: Int) {
    val intent = when (action) {
        R.string.write_email_to_developer -> Intent(Intent.ACTION_SENDTO, "mailto:pavlikbrichkin@yandex.ru".toUri())
            .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.email_subject, BuildConfig.VERSION_NAME))
        R.string.support_us -> Intent(Intent.ACTION_VIEW, "https://pay.cloudtips.ru/p/5c867537".toUri())
        else -> Intent(Intent.ACTION_VIEW, getString(R.string.privacy_policy_url).toUri())
    }
    openSettingsIntent(intent)
}
