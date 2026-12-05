package com.breckneck.debtbook.settings.rating

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val LEGACY_DEBT_THRESHOLD = "debts_quantity_for_app_rate_dialog_show"
private const val SAVES_UNTIL_PROMPT = "saves_until_rating_prompt"
private const val ACTIVE_DAYS = "rating_save_days"
private const val PROMPTS_DISMISSED = "rating_prompts_dismissed"
private const val FIRST_DISMISSED_AT = "first_rating_prompt_dismissed_at"
private const val REPEAT_READY = "repeat_rating_prompt_ready"
private const val APP_RATED = "app_rate"
private const val FIRST_PROMPT_SAVES = 10
private const val FIRST_PROMPT_ACTIVE_DAYS = 3
private const val REPEAT_PROMPT_SAVES = 20
private const val PROMPT_LIMIT = 2
private val REPEAT_WAIT_MILLIS = TimeUnit.DAYS.toMillis(14)

@Singleton
class AppRatingPrompt @Inject constructor(@ApplicationContext context: Context) {
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)

    val due = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                null, SAVES_UNTIL_PROMPT, ACTIVE_DAYS, PROMPTS_DISMISSED, REPEAT_READY,
                APP_RATED, LEGACY_DEBT_THRESHOLD -> trySend(isDue())
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(isDue())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun recordSave() = recordSave(System.currentTimeMillis())

    @Synchronized
    internal fun recordSave(nowMillis: Long) {
        val dismissed = promptsDismissed()
        if (rated() || dismissed >= PROMPT_LIMIT) return

        val remaining = savesRemaining(dismissed)
        val nextRemaining = (remaining - 1).coerceAtLeast(0)
        if (dismissed == 0) {
            val days = activeDays()
            val nextDays = if (days.size < FIRST_PROMPT_ACTIVE_DAYS) {
                days + LedgerDate.fromDate(Date(nowMillis))
            } else days
            if (remaining != nextRemaining || days != nextDays) {
                preferences.edit {
                    putInt(SAVES_UNTIL_PROMPT, nextRemaining)
                    putStringSet(ACTIVE_DAYS, nextDays)
                }
            }
        } else {
            val firstDismissedAt = preferences.getLong(FIRST_DISMISSED_AT, 0)
            // Older versions recorded the number of prompts, without the outcome or time.
            if (firstDismissedAt == 0L || preferences.getBoolean(REPEAT_READY, false)) return
            val repeatReady = nextRemaining == 0 && nowMillis - firstDismissedAt >= REPEAT_WAIT_MILLIS
            if (remaining != nextRemaining || repeatReady) {
                preferences.edit {
                    putInt(SAVES_UNTIL_PROMPT, nextRemaining)
                    putBoolean(REPEAT_READY, repeatReady)
                }
            }
        }
    }

    @Synchronized
    fun dismissAutomaticPrompt(nowMillis: Long = System.currentTimeMillis()) {
        if (!isDue()) return
        val dismissed = promptsDismissed()
        preferences.edit {
            putInt(PROMPTS_DISMISSED, dismissed + 1)
            if (dismissed == 0) {
                putLong(FIRST_DISMISSED_AT, nowMillis)
                putInt(SAVES_UNTIL_PROMPT, REPEAT_PROMPT_SAVES)
            }
        }
    }

    @Synchronized
    fun recordRating() {
        if (!rated()) preferences.edit { putBoolean(APP_RATED, true) }
    }

    @Synchronized
    fun isDue(): Boolean {
        if (rated()) return false
        return when (promptsDismissed()) {
            0 -> savesRemaining(0) == 0 && activeDays().size >= FIRST_PROMPT_ACTIVE_DAYS
            1 -> preferences.getBoolean(REPEAT_READY, false)
            else -> false
        }
    }

    private fun rated() = preferences.getBoolean(APP_RATED, false)

    private fun activeDays() = preferences.getStringSet(ACTIVE_DAYS, emptySet()).orEmpty()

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
