package com.breckneck.debtbook.core.onboarding

import android.content.Context
import androidx.core.content.edit

private const val REPLAY_ON_LAUNCH = "replay_on_launch"

private val Context.devOnboardingPreferences
    get() = getSharedPreferences("dev_onboarding", Context.MODE_PRIVATE)

internal val Context.devOnboardingReplayPending: Boolean
    get() = devOnboardingPreferences.getBoolean(REPLAY_ON_LAUNCH, false)

internal fun Context.scheduleDevOnboardingReplay() {
    devOnboardingPreferences.edit { putBoolean(REPLAY_ON_LAUNCH, true) }
}

internal fun Context.consumeDevOnboardingReplay(): Boolean {
    if (!devOnboardingReplayPending) return false
    devOnboardingPreferences.edit { remove(REPLAY_ON_LAUNCH) }
    return true
}
