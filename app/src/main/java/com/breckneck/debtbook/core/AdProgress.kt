package com.breckneck.debtbook.core

import android.content.SharedPreferences
import java.util.Calendar

internal enum class AdStage(val fullscreenLimit: Int, val eventValue: String) {
    Quiet(0, "quiet"), Banner(0, "banner"), OnceDaily(1, "once_daily"),
    TwiceDaily(2, "twice_daily"), Inline(2, "inline"),
}

/** One installation, across process restarts. A midnight crossing never promotes an open visit. */
internal data class AdProgress(
    val existing: Boolean = false,
    val activeDays: Int = 0,
    val lastDay: Int = 0,
    val firstBannerDay: Int = 0,
    val visitStartedAt: Long = 0,
    val lastSaveAt: Long = 0,
    val lastShowAt: Long = 0,
    val previousShowAt: Long = 0,
) {
    val stage: AdStage get() = when {
        existing -> AdStage.Inline
        firstBannerDay == 0 -> AdStage.Quiet
        lastDay == firstBannerDay -> AdStage.Banner
        activeDays < 5 -> AdStage.OnceDaily
        activeDays < 10 -> AdStage.TwiceDaily
        else -> AdStage.Inline
    }

    fun startVisit(now: Long, usefulHistory: Boolean): AdProgress {
        if (existing) return copy(visitStartedAt = now)
        val day = Calendar.getInstance().run {
            timeInMillis = now
            get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR)
        }
        // Never award another day for a clock change backwards or a return on the same date.
        val days = if (day > lastDay) (activeDays + 1).coerceAtMost(10) else activeDays
        val latest = maxOf(day, lastDay)
        return copy(
            visitStartedAt = now,
            activeDays = days,
            lastDay = latest,
            firstBannerDay = if (firstBannerDay == 0 && usefulHistory && days >= 2) latest else firstBannerDay,
        )
    }

    fun shown(now: Long) = copy(previousShowAt = lastShowAt, lastShowAt = now)

    fun canLoadFullscreen(now: Long, mode: AdStage = stage): Boolean {
        if (mode.fullscreenLimit == 0 || visitStartedAt == 0L) return false
        if (lastShowAt >= visitStartedAt || (lastShowAt != 0L && now - lastShowAt < MIN_GAP_MS)) return false
        val oldest = if (mode.fullscreenLimit == 1) lastShowAt else previousShowAt
        return oldest == 0L || now - oldest >= DAY_MS
    }

    fun block(now: Long, mode: AdStage = stage): InterstitialGate? = when {
        mode.fullscreenLimit == 0 -> InterstitialGate.Stage
        !canLoadFullscreen(now, mode) -> InterstitialGate.Frequency
        now - visitStartedAt < 30_000L || (lastSaveAt != 0L && now - lastSaveAt < 5_000L) ->
            InterstitialGate.QuietTime
        else -> null
    }

    fun writeTo(editor: SharedPreferences.Editor) = with(editor) {
        putBoolean("preProgression", existing)
        putInt("adActiveDays", activeDays)
        putInt("adLastDay", lastDay)
        putInt("firstBannerDay", firstBannerDay)
        putLong("visitStartedAt", visitStartedAt)
        putLong("lastSaveAt", lastSaveAt)
        putLong("lastShowAt", lastShowAt)
        putLong("previousShowAt", previousShowAt)
    }

    companion object {
        private const val MIN_GAP_MS = 4 * 60 * 60_000L
        private const val DAY_MS = 24 * 60 * 60_000L

        fun read(preferences: SharedPreferences, hadInstallation: Boolean) = with(preferences) {
            AdProgress(
                existing = getBoolean("preProgression", hadInstallation || getLong("lastVisitActivityAt", 0) != 0L),
                activeDays = getInt("adActiveDays", 0),
                lastDay = getInt("adLastDay", 0),
                firstBannerDay = getInt("firstBannerDay", 0),
                visitStartedAt = getLong("visitStartedAt", 0),
                lastSaveAt = getLong("lastSaveAt", 0),
                lastShowAt = getLong("lastShowAt", 0),
                previousShowAt = getLong("previousShowAt", 0),
            )
        }
    }
}
