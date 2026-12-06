package com.breckneck.debtbook.core

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InterstitialSaveCounter @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)

    internal val savedRecords: Int
        get() = preferences.getInt(SAVED_RECORDS, 0)

    @Synchronized
    internal fun recordSave() {
        val count = savedRecords
        if (count < InterstitialPolicy.SAVES_REQUIRED) {
            preferences.edit { putInt(SAVED_RECORDS, count + 1) }
        }
    }

    @Synchronized
    internal fun recordShow() {
        preferences.edit { putInt(SAVED_RECORDS, 0) }
    }

    private companion object {
        const val SAVED_RECORDS = "saved_records"
    }
}
