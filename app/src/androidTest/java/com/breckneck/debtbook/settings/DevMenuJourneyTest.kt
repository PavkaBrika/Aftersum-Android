package com.breckneck.debtbook.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.edit
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.AdFormat
import com.breckneck.debtbook.core.INLINE_EXPERIMENT
import com.breckneck.debtbook.core.InlineAdExperiment
import com.breckneck.debtbook.core.InlineAdMode
import com.breckneck.debtbook.core.inlineAdMode
import com.breckneck.debtbook.core.InterstitialPolicy
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.finance.main.FINANCE_FEED_INTERVAL
import com.breckneck.debtbook.finance.main.LAST_FINANCE_ENTRY_DIRECTION
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.deptbook.domain.backup.FirstEntryHistory
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.Human
import kotlinx.coroutines.runBlocking
import java.io.File
import java.math.BigDecimal
import java.util.Date
import java.util.concurrent.TimeUnit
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

    @Test fun replayShowsWelcomeOnceOnLauncherAndKeepsRecords() {
        val database = AppDataBase(app)
        val dao = database.appDao()
        val personId = database.runInTransaction<Int> {
            dao.insertHuman(Human(0, "Replay fixture", BigDecimal.ZERO, "USD"))
            dao.getLastHumanId()
        }
        val preferences = app.getSharedPreferences("core.MainActivity", Context.MODE_PRIVATE)
        val previousTab = preferences.getString(MainActivity.LAST_TAB, null)
        preferences.edit().putString(MainActivity.LAST_TAB, "finances").commit()
        markIntroComplete(app)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_replay_onboarding).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_replay_onboarding_scheduled))).assertIsDisplayed()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
            }

            launchFromLauncher()
            compose.awaitRoute("OnboardingWelcome")
            assertEquals("Replay fixture", dao.getHuman(personId)?.name)
            finishMainActivity()

            launchFromLauncher()
            compose.awaitRoute("Finances")
            compose.onNodeWithTag("OnboardingWelcome").assertDoesNotExist()
            assertEquals("Replay fixture", dao.getHuman(personId)?.name)
        } finally {
            finishMainActivity()
            app.getSharedPreferences("dev_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
            preferences.edit().putString(MainActivity.LAST_TAB, previousTab).commit()
            dao.deleteHumanById(personId)
        }
    }

    @Test fun clearingRecordsResetsHintsAndKeepsCategoriesAfterConfirmation() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        val previousSections = app.onboarding.history()
        val settings = SharedPrefsSettingsStorageImpl(app)
        val currency = settings.getDefaultCurrency()
        val alternateCurrency = if (currency == "EUR") "RUB" else "EUR"
        val financeKeys = listOf(FINANCE_FEED_INTERVAL, LAST_FINANCE_ENTRY_DIRECTION, "finance_currency")
        val preferences = settings.sharedPreferences
        val previousFinance = financeKeys.associateWith { preferences.getString(it, null) }
        val usedSections = FirstEntryHistory(finances = true, debts = true, goals = true)
        app.onboarding.mergeRestored(usedSections)
        FirstEntrySection.entries.forEach { app.onboarding.claimAddTip(it) }
        preferences.edit {
            putString(FINANCE_FEED_INTERVAL, "WEEK")
            putString(LAST_FINANCE_ENTRY_DIRECTION, FinanceCategoryState.INCOME.name)
            putString("finance_currency", alternateCurrency)
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitRoute("Finances")
                val currencyPicker = hasText(alternateCurrency) and hasClickAction()
                if (previous.financeList.isEmpty()) {
                    action(R.string.revenues).performClick()
                    await(hasText(app.getString(R.string.first_entry_income_title))).assertIsDisplayed()
                    compose.onNode(currencyPicker).assertDoesNotExist()
                } else {
                    await(currencyPicker).assertIsDisplayed()
                }
                openDevMenu()
                action(R.string.dev_report_data).performScrollTo().performClick()
                val added = hasText(app.getString(R.string.dev_report_data_added))
                val alreadyAdded = hasText(app.getString(R.string.dev_report_data_already_added))
                await(added or alreadyAdded)
                val seeded = repository.getAllAppData()
                assertTrue(seeded.debtList.isNotEmpty() && seeded.journalEntryList.isNotEmpty())
                assertTrue(seeded.financeList.isNotEmpty() && seeded.financeCategoryList.isNotEmpty())
                assertTrue(seeded.goalList.isNotEmpty() && seeded.goalDepositList.isNotEmpty())
                action(R.string.dev_clear_records).performScrollTo().performClick()
                action(R.string.cancel).performClick()
                assertEquals(seeded, repository.getAllAppData())
                assertEquals(usedSections, app.onboarding.history())
                assertEquals(alternateCurrency, settings.getFinanceCurrency())

                action(R.string.dev_clear_records).performScrollTo().performClick()
                action(R.string.delete).performClick()
                await(hasText(app.getString(R.string.dev_clear_records_done))).assertIsDisplayed()
                assertEquals(seeded.copy(
                    humanList = emptyList(), debtList = emptyList(), journalEntryList = emptyList(),
                    financeList = emptyList(), goalList = emptyList(), goalDepositList = emptyList(),
                ), repository.getAllAppData())
                assertEquals(FirstEntryHistory(), app.onboarding.history())
                assertEquals(currency, settings.getDefaultCurrency())
                assertEquals(currency, settings.getFinanceCurrency())
                assertTrue(!preferences.contains(LAST_FINANCE_ENTRY_DIRECTION))
                assertTrue(!preferences.contains(FINANCE_FEED_INTERVAL))

                activityBack()
                compose.awaitRoute("Settings")
                for ((tab, route, hint) in listOf(
                    Triple(R.string.finances, "Finances", R.string.first_entry_expense_title),
                    Triple(R.string.debts, "Debts", R.string.first_entry_debt_title),
                    Triple(R.string.goals, "Goals", R.string.first_entry_goal_title),
                )) {
                    action(tab).performClick()
                    compose.awaitRoute(route)
                    await(hasText(app.getString(hint))).assertIsDisplayed()
                    await(hasText(app.getString(R.string.first_entry_add_tip))).assertIsDisplayed()
                }
            }
        } finally {
            repository.replaceAllAppData(previous)
            app.onboarding.mergeRestored(previousSections)
            preferences.edit {
                previousFinance.forEach { (key, value) -> putString(key, value) }
            }
        }
    }

    @Test fun reportDataAddsScrollableSectionsWithoutDuplicatingOrReplacingRecords() {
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
            markIntroComplete(app)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_report_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_report_data_added))).performScrollTo().assertIsDisplayed()

                val seeded = repository.getAllAppData()
                val people = seeded.humanList - existing.humanList.toSet()
                val categories = seeded.financeCategoryList - existing.financeCategoryList.toSet()
                val goals = seeded.goalList - existing.goalList.toSet()
                assertTrue(seeded.humanList.containsAll(existing.humanList))
                assertTrue(seeded.financeCategoryList.containsAll(existing.financeCategoryList))
                assertTrue(seeded.financeList.containsAll(existing.financeList))
                assertEquals(132, people.size)
                assertEquals(3_600, seeded.debtList.size - existing.debtList.size)
                assertEquals(960, seeded.journalEntryList.size - existing.journalEntryList.size)
                val journals = people.filter { it.cardMode == CardMode.JOURNAL }
                assertEquals(12, journals.size)
                for (journal in journals) {
                    assertEquals(80, seeded.journalEntryList.count { it.humanId == journal.id })
                }
                val debts = seeded.debtList.groupBy { it.idHuman }
                for (person in people.filter { it.cardMode == CardMode.DEBTS }) {
                    val rows = debts.getValue(person.id)
                    val history = PersonDebtHistory.from(rows)
                    assertEquals(person.sumDebt, rows.sumOf { it.sum })
                    assertTrue(history.openLoans.size >= 15)
                    assertTrue(history.settledLoans.size >= 5)
                    assertTrue(history.openLoans.any { it.repayments.isNotEmpty() })
                }
                val transactions = seeded.financeList - existing.financeList.toSet()
                assertEquals(12_000, transactions.size)
                assertEquals(1_000, transactions.map { it.calendarDay }.distinct().size)
                assertEquals(3, transactions.map { it.currency }.distinct().size)
                val byCategory = transactions.groupBy { it.financeCategoryId }
                for (direction in FinanceCategoryState.entries) {
                    val group = categories.filter { it.state == direction }
                    assertEquals(100, group.size)
                    assertEquals(100, group.map { it.name }.distinct().size)
                    assertEquals(12, group.count { category ->
                        byCategory.getValue(category.id).count { it.calendarDay == today } == 12
                    })
                    for (category in group) {
                        assertTrue(!category.archived)
                        val history = byCategory.getValue(category.id)
                        assertEquals(if (direction == FinanceCategoryState.EXPENSE) 80 else 40, history.size)
                        assertTrue(history.any { it.calendarDay == today })
                    }
                }
                assertEquals(40, goals.size)
                assertEquals(8, goals.count { it.savedSum >= it.sum })
                assertEquals(3_200, seeded.goalDepositList.size - existing.goalDepositList.size)
                for (goal in goals) {
                    val history = seeded.goalDepositList.filter { it.goalId == goal.id }
                    assertEquals(80, history.size)
                    assertTrue(history.any { it.sum.signum() < 0 })
                    assertEquals(goal.savedSum, history.sumOf { it.sum })
                }
                seeded.validateJournal()

                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_report_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_report_data_already_added))).assertExists()
                assertEquals(seeded, repository.getAllAppData())

                activityBack()
                compose.awaitRoute("Settings")
                action(R.string.debts).performClick()
                compose.awaitRoute("Debts")
                val person = people.single { it.name.startsWith("REPORT · 8 · ") }
                await(hasTestTag("peopleList")).performScrollToNode(hasText(person.name))
                await(hasText(person.name) and hasClickAction()).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("DebtPerson")
                scrollThroughHistory(hasTestTag("personHistory"), 19)
                await(hasTestTag("personHistory")).performScrollToIndex(0)
                await(hasTestTag("settledDebtsTab")).performClick()
                scrollThroughHistory(hasTestTag("personHistory"), 15)
                backToDebts()

                val journal = journals.last()
                await(hasTestTag("peopleList")).performScrollToNode(hasText(journal.name))
                await(hasText(journal.name) and hasClickAction()).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("DebtPerson")
                scrollThroughHistory(hasTestTag("cardJournal"), 19)
                backToDebts()

                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                val verticalList = hasScrollToIndexAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
                for (direction in listOf(FinanceCategoryState.EXPENSE, FinanceCategoryState.INCOME)) {
                    val tab = if (direction == FinanceCategoryState.EXPENSE) R.string.expenses else R.string.revenues
                    action(tab).performClick()
                    await(hasText(app.getString(tab)) and isSelected()).assertIsDisplayed()
                    val category = categories.single { it.state == direction && it.name.startsWith("REPORT · 8 · ") }
                    action(R.string.finance_analytics).performClick()
                    compose.awaitRoute("FinanceAnalytics")
                    await(hasText(app.getString(R.string.finance_category_shares)))
                    captureFinanceScroll("finance-ring-${direction.name}")
                    await(hasTestTag("financeCategories-${direction.name}")).performScrollToNode(hasText(category.name))
                    await(hasText(category.name) and hasClickAction()).assertIsDisplayed()
                        .performSemanticsAction(SemanticsActions.OnClick)
                    compose.awaitRoute("FinanceHistory")
                    scrollThroughHistory(verticalList, 12)
                    activityBack()
                    compose.awaitRoute("FinanceAnalytics")
                    activityBack()
                    compose.awaitRoute("Finances")
                }

                action(R.string.goals).performClick()
                compose.awaitRoute("Goals")
                val goal = goals.single { it.name.startsWith("REPORT · 8 · ") }
                await(verticalList).performScrollToNode(hasText(goal.name))
                await(hasText(goal.name) and hasClickAction()).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("GoalDetails")
                scrollThroughHistory(verticalList, 24)
            }
        } finally {
            repository.replaceAllAppData(previous)
        }
    }

    @Test fun financeRowsScrollBehindBothPinnedControls() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        markIntroComplete(app)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openDevMenu()
                action(R.string.dev_report_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_report_data_added)) or
                    hasText(app.getString(R.string.dev_report_data_already_added)))
                activityBack()
                compose.awaitRoute("Settings")
                action(R.string.debts).performClick()
                compose.awaitRoute("Debts")
                val debtTop = scrollBalanceUnderStatusBar("debtBalance")
                action(R.string.finances).performClick()
                compose.awaitRoute("Finances")
                action(R.string.finance_all).performClick()
                val feed = await(hasTestTag("financeFeed-ALL"))
                val sample = hasText(app.getString(R.string.dev_report_data_note)) and hasClickAction()
                compose.waitUntil(10_000) { compose.onAllNodes(sample).fetchSemanticsNodes().isNotEmpty() }
                val financeTop = scrollBalanceUnderStatusBar("financeBalance")
                assertEquals(debtTop, financeTop, 2f)
                // Start above the bottom navigation and fling through the pinned controls.
                repeat(2) {
                    feed.performTouchInput { swipeUp(startY = height * .70f, endY = height * .15f) }
                }
                val date = hasContentDescription(app.getString(R.string.finance_previous))
                val tabs = hasText(app.getString(R.string.finance_all)) and isSelected()
                val rows = compose.onAllNodes(sample).fetchSemanticsNodes().map { it.boundsInRoot }
                for (control in listOf(date, tabs)) {
                    val bounds = await(control).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("No row behind $bounds in $rows", rows.any { it.overlaps(bounds) })
                }
                captureFinanceScroll("finance-under-header")
                action(R.string.expenses).performTouchInput { click() }
                await(hasText(app.getString(R.string.expenses)) and isSelected()).assertIsDisplayed()
                await(date).performTouchInput { click() }
                await(hasContentDescription(app.getString(R.string.finance_current_period))).performTouchInput { click() }
                await(hasTestTag("financeFeed-EXPENSE")).performTouchInput {
                    swipeDown(startY = height * .35f, endY = height * .85f)
                }
                action(R.string.finance_analytics).assertIsDisplayed()
            }
        } finally {
            repository.replaceAllAppData(previous)
        }
    }

    private fun scrollBalanceUnderStatusBar(balanceTag: String): Float {
        val balance = await(hasTestTag(balanceTag)).assertIsDisplayed()
        val before = balance.fetchSemanticsNode().boundsInRoot
        val distance = before.top + before.height * .4f
        balance.performTouchInput {
            down(Offset(center.x, height * .85f))
            moveBy(Offset(0f, -distance), delayMillis = 300)
            // Stop the drag here so that a fling cannot carry the card off screen.
            moveBy(Offset.Zero, delayMillis = 200)
            up()
        }
        val after = balance.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Expected a partially scrolled card: $before -> $after", after.bottom < before.height)
        assertEquals("The card must reach the window edge", 0f, after.top, 1f)
        captureFinanceScroll(balanceTag)
        return before.top
    }

    private fun captureFinanceScroll(name: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(400, 4000)
        val image = automation.takeScreenshot()
        try {
            File(app.getExternalFilesDir(null), "$name.png").outputStream().use { output ->
                image.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
        } finally {
            image.recycle()
        }
    }

    @Test fun reportDataExtendsHistoriesCreatedByTheEarlierLoader() {
        val repository = AppDataRepositoryImpl(app)
        val previous = repository.getAllAppData()
        val dao = AppDataBase(app).appDao()
        try {
            val today = LedgerDate.today()
            val firstDay = LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(today) - TimeUnit.DAYS.toMillis(20))
            val created = requireNotNull(LedgerDate.localDate(firstDay))
            val settings = SharedPrefsSettingsStorageImpl(app)
            val default = settings.getDefaultCurrency()
            val finance = settings.getFinanceCurrency() ?: default
            dao.insertHuman(Human(0, "E2E · 8 · Loan", BigDecimal.TEN, default, openingAdjustment = BigDecimal.ZERO))
            val personId = dao.getLastHumanId()
            dao.insertDebt(Debt(0, BigDecimal.TEN, personId, "Original sample", today, recordedAsLoan = true))
            val oldDebt = dao.getAllDebtsById(personId).single()
            val categoryId = dao.insertFinanceCategory(
                FinanceCategoryData(0, "E2E · 8 · Expense", FinanceCategoryStateData.EXPENSE, "#FFCCBC", 0x1F6D2),
            ).toInt()
            dao.insertFinance(FinanceData(0, BigDecimal.TEN, Date(), "Original sample", categoryId, finance, today))
            val initial = GoalData(0, "E2E · 8 · Goal", BigDecimal("5000"), BigDecimal("600"), default,
                photoPath = null, creationDate = created, goalDate = null, openingAdjustment = BigDecimal.ZERO)
            dao.createGoal(initial)
            val goalId = dao.getAllGoals().single { it.name == initial.name }.id
            markIntroComplete(app)

            ActivityScenario.launch(MainActivity::class.java).use {
                openDevMenu()
                action(R.string.dev_report_data).performScrollTo().performClick()
                await(hasText(app.getString(R.string.dev_report_data_added))).assertExists()
                val updated = repository.getAllAppData()
                assertTrue(dao.getAllDebtsById(personId).contains(oldDebt))
                assertTrue(dao.getAllDebtsById(personId).size >= 21)
                assertEquals(80, updated.financeList.count { it.financeCategoryId == categoryId })
                assertTrue(updated.goalDepositList.count { it.goalId == goalId } >= 80)
                assertEquals(initial.savedSum, requireNotNull(dao.getGoal(goalId)).savedSum)
                assertEquals(132, updated.humanList.count { it.name.startsWith("REPORT · ") || it.name.startsWith("E2E · ") })
                assertEquals(200, updated.financeCategoryList.count { it.name.startsWith("REPORT · ") || it.name.startsWith("E2E · ") })
                assertEquals(40, updated.goalList.count { it.name.startsWith("REPORT · ") || it.name.startsWith("E2E · ") })
            }
        } finally {
            repository.replaceAllAppData(previous)
        }
    }

    private fun scrollThroughHistory(matcher: SemanticsMatcher, index: Int) {
        val list = await(matcher)
        val axisRange = SemanticsProperties.VerticalScrollAxisRange
        compose.waitUntil(10_000) {
            (list.fetchSemanticsNode().config.getOrNull(axisRange)?.maxValue?.invoke() ?: 0f) > 0f
        }
        list.performScrollToIndex(index)
        assertTrue(list.fetchSemanticsNode().config[axisRange].value() > 0f)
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

    @Test fun inlinePreviewSurvivesRecreationAndKeepsTheExperimentAssignment() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val original = app.inlineAdMode
        val prefs = app.getSharedPreferences("inline_ad_experiment", Context.MODE_PRIVATE)
        val assignment = prefs.getString(INLINE_EXPERIMENT, null)
        val testAds = app.testAdsEnabled.value
        val maxStage = app.debugMaxAdStage.value
        fun format() = runBlocking { InlineAdExperiment.assign(app) }
        try {
            instrumentation.runOnMainSync { app.setTestAdsEnabled(false) }
            app.inlineAdMode = InlineAdMode.Experiment
            prefs.edit(commit = true) { remove(INLINE_EXPERIMENT) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                action(R.string.dev_inline_auto).performScrollTo().assertIsSelected()
                action(R.string.dev_inline_banner).performClick()
                action(R.string.dev_inline_banner).assertIsSelected().performClick()
                assertEquals(AdFormat.InlineBanner, format())
                assertTrue(!prefs.contains(INLINE_EXPERIMENT))
                prefs.edit(commit = true) { putString(INLINE_EXPERIMENT, "banner") }
                action(R.string.dev_inline_native).performClick()
                action(R.string.dev_inline_native).assertIsSelected()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_inline_native).performScrollTo().assertIsSelected()
                assertEquals(AdFormat.InlineNative, format())
                assertEquals("banner", prefs.getString(INLINE_EXPERIMENT, null))
                action(R.string.dev_inline_auto).performClick()
                action(R.string.dev_inline_auto).assertIsSelected()
                assertEquals(AdFormat.InlineBanner, format())
                assertEquals(false, app.testAdsEnabled.value)
                assertEquals(maxStage, app.debugMaxAdStage.value)
            }
        } finally {
            app.inlineAdMode = original
            prefs.edit(commit = true) { putString(INLINE_EXPERIMENT, assignment) }
            instrumentation.runOnMainSync { app.setTestAdsEnabled(testAds) }
        }
    }

    @Test fun maxAdStagePreviewSurvivesRecreationWithoutChangingTheCohort() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previous = app.debugMaxAdStage.value
        val prefs = app.getSharedPreferences("ad_removal_promotions", Context.MODE_PRIVATE)
        instrumentation.runOnMainSync { app.setDebugMaxAdStage(false) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openDevMenu()
                val existing = prefs.getBoolean("preProgression", false)
                val days = prefs.getInt("adActiveDays", 0)
                action(R.string.dev_max_ad_stage).performScrollTo().assertIsOff().performClick()
                action(R.string.dev_max_ad_stage).assertIsOn()
                scenario.recreate()
                compose.awaitRoute("DevMenu")
                action(R.string.dev_max_ad_stage).performScrollTo().assertIsOn().performClick()
                action(R.string.dev_max_ad_stage).assertIsOff()
                assertEquals(existing, prefs.getBoolean("preProgression", false))
                assertEquals(days, prefs.getInt("adActiveDays", 0))
            }
        } finally {
            instrumentation.runOnMainSync { app.setDebugMaxAdStage(previous) }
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
                action(R.string.finance_analytics).performClick()
                compose.awaitRoute("FinanceAnalytics")
                val expense = hasText(categoryName) and hasClickAction() and
                    !hasText(app.getString(R.string.finance_category_shares))
                await(hasTestTag("financeCategories-EXPENSE")).performScrollToNode(expense)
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

    private fun launchFromLauncher() {
        val intent = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun finishMainActivity() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().forEach { it.finish() }
        }
        instrumentation.waitForIdleSync()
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
