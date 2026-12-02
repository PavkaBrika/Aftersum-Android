package com.breckneck.debtbook.settings

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import database.AppDataBase
import entity.Human
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import repository.AppDataRepositoryImpl

class DevMenuJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun demoDataReplacesRecordsAfterConfirmationAndReplaysBothTips() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        val dao = AppDataBase(app).appDao()
        val oldPerson = "Before Dev menu"
        dao.insertHuman(Human(id = 0, name = oldPerson, sumDebt = BigDecimal.ZERO, currency = "USD"))
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openDevMenu()
                action(R.string.dev_demo_data).performClick()
                action(R.string.cancel).performClick()
                assertEquals(1, dao.getAllHuman().count { it.name == oldPerson })

                action(R.string.dev_demo_data).performClick()
                action(R.string.dev_replace_confirm).performClick()
                await(hasText(app.getString(R.string.dev_demo_data_replaced))).assertIsDisplayed()
                assertEquals(0, dao.getAllHuman().count { it.name == oldPerson })
                assertEquals(2, dao.getAllHuman().map { it.currency }.distinct().size)

                replayAndDismissNotice()
                await(hasText(app.getString(R.string.debt_upgrade_currency_hint))).assertIsDisplayed()
                action(R.string.dev_demo_store).performClick()
                compose.awaitRoute("DebtPerson")
                await(hasText(app.getString(R.string.debt_upgrade_history_hint))).assertIsDisplayed()
                action(R.string.debt_upgrade_open_journal).performClick()
                await(hasText(app.getString(R.string.dev_demo_order), substring = true)).performScrollTo().assertIsDisplayed()
                backToDebts()

                closeHint(R.string.debt_upgrade_close_currency_hint)
                openDevMenu()
                replayAndDismissNotice()
                await(hasText(app.getString(R.string.debt_upgrade_currency_hint))).assertIsDisplayed()
                action(R.string.dev_demo_store).performClick()
                compose.awaitRoute("DebtPerson")
                await(hasText(app.getString(R.string.debt_upgrade_history_hint))).assertIsDisplayed()
                closeHint(R.string.debt_upgrade_close_history_hint)
                backToDebts()
                closeHint(R.string.debt_upgrade_close_currency_hint)
            }
        } finally {
            repository.replaceAllAppData(previous)
        }
    }

    @Test fun testAdsSwitchChangesImmediatelyAndSurvivesRecreation() {
        val previous = app.testAdsEnabled.value
        InstrumentationRegistry.getInstrumentation().runOnMainSync { app.setTestAdsEnabled(false) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_test_ads).assertIsOff().performClick()
                action(R.string.dev_test_ads).assertIsOn()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_test_ads).assertIsOn().performClick()
                action(R.string.dev_test_ads).assertIsOff()
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { app.setTestAdsEnabled(previous) }
        }
    }

    private fun openDevMenu() {
        action(R.string.settings).performClick()
        compose.awaitRoute("Settings")
        action(R.string.dev_menu).performScrollTo().performClick()
        compose.awaitRoute("DevMenu")
    }

    private fun replayAndDismissNotice() {
        action(R.string.dev_replay_upgrade).performClick()
        compose.awaitRoute("Debts")
        await(hasText(app.getString(R.string.debt_upgrade_title))).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.debt_upgrade_currency_notice)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.debt_upgrade_history_notice)).assertIsDisplayed()
        await(hasText(app.getString(R.string.debt_upgrade_got_it)) and hasClickAction() and isEnabled()).performClick()
    }

    private fun backToDebts() {
        await(hasContentDescription(app.getString(R.string.back))).performClick()
        compose.awaitRoute("Debts")
    }

    private fun closeHint(label: Int) = await(hasContentDescription(app.getString(label))).performClick()

    private fun action(label: Int) = await(hasText(app.getString(label)) and hasClickAction())

    private fun await(matcher: SemanticsMatcher) = compose.onNode(matcher).also {
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
    }
}
