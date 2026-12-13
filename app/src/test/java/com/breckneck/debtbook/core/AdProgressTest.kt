package com.breckneck.debtbook.core

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        whenever(preferences.getInt(any(), any())).doAnswer { values[it.getArgument<String>(0)] as? Int ?: it.getArgument(1) }
        whenever(preferences.getBoolean(any(), any())).doAnswer { values[it.getArgument<String>(0)] as? Boolean ?: it.getArgument(1) }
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
