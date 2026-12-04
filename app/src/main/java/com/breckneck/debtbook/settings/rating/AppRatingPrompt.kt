package com.breckneck.debtbook.settings.rating

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

private const val LEGACY_DEBT_THRESHOLD = "debts_quantity_for_app_rate_dialog_show"
private const val SAVES_UNTIL_PROMPT = "saves_until_rating_prompt"
private const val PROMPTS_DISMISSED = "rating_prompts_dismissed"
private const val FIRST_PROMPT_SAVES = 10
private const val REPEAT_PROMPT_SAVES = 20
private const val PROMPT_LIMIT = 2

@Singleton
class AppRatingPrompt @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)

    val due = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SAVES_UNTIL_PROMPT || key == PROMPTS_DISMISSED || key == LEGACY_DEBT_THRESHOLD) {
                trySend(isDue())
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(isDue())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    @Synchronized
    fun recordSave() {
        val dismissed = promptsDismissed()
        if (dismissed >= PROMPT_LIMIT) return
        val remaining = savesRemaining(dismissed)
        if (remaining > 0) preferences.edit { putInt(SAVES_UNTIL_PROMPT, remaining - 1) }
    }

    @Synchronized
    fun dismissAutomaticPrompt() {
        val dismissed = promptsDismissed()
        if (dismissed >= PROMPT_LIMIT || savesRemaining(dismissed) > 0) return
        preferences.edit {
            putInt(PROMPTS_DISMISSED, dismissed + 1)
            putInt(SAVES_UNTIL_PROMPT, REPEAT_PROMPT_SAVES)
        }
    }

    @Synchronized
    fun isDue(): Boolean {
        val dismissed = promptsDismissed()
        return dismissed < PROMPT_LIMIT && savesRemaining(dismissed) == 0
    }

    private fun promptsDismissed(): Int {
        // The old setting advanced by ten after each closed automatic prompt.
        val legacyThreshold = preferences.getInt(LEGACY_DEBT_THRESHOLD, 10)
        val legacyDismissed = (legacyThreshold / 10 - 1).coerceIn(0, PROMPT_LIMIT)
        return maxOf(preferences.getInt(PROMPTS_DISMISSED, 0), legacyDismissed)
    }

    private fun savesRemaining(dismissed: Int): Int = preferences.getInt(
        SAVES_UNTIL_PROMPT,
        if (dismissed == 0) FIRST_PROMPT_SAVES else REPEAT_PROMPT_SAVES,
    )
}
