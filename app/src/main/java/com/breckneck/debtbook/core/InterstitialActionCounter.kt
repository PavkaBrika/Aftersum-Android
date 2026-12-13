package com.breckneck.debtbook.core

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InterstitialActionCounter internal constructor(context: Context, private val analytics: AdAnalytics) {
    @Inject constructor(@ApplicationContext context: Context) : this(context, AdAnalytics())

    private val preferences = context.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)

    internal val actionCount: Int
        get() = preferences.getInt(ACTION_COUNT, preferences.getInt(LEGACY_SAVE_COUNT, 0))
            .coerceIn(0, InterstitialPolicy.ACTIONS_REQUIRED)

    @Synchronized
    internal fun recordAction() {
        val count = actionCount
        if (count < InterstitialPolicy.ACTIONS_REQUIRED) {
            preferences.edit {
                putInt(ACTION_COUNT, count + 1)
                remove(LEGACY_SAVE_COUNT)
            }
            if (count + 1 == InterstitialPolicy.ACTIONS_REQUIRED) analytics.threshold()
        }
    }

    @Synchronized
    internal fun recordShow() {
        preferences.edit {
            putInt(ACTION_COUNT, 0)
            remove(LEGACY_SAVE_COUNT)
        }
    }

    private companion object {
        const val ACTION_COUNT = "action_count"
        const val LEGACY_SAVE_COUNT = "saved_records"
    }
}
