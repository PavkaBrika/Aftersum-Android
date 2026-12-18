package com.breckneck.debtbook.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.settings.main.AppTheme
import com.breckneck.debtbook.settings.main.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsAdRemovalTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun ownershipReplacesOfferWithManagementRowWithoutReopeningSettings() {
        val purchased = mutableStateOf(false)
        var openings = 0
        var ratings = 0
        compose.setContent {
            DebtBookTheme {
                SettingsScreen(
                    onReminders = {},
                    hostInsets = PaddingValues(),
                    defaultCurrency = "USD",
                    theme = AppTheme.SYSTEM,
                    pinEnabled = false,
                    adRemovalPurchased = purchased.value,
                    onBackup = {},
                    onRate = { ratings++ },
                    onAppSecurity = {},
                    onDefaultCurrency = {},
                    onAppearance = {},
                    onRemoveAds = { openings++ },
                    onSubscription = {},
                    devMenuRow = null,
                    onExternal = {},
                )
            }
        }
        val offer = action(R.string.remove_ads)
        val manage = action(R.string.remove_ads_manage)
        offer.assertIsDisplayed()
        val cardWidth = offer.fetchSemanticsNode().boundsInRoot.width
        manage.assertDoesNotExist()

        compose.runOnIdle { purchased.value = true }
        offer.assertDoesNotExist()
        manage.assertTextContains(context.getString(R.string.remove_ads_owned))
            .performScrollTo().assertIsDisplayed()
        assertEquals(cardWidth, manage.fetchSemanticsNode().boundsInRoot.width)
        manage.performTouchInput { click(Offset(2f, centerY)) }
        compose.runOnIdle { assertEquals(1, openings) }

        compose.onNodeWithText(context.getString(R.string.app_version)).performScrollTo()
        val rate = action(R.string.rate_app).performScrollTo().assertIsDisplayed()
        assertEquals(cardWidth, rate.fetchSemanticsNode().boundsInRoot.width)
        rate.performTouchInput { click(Offset(width - 2f, centerY)) }
        compose.runOnIdle { assertEquals(1, ratings) }

        compose.runOnIdle { purchased.value = false }
        manage.assertDoesNotExist()
        offer.performScrollTo().assertIsDisplayed()
    }

    private fun action(@StringRes label: Int) =
        compose.onNode(hasText(context.getString(label)) and hasClickAction())
}
