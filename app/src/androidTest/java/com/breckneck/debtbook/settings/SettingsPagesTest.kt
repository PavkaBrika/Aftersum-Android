package com.breckneck.debtbook.settings

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.components.currencyLabel
import com.breckneck.debtbook.core.ui.theme.darkPalette
import com.breckneck.debtbook.core.ui.theme.lightPalette
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import util.DeviceCurrency

class SettingsPagesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val currencyKey = "default_currency"
    private val themeKey = "app_theme"
    private val pinKey = "pin_code_is_enabled"
    private val ratingKey = "debts_quantity_for_app_rate_dialog_show"
    private lateinit var originalPrefs: Map<String, *>
    private var originalNightMode = AppCompatDelegate.MODE_NIGHT_UNSPECIFIED

    @Before fun prepareSettings() {
        originalPrefs = prefs.all
        originalNightMode = AppCompatDelegate.getDefaultNightMode()
        prefs.edit().putString(currencyKey, "ANG").putString(themeKey, "Light")
            .putBoolean(pinKey, false).putInt(ratingKey, Int.MAX_VALUE).commit()
    }

    @After fun restoreSettings() {
        val edit = prefs.edit()
        for (key in listOf(currencyKey, themeKey, pinKey, ratingKey)) {
            when (val value = originalPrefs[key]) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                else -> edit.remove(key)
            }
        }
        edit.commit()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppCompatDelegate.setDefaultNightMode(originalNightMode)
        }
    }

    @Test fun currencySearchRestoresQueryAndSavesTheSelectedCode() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openSettings()
            action(R.string.settings_currency).performClick()
            assertDestination("DefaultCurrency")
            val savedCurrency = awaitNode(hasText("🇨🇼 ANG")).assertIsSelected()
            val regionalCurrency = awaitNode(hasText(currencyLabel(DeviceCurrency.get(context))))
            assertTrue(
                regionalCurrency.fetchSemanticsNode().boundsInRoot.top <
                    savedCurrency.fetchSemanticsNode().boundsInRoot.top,
            )
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            contentDescription(R.string.search_currency).performClick()
            awaitNode(hasSetTextAction() and isFocused()).performTextInput("  vietnam  ")
            compose.onNodeWithText("🇻🇳 VND").assertIsDisplayed()
            compose.onNodeWithText("🇺🇸 USD").assertDoesNotExist()

            scenario.recreate()
            awaitNode(hasSetTextAction()).assertTextContains("  vietnam  ")
            compose.onNodeWithText("🇻🇳 VND").assertIsDisplayed()
            compose.onNodeWithContentDescription(context.getString(R.string.clear_currency_search)).performClick()
            compose.onNode(hasSetTextAction()).performTextInput("xCg")
            compose.onNodeWithText("🇨🇼 XCG").performClick()

            assertDestination("Settings")
            action(R.string.settings_currency).assertTextContains("🇨🇼 XCG")
            assertEquals("XCG", prefs.getString(currencyKey, null))

            scenario.recreate()
            action(R.string.settings_currency).performClick()
            awaitNode(hasText("🇨🇼 XCG")).assertIsSelected()
        }
    }

    @Test fun backingOutOfEmptySearchKeepsTheCurrency() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openSettings()
            action(R.string.settings_currency).performClick()
            contentDescription(R.string.search_currency).performClick()
            awaitNode(hasSetTextAction() and isFocused()).performTextInput("no-match")
            compose.onNodeWithText(context.getString(R.string.no_matching_currencies)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.default_currency)).assertDoesNotExist()
            contentDescription(R.string.clear_currency_search).performClick()
            compose.onNodeWithText(context.getString(R.string.no_matching_currencies)).assertDoesNotExist()
            contentDescription(R.string.close_currency_search).performClick()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.default_currency)).assertIsDisplayed()

            contentDescription(R.string.search_currency).performClick()
            awaitNode(hasSetTextAction() and isFocused()).performTextInput("no-match")
            contentDescription(R.string.back).performClick()
            assertDestination("Settings")
            assertEquals("ANG", prefs.getString(currencyKey, null))
        }
    }

    @Test fun appearanceAppliesSavedModesAndStaysOpenAfterChanges() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openSettings()
            action(R.string.settings_theme).performClick()
            assertDestination("Appearance")
            awaitSelectedTheme(R.string.light_theme)
            assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode())
            lateinit var original: MainActivity
            scenario.onActivity { original = it }
            assertPreview(lightPalette.mint)

            action(R.string.dark_theme).performClick()
            awaitSelectedTheme(R.string.dark_theme)
            assertDestination("Appearance")
            assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
            assertEquals("DARK", prefs.getString(themeKey, null))

            scenario.onActivity { assertSame(original, it) }
            assertPreview(darkPalette.mint)
            action(R.string.dark_theme).performClick()
            assertPreview(darkPalette.mint)
            action(R.string.light_theme).performClick()
            awaitSelectedTheme(R.string.light_theme)
            assertPreview(lightPalette.mint)

            action(R.string.system_theme).performClick()
            awaitSelectedTheme(R.string.system_theme)
            assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode())
            assertEquals("SYSTEM", prefs.getString(themeKey, null))
            pressBack()
            assertDestination("Settings")
            action(R.string.settings_theme).assertTextContains(context.getString(R.string.system_theme))
        }
    }

    @Test fun removalOfferReflectsAvailabilityAndOpensExistingPaywall() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openSettings()
            val offer = hasText(context.getString(R.string.remove_ads)) and hasClickAction()
            if (BuildConfig.PAYMENTS_URL.isEmpty()) {
                compose.onNode(offer).assertDoesNotExist()
                action(R.string.settings_theme).assertIsDisplayed()
            } else {
                compose.onNode(offer).assertIsDisplayed()
                    .assertTextContains(context.getString(R.string.remove_ads_settings_benefit))
                compose.waitUntil(timeoutMillis = 5_000) {
                    var canOffer = false
                    scenario.onActivity { canOffer = it.canOfferAdRemoval }
                    canOffer
                }
                compose.onNode(offer).performClick()
                assertDestination("RemoveAdsPaywall")
                contentDescription(R.string.remove_ads_promo_close).performClick()
                assertDestination("Settings")
            }
        }
    }

    @Test fun devMenuIsFirstAndOpensExistingDestination() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openSettings()
            val devMenu = action(R.string.dev_menu).assertIsDisplayed()
            val themeTile = action(R.string.settings_theme)
            assertTrue(devMenu.fetchSemanticsNode().boundsInRoot.bottom < themeTile.fetchSemanticsNode().boundsInRoot.top)
            if (BuildConfig.PAYMENTS_URL.isNotEmpty()) {
                val offer = action(R.string.remove_ads)
                assertTrue(devMenu.fetchSemanticsNode().boundsInRoot.bottom < offer.fetchSemanticsNode().boundsInRoot.top)
            }
            devMenu.performClick()
            assertDestination("DevMenu")
            pressBack()
            assertDestination("Settings")
        }
    }

    @Test fun versionIsInformationalAndReachableAboveTabs() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openSettings()
            val label = context.getString(R.string.app_version)
            compose.onNode(hasText(label) and hasClickAction()).assertDoesNotExist()
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(BuildConfig.VERSION_NAME).assertIsDisplayed()
        }
    }

    private fun assertPreview(background: Color) {
        compose.onNodeWithText("Velo").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(300.toBigDecimal().formatGoalMoney("USD")).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        compose.onNodeWithText(context.getString(R.string.goal_target_caption, 500.toBigDecimal().formatGoalMoney("USD")))
            .assertIsDisplayed()
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(.6f, 0f..1f))).assertIsDisplayed()
        if (Build.VERSION.SDK_INT >= 26) {
            val pixels = compose.onNodeWithTag("ThemePreview").captureToImage().toPixelMap()
            assertEquals(background, pixels[pixels.width / 2, 4])
        }
    }

    private fun openSettings() {
        action(R.string.settings).performClick()
    }

    private fun action(label: Int) = awaitNode(hasText(context.getString(label)) and hasClickAction())

    private fun contentDescription(label: Int) = awaitNode(hasContentDescription(context.getString(label)))

    private fun awaitSelectedTheme(label: Int) {
        awaitNode(hasText(context.getString(label)) and isSelected()).assertIsSelected()
    }

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
        return compose.onNode(matcher)
    }

    private fun assertDestination(destination: String) {
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.awaitRoute(destination)
    }
}
