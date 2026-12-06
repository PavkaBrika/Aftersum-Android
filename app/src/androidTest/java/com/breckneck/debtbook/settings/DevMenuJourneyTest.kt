package com.breckneck.debtbook.settings

import android.content.Context
import androidx.core.content.edit
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.InterstitialPolicy
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import entity.FinanceData
import entity.Human
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import repository.AppDataRepositoryImpl
import sharedprefs.SharedPrefsSettingsStorageImpl
import util.FinanceCategoryStateData

class DevMenuJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun edgeToEdgeDataAddsScrollableSectionsWithoutDuplicatingOrReplacingRecords() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        val dao = AppDataBase(app).appDao()
        try {
            dao.insertHuman(Human(0, "Existing person", BigDecimal.ZERO, "USD"))
            val categoryId = dao.insertFinanceCategory(FinanceCategoryData(
                0, "Existing expense category", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
            )).toInt()
            val today = LedgerDate.today()
            dao.insertFinance(FinanceData(0, BigDecimal.TEN, Date(), "Existing transaction", categoryId, "USD", today))
            val existing = repository.getAllAppData()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_edge_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_edge_data_added))).performScrollTo().assertIsDisplayed()

                val seeded = repository.getAllAppData()
                val people = seeded.humanList - existing.humanList.toSet()
                val categories = seeded.financeCategoryList - existing.financeCategoryList.toSet()
                val goals = seeded.goalList - existing.goalList.toSet()
                assertTrue(seeded.humanList.containsAll(existing.humanList))
                assertTrue(seeded.financeCategoryList.containsAll(existing.financeCategoryList))
                assertTrue(seeded.financeList.containsAll(existing.financeList))
                assertEquals(17, people.size)
                assertEquals(12, goals.size)
                assertEquals(3, goals.count { it.savedSum >= it.sum })
                val journal = people.single { it.cardMode == CardMode.JOURNAL }
                assertEquals(21, seeded.journalEntryList.count { it.humanId == journal.id })
                assertTrue(seeded.debtList.count { it.repaymentOfId != null } >= 3)
                for (direction in FinanceCategoryState.entries) {
                    val categoryIds = categories.filter { it.state == direction }.map { it.id }.toSet()
                    val entries = seeded.financeList.filter { it.financeCategoryId in categoryIds }
                    assertEquals(12, entries.count { it.calendarDay == today })
                    assertTrue(entries.groupingBy { it.financeCategoryId }.eachCount().values.any { it >= 20 })
                }
                val goalWithHistory = goals.single { goal -> seeded.goalDepositList.count { it.goalId == goal.id } >= 20 }
                assertEquals(goalWithHistory.savedSum, seeded.goalDepositList
                    .filter { it.goalId == goalWithHistory.id }.sumOf { it.sum })
                seeded.validateJournal()

                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_edge_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_edge_data_already_added))).assertExists()
                assertEquals(seeded, repository.getAllAppData())

                activityBack()
                compose.awaitRoute("Settings")
                action(R.string.debts).performClick()
                compose.awaitRoute("Debts")
                await(hasTestTag("peopleList")).performScrollToNode(hasText(journal.name))
                await(hasText(journal.name) and hasClickAction()).assertIsDisplayed().performClick()
                compose.awaitRoute("DebtPerson")
                backToDebts()

                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                val expenses = categories.first { it.state == FinanceCategoryState.EXPENSE }
                val verticalList = hasScrollToIndexAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
                await(verticalList).performScrollToNode(hasText(expenses.name))
                await(hasText(expenses.name) and hasClickAction()).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("FinanceHistory")
                activityBack()
                compose.awaitRoute("Finances")

                action(R.string.goals).performClick()
                compose.awaitRoute("Goals")
                await(verticalList).performScrollToNode(hasText(goalWithHistory.name))
                await(hasText(goalWithHistory.name) and hasClickAction()).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("GoalDetails")
            }
        } finally {
            repository.replaceAllAppData(previous)
        }
    }

    @Test fun demoDataReplacesRecordsAfterConfirmationAndReplaysBothTips() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        val dao = AppDataBase(app).appDao()
        val oldPerson = "Before Dev menu"
        dao.insertHuman(Human(id = 0, name = oldPerson, sumDebt = BigDecimal.ZERO, currency = "USD"))
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openDevMenu()
                action(R.string.dev_demo_data).performScrollTo().performClick()
                action(R.string.cancel).performClick()
                assertEquals(1, dao.getAllHuman().count { it.name == oldPerson })

                action(R.string.dev_demo_data).performScrollTo().performClick()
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

    @Test fun paywallPreviewsWorkWithTestAdsOff() {
        val previousTestAds = app.testAdsEnabled.value
        val previousBanner = app.debugAdRemovalBannerEnabled.value
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            app.setTestAdsEnabled(false)
            app.setDebugAdRemovalBannerEnabled(false)
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                compose.onNodeWithText(app.getString(R.string.dev_ads_section)).assertIsDisplayed()
                compose.onNodeWithText(app.getString(R.string.dev_ads_banner_status)).assertExists()
                compose.onNodeWithText(app.getString(R.string.dev_ads_autopaywall_status)).assertExists()
                compose.onNodeWithText(app.getString(R.string.dev_purchases_section)).assertExists()
                compose.onNodeWithText(app.getString(R.string.dev_other_section)).assertExists()
                action(R.string.dev_show_paywall).performClick()
                compose.awaitRoute("RemoveAdsPaywall")
                closePaywall()

                action(R.string.dev_ad_removal_banner).assertIsOff().performClick()
                action(R.string.dev_ad_removal_banner).assertIsOn()
                await(hasText(app.getString(R.string.dev_ads_banner_preview_status))).assertExists()
                action(R.string.remove_ads_promo_details).assertIsDisplayed()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_ad_removal_banner).assertIsOn()
                action(R.string.remove_ads_promo_details).performClick()
                compose.awaitRoute("RemoveAdsPaywall")
                closePaywall()

                action(R.string.dev_ad_removal_banner).performClick()
                action(R.string.dev_ad_removal_banner).assertIsOff()
                compose.onNodeWithText(app.getString(R.string.remove_ads_promo_details)).assertDoesNotExist()
                action(R.string.dev_test_ads).assertIsOff()
            }
        } finally {
            instrumentation.runOnMainSync {
                app.setDebugAdRemovalBannerEnabled(previousBanner)
                app.setTestAdsEnabled(previousTestAds)
            }
        }
    }

    @Test fun interstitialPaywallUsesTheActionThresholdEvenWithTestAdsOff() {
        val previousTestAds = app.testAdsEnabled.value
        val previousPreview = app.debugInterstitialPaywallEnabled.value
        val progress = app.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)
        val previousCount = progress.all["action_count"] as? Int
        val previousLegacyCount = progress.all["saved_records"] as? Int
        val promotions = app.getSharedPreferences("ad_removal_promotions", Context.MODE_PRIVATE)
        val previousAutomaticShow = promotions.getLong("lastAutomaticPaywallAt", 0L)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            app.setTestAdsEnabled(false)
            app.setDebugInterstitialPaywallEnabled(false)
            progress.edit { putInt("action_count", 0) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_interstitial_paywall).performScrollTo().assertIsOff().performClick()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_interstitial_paywall).performScrollTo().assertIsOn()
                progress.edit { putInt("action_count", InterstitialPolicy.ACTIONS_REQUIRED - 2) }
                activityBack()
                compose.awaitRoute("Settings")
                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                assertEquals(InterstitialPolicy.ACTIONS_REQUIRED - 1, progress.getInt("action_count", 0))

                action(R.string.goals).performClick()
                compose.awaitRoute("RemoveAdsPaywall")
                compose.waitUntil(5_000) { progress.getInt("action_count", -1) == 0 }
                assertEquals(previousAutomaticShow, promotions.getLong("lastAutomaticPaywallAt", 0L))
                closePaywall("Goals")

                openDevMenu()
                action(R.string.dev_interstitial_paywall).performScrollTo().performClick()
                action(R.string.dev_interstitial_paywall).assertIsOff()
                progress.edit { putInt("action_count", InterstitialPolicy.ACTIONS_REQUIRED - 1) }
                activityBack()
                compose.awaitRoute("Settings")
                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                assertEquals(InterstitialPolicy.ACTIONS_REQUIRED, progress.getInt("action_count", 0))
            }
        } finally {
            instrumentation.runOnMainSync {
                app.setDebugInterstitialPaywallEnabled(previousPreview)
                app.setTestAdsEnabled(previousTestAds)
                progress.edit {
                    if (previousCount == null) remove("action_count") else putInt("action_count", previousCount)
                    if (previousLegacyCount == null) remove("saved_records") else putInt("saved_records", previousLegacyCount)
                }
            }
        }
    }

    @Test fun interstitialPaywallOpensOnDetailsAndWaitsThroughDebtEntry() {
        val dao = AppDataBase(app).appDao()
        val settings = SharedPrefsSettingsStorageImpl(app)
        val person = "Interstitial debt card"
        val categoryName = "Interstitial expense category"
        dao.insertHuman(Human(0, person, BigDecimal.TEN, settings.getDefaultCurrency()))
        val category = FinanceCategoryData(0, categoryName, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA)
        val categoryId = dao.insertFinanceCategory(category).toInt()
        val currency = settings.getFinanceCurrency() ?: settings.getDefaultCurrency()
        dao.insertFinance(FinanceData(0, BigDecimal.TEN, Date(), null, categoryId, currency, LedgerDate.today()))

        val previousTestAds = app.testAdsEnabled.value
        val previousPreview = app.debugInterstitialPaywallEnabled.value
        val progress = app.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)
        val previousCount = progress.all["action_count"] as? Int
        val previousLegacyCount = progress.all["saved_records"] as? Int
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            app.setTestAdsEnabled(false)
            app.setDebugInterstitialPaywallEnabled(true)
            progress.edit { putInt("action_count", 0) }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                action(R.string.debts).performClick()
                compose.awaitRoute("Debts")
                progress.edit { putInt("action_count", InterstitialPolicy.ACTIONS_REQUIRED - 1) }
                await(hasTestTag("addHumanButton")).performClick()
                compose.awaitRoute("DebtForm")
                assertEquals(InterstitialPolicy.ACTIONS_REQUIRED, progress.getInt("action_count", 0))
                backToDebts()

                await(hasText(person) and hasClickAction()).performClick()
                compose.awaitRoute("RemoveAdsPaywall")
                compose.waitUntil(5_000) { progress.getInt("action_count", -1) == 0 }
                closePaywall("DebtPerson")
                backToDebts()

                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                val expense = hasText(categoryName) and hasClickAction()
                val summary = hasScrollToIndexAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
                await(summary).performScrollToNode(expense)
                progress.edit { putInt("action_count", InterstitialPolicy.ACTIONS_REQUIRED - 1) }
                await(expense).assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("RemoveAdsPaywall")
                compose.waitUntil(5_000) { progress.getInt("action_count", -1) == 0 }
                closePaywall("FinanceHistory")
            }
        } finally {
            dao.getAllHuman().filter { it.name == person }.forEach(dao::deleteHuman)
            dao.deleteFinanceCategory(category.copy(id = categoryId))
            instrumentation.runOnMainSync {
                app.setDebugInterstitialPaywallEnabled(previousPreview)
                app.setTestAdsEnabled(previousTestAds)
                progress.edit {
                    if (previousCount == null) remove("action_count") else putInt("action_count", previousCount)
                    if (previousLegacyCount == null) remove("saved_records") else putInt("saved_records", previousLegacyCount)
                }
            }
        }
    }

    private fun activityBack() = await(hasContentDescription(app.getString(R.string.back))).performClick()

    private fun closePaywall(destination: String = "DevMenu") {
        await(hasContentDescription(app.getString(R.string.remove_ads_promo_close))).performClick()
        compose.awaitRoute(destination)
    }

    private fun openDevMenu() {
        action(R.string.settings).performClick()
        compose.awaitRoute("Settings")
        action(R.string.dev_menu).performScrollTo().performClick()
        compose.awaitRoute("DevMenu")
    }

    private fun replayAndDismissNotice() {
        action(R.string.dev_replay_upgrade).performScrollTo().performClick()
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
