package com.breckneck.debtbook.core

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AdProgressTest {
    private val values = mutableMapOf<String, Any>()
    private val preferences = mock<SharedPreferences>()
    private val context = mock<Context>()

    init {
        val editor = mock<SharedPreferences.Editor>()
        whenever(context.getSharedPreferences(any(), any())).thenReturn(preferences)
        whenever(preferences.edit()).thenReturn(editor)
        whenever(preferences.contains(any())).doAnswer { it.getArgument<String>(0) in values }
        whenever(preferences.getLong(any(), any())).doAnswer { values[it.getArgument<String>(0)] as? Long ?: it.getArgument(1) }
        whenever(preferences.getInt(any(), any())).doAnswer { values[it.getArgument<String>(0)] as? Int ?: it.getArgument(1) }
        whenever(preferences.getBoolean(any(), any())).doAnswer { values[it.getArgument<String>(0)] as? Boolean ?: it.getArgument(1) }
        whenever(editor.putLong(any(), any())).doAnswer {
            values[it.getArgument(0)] = it.getArgument<Long>(1)
            editor
        }
        whenever(editor.putInt(any(), any())).doAnswer {
            values[it.getArgument(0)] = it.getArgument<Int>(1)
            editor
        }
        whenever(editor.putBoolean(any(), any())).doAnswer {
            values[it.getArgument(0)] = it.getArgument<Boolean>(1)
            editor
        }
        whenever(editor.remove(any())).doAnswer {
            values.remove(it.getArgument<String>(0))
            editor
        }
    }

    @Test fun bothProgressKeysRestoreReadinessWithoutShowing() {
        for (key in listOf("action_count", "saved_records")) {
            for (count in listOf(0, 9, 10, 19, 20)) {
                values.clear()
                values[key] = count
                val events = mutableListOf<String>()
                val counter = InterstitialActionCounter(context, AdAnalytics { name, _ -> events.add(name) })
                assertEquals(minOf(count, 10), counter.actionCount)
                counter.recordAction()
                assertEquals(minOf(count + 1, 10), InterstitialActionCounter(context).actionCount)
                if (count >= 9) counter.recordAction()
                assertEquals(if (count == 9) listOf("ad_threshold_reached") else emptyList(), events)
                counter.recordShow()
                assertEquals(0, InterstitialActionCounter(context).actionCount)
                assertFalse("saved_records" in values)
            }
        }
    }

    @Test fun updatesOfOldInstallsStartAtMaximumAndKeepTheirExistingHistory() {
        values["lastVisitActivityAt"] = 1_700_000_000_000L
        values["lastAutomaticPaywallAt"] = 1_690_000_000_000L
        values["promoteBannerInVisit"] = true
        val store = AdRemovalPromotionStore(preferences)
        store.update(store.schedule.enterVisit(1_700_000_000_100L))
        assertEquals(AdStage.Inline, store.schedule.progress.stage)
        assertEquals(true, store.schedule.promoteBannerInVisit)
        assertEquals(1_690_000_000_000L, store.schedule.lastAutomaticPaywallAt)
        val shown = store.schedule.progress.shown(1_700_000_040_000L)
        store.update(store.schedule.copy(progress = shown))
        val restarted = AdRemovalPromotionStore(preferences)
        assertEquals(shown, restarted.schedule.progress)
        assertTrue(restarted.schedule.progress.canLoadFullscreen(1_700_000_060_000L))
        assertNull(restarted.schedule.progress.block(1_700_000_060_000L))
        values.clear()
        val olderApp = AdRemovalPromotionStore(preferences, existingInstallation = true)
        assertEquals(AdStage.Inline, olderApp.schedule.progress.stage)
    }

    @Test fun updatingTheAppDuringProgressionDoesNotSkipTheRemainingStages() {
        val first = AdRemovalPromotionStore(preferences)
        val now = 1_700_000_000_000L
        first.update(first.schedule.enterVisit(now).copy(actionCompletedInVisit = true))
        val updated = AdRemovalPromotionStore(preferences, existingInstallation = true)
        assertEquals(AdStage.Quiet, updated.schedule.progress.stage)
        val dayTwo = updated.schedule.enterVisit(now + 86_400_000L)
        updated.update(dayTwo)
        assertEquals(AdStage.Banner, dayTwo.progress.stage)
        assertEquals(dayTwo, AdRemovalPromotionStore(preferences, existingInstallation = true).schedule)
    }

    @Test fun updatingMidProgressionKeepsTheRollingDailyLimit() {
        val day = 86_400_000L
        val first = 1_700_000_000_000L
        val store = AdRemovalPromotionStore(preferences)
        repeat(3) { store.update(store.schedule.enterVisit(first + it * day, hasEntries = true)) }
        val shown = first + 2 * day + 30_000
        store.update(store.schedule.copy(progress = store.schedule.progress.shown(shown)))

        val updated = AdRemovalPromotionStore(preferences, existingInstallation = true)
        val next = updated.schedule.enterVisit(first + 3 * day).progress
        assertEquals(AdStage.OnceDaily, next.stage)
        assertFalse(next.canLoadFullscreen(shown + day - 1))
        assertTrue(next.canLoadFullscreen(shown + day))
    }

    @Test fun migrateOnceKeepingCurrentChoice() {
        assertEquals(5, AdRemovalPromotionStore(preferences).schedule.bannerVisitsLeft)
        for (old in 1..3) {
            values.clear()
            values["bannerVisitsLeft"] = old
            values["promoteBannerInVisit"] = true
            repeat(2) {
                val schedule = AdRemovalPromotionStore(preferences).schedule
                assertEquals(old + 2, schedule.bannerVisitsLeft)
                assertEquals(true, schedule.promoteBannerInVisit)
            }
            values["bannerVisitsLeft"] = 1
            assertEquals(1, AdRemovalPromotionStore(preferences).schedule.bannerVisitsLeft)
        }
    }
}
