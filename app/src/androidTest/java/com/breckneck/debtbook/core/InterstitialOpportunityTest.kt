package com.breckneck.debtbook.core

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.navigation.MainTab
import com.breckneck.debtbook.core.navigation.selectTab
import com.breckneck.debtbook.core.ui.awaitRoute
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InterstitialOpportunityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun navigationSupersedesASavedSheetWithoutConsumingTheThreshold() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ads = app.testAdsEnabled.value
        val preview = app.debugInterstitialPaywallEnabled.value
        val counter = app.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)
        val count = counter.all["action_count"] as? Int
        val promotions = app.getSharedPreferences("ad_removal_promotions", Context.MODE_PRIVATE)
        val previous = promotions.all
        try {
            instrumentation.runOnMainSync {
                app.setTestAdsEnabled(false)
                app.setDebugInterstitialPaywallEnabled(false)
            }
            counter.edit { putInt("action_count", InterstitialPolicy.ACTIONS_REQUIRED) }
            // An upgraded installation has already shown two ads under the previous policy.
            val now = System.currentTimeMillis()
            promotions.edit {
                putBoolean("preProgression", true)
                putLong("lastShowAt", now)
                putLong("previousShowAt", now - 4 * 3_600_000L)
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.awaitRoute("Finances")
                scenario.onActivity { activity ->
                    val nav = checkNotNull(activity.navController)
                    val entry = checkNotNull(nav.currentBackStackEntry)
                    // Exercise the normal path, then disable demo ads in the same main-thread
                    // turn, before the asynchronous network support check can start a load.
                    app.setTestAdsEnabled(true)
                    try {
                        var awaitingSheet = false
                        activity.onRecordSaved(entry) {
                            awaitingSheet = true
                            try {
                                awaitCancellation()
                            } finally {
                                awaitingSheet = false
                            }
                        }
                        assertTrue(awaitingSheet)
                        assertFalse(activity.fullscreenReserved)

                        assertTrue(nav.selectTab(MainTab.SETTINGS))
                        activity.onUserNavigation(checkNotNull(nav.currentBackStackEntry))
                        assertFalse(awaitingSheet)
                        assertTrue(activity.fullscreenReserved)
                    } finally {
                        app.setTestAdsEnabled(false)
                    }
                }
                compose.awaitRoute("Settings")
                scenario.onActivity { activity ->
                    assertFalse(activity.fullscreenReserved)
                    assertEquals(InterstitialPolicy.ACTIONS_REQUIRED, activity.interstitialActions.actionCount)
                }
            }
        } finally {
            counter.edit { if (count == null) remove("action_count") else putInt("action_count", count) }
            promotions.edit {
                clear()
                previous.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is Long -> putLong(key, value)
                        is Int -> putInt(key, value)
                    }
                }
            }
            instrumentation.runOnMainSync {
                app.setDebugInterstitialPaywallEnabled(preview)
                app.setTestAdsEnabled(ads)
            }
        }
    }
}
