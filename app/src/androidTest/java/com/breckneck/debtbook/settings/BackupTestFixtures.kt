package com.breckneck.debtbook.settings

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModelProvider
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.Backup
import com.breckneck.debtbook.core.navigation.OnboardingWelcome
import com.breckneck.debtbook.settings.synchronization.SynchronizationViewModel
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.deptbook.domain.model.AppDataLists
import repository.AppDataRepositoryImpl

/** Install fixture providers on an already opened backup screen. */
internal fun MainActivity.backupFixtureModel(): SynchronizationViewModel {
    val entry = requireNotNull(navController).getBackStackEntry<Backup>()
    return ViewModelProvider(entry)[SynchronizationViewModel::class.java]
}

internal fun MainActivity.onboardingBackupFixtureModel(): SynchronizationViewModel {
    val entry = requireNotNull(navController).getBackStackEntry<OnboardingWelcome>()
    return ViewModelProvider(entry)[SynchronizationViewModel::class.java]
}

/** The fixture replaces ledger data on a dedicated instrumented test installation. */
internal fun withEmptyBookForFirstRunBackup(
    context: Context,
    repository: AppDataRepositoryImpl,
    block: (AppDataLists) -> Unit,
) {
    val original = repository.getAllAppData()
    val empty = original.copy(
        humanList = emptyList(), debtList = emptyList(), journalEntryList = emptyList(),
        financeList = emptyList(), goalList = emptyList(), goalDepositList = emptyList(),
    )
    val app = context.applicationContext as App
    val previousHistory = app.onboarding.history()
    val introWasComplete = context.getSharedPreferences("first_run", Context.MODE_PRIVATE)
        .getBoolean("intro_completed", false)
    val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    val originalCurrency = preferences.getString("default_currency", null)
    val flags = mapOf("ads_disabled" to true, "pin_code_is_enabled" to false, "is_authorized" to false)
    val originalFlags = flags.keys.associateWith { key ->
        preferences.all[key] as? Boolean
    }
    try {
        repository.replaceAllAppData(empty)
        preferences.edit(commit = true) {
            putString("default_currency", "EUR")
            flags.forEach { (key, enabled) -> putBoolean(key, enabled) }
        }
        resetFirstRun(context)
        context.launchFromFirstRunLauncher()
        block(empty)
    } finally {
        finishLauncherActivities()
        repository.replaceAllAppData(original)
        preferences.edit(commit = true) {
            putString("default_currency", originalCurrency)
            originalFlags.forEach { (key, enabled) ->
                if (enabled == null) remove(key) else putBoolean(key, enabled)
            }
        }
        resetFirstRun(context)
        app.onboarding.mergeRestored(previousHistory)
        if (introWasComplete) app.onboarding.skip()
    }
}
