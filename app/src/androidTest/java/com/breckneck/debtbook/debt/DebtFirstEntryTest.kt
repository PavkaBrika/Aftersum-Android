package com.breckneck.debtbook.debt

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.settings.synchronization.BackupTransfer
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import java.io.File
import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import repository.AppDataRepositoryImpl

/** These scenarios reset book data and are intended for a dedicated emulator. */
class DebtFirstEntryTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = AppDataRepositoryImpl(context)
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val original = repository.getAllAppData()
    private val previousPin = preferences.getBoolean("pin_code_is_enabled", false)
    private val previousAds = preferences.getBoolean("ads_disabled", false)
    private val previousCurrency = preferences.getString("default_currency", null)

    @Before fun resetBook() {
        repository.replaceAllAppData(original.copy(
            humanList = emptyList(), debtList = emptyList(), journalEntryList = emptyList(), financeList = emptyList(),
            goalList = emptyList(), goalDepositList = emptyList(),
        ))
        resetFirstRun(context)
        preferences.edit().putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
            .putString("default_currency", "RUB").commit()
    }

    @After fun restoreBook() {
        repository.replaceAllAppData(original)
        preferences.edit().putBoolean("ads_disabled", previousAds).putBoolean("pin_code_is_enabled", previousPin)
            .putString("default_currency", previousCurrency).commit()
    }

    @Test fun firstDebtOpensItsActualCardAndCompletesOnlyTheDebtHint() {
        launch().use {
            choose(R.string.first_entry_add_debt)
            compose.awaitRoute("DebtForm")
            compose.awaitTag("directionNegative").performClick()
            saveDebt("Nikita onboarding", "2000")
            recreateLauncherActivity()
            compose.awaitRoute("DebtPerson")
            val person = repository.getAllAppData().humanList.single()
            val debt = repository.getAllAppData().debtList.single()
            assertEquals(person.id, debt.idHuman)
            assertEquals(-2000, debt.sum.intValueExact())
            assertEquals("RUB", person.currency)
            assertEquals(LedgerDate.today(), debt.date)
            compose.onNodeWithText(person.name).assertIsDisplayed()
            compose.onNode(
                hasText(context.getString(R.string.show_negative), substring = true) and
                    hasAnyAncestor(hasTestTag("personBalanceCard")),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            val repayTag = "repay-${debt.id}"
            compose.awaitTag("personHistory").performScrollToNode(hasTestTag(repayTag))
            compose.onNodeWithTag(repayTag).assertIsDisplayed()
            pressBack()
            compose.awaitRoute("Debts")
            awaitText(R.string.first_entry_add_tip)
            compose.onNodeWithText(person.name).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.first_entry_debt_title)).assertDoesNotExist()

            compose.awaitTag("bottomTab-finances").performClick()
            compose.awaitRoute("Finances")
            val financeHint = hasText(context.getString(R.string.first_entry_expense_title)) or
                hasText(context.getString(R.string.first_entry_income_title))
            compose.waitUntil(8_000) { compose.onNode(financeHint).isDisplayed() }
            compose.awaitTag("bottomTab-goals").performClick()
            compose.awaitRoute("Goals")
            awaitText(R.string.first_entry_goal_title)
            compose.awaitTag("addGoalButton").performClick()
            compose.awaitRoute("GoalForm")
            pressBack()
            compose.awaitRoute("Goals")
            awaitText(R.string.first_entry_goal_title)
        }
    }

    @Test fun sampleRepaymentsResetAndNeverAppearInTheBookOrItsBackup() {
        launch().use {
            openExample()
            assertExampleBalance(2000)
            screenshot("example-before")
            openExampleRepayment()
            val input = compose.awaitTag("repaymentAmountInput")
            input.assertTextContains("500")
            awaitText(R.string.repayment_partial_hint)
            input.performTextReplacement("0")
            compose.awaitTag("repaymentSaveButton").performClick()
            awaitText(R.string.repayment_invalid)
            input.performTextReplacement("2100")
            compose.awaitTag("repaymentSaveButton").performClick()
            val available = MoneyDisplay.formatExact(BigDecimal(2000), "RUB")
            compose.onNodeWithText(context.getString(R.string.repayment_over, available, "RUB")).assertExists()
            compose.onNodeWithContentDescription(context.getString(R.string.cancel)).performClick()
            awaitExampleSheetClosed()
            assertExampleBalance(2000)
            openExampleRepayment()
            input.assertTextContains("500")
            screenshot("example-sheet")
            compose.awaitTag("repaymentSaveButton").performClick()
            awaitExampleSheetClosed()
            assertExampleBalance(1500)
            screenshot("example-after")
            val repayment = hasText(context.getString(R.string.repayment_received)) and hasAnyAncestor(hasTestTag("record-2"))
            compose.awaitTag("debtExampleList").performScrollToNode(hasTestTag("record-2"))
            compose.onNode(repayment, useUnmergedTree = true).assertIsDisplayed()
            assertNoRealDebt()
            recreateLauncherActivity()
            compose.awaitRoute("OnboardingExample")
            assertExampleBalance(1500)
            pressBack()
            openExample()
            assertExampleBalance(2000)
            openExampleRepayment()
            input.performTextReplacement("750")
            compose.awaitTag("repaymentSaveButton").performClick()
            awaitExampleSheetClosed()
            assertExampleBalance(1250)
            openExampleRepayment()
            compose.awaitTag("repaymentFullButton").performScrollTo().performClick()
            compose.awaitTag("repaymentSaveButton").performClick()
            awaitExampleSheetClosed()
            assertExampleBalance(0)
            compose.awaitTag("debtExampleList").performScrollToNode(hasText(context.getString(R.string.debt_example_create_own)))
            compose.onNodeWithText(context.getString(R.string.debt_example_create_own)).performClick()
            compose.awaitRoute("DebtForm")
            assertEmptyDraft()
            pressBack()
            compose.awaitRoute("OnboardingChoice")
            openExample()
            compose.awaitTag("debtExampleList").performScrollToNode(hasText(context.getString(R.string.debt_example_create_own)))
            compose.onNodeWithText(context.getString(R.string.debt_example_create_own)).performClick()
            compose.awaitRoute("DebtForm")
            assertEmptyDraft()
            saveDebt("Elena onboarding", "77")
            val backup = backupBook()
            assertEquals("Elena onboarding", backup.humanList.single().name)
            assertEquals(77, backup.debtList.single().sum.intValueExact())
            assertTrue(backup.debtList.none { it.repaymentOfId != null })
            pressBack()
            compose.awaitRoute("Debts")
            compose.onNodeWithText(context.getString(R.string.debt_example_name)).assertDoesNotExist()
        }
    }

    private fun launch(): ActivityScenario<MainActivity> {
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ActivityScenario.launch(intent)
    }

    private fun recreateLauncherActivity() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        lateinit var previous: MainActivity
        instrumentation.runOnMainSync {
            previous = monitor.getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().single()
            previous.recreate()
        }
        compose.waitUntil(10_000) {
            var recreated = false
            instrumentation.runOnMainSync {
                recreated = monitor.getActivitiesInStage(Stage.RESUMED).any { it is MainActivity && it !== previous }
            }
            recreated
        }
    }

    private fun choose(label: Int) {
        compose.awaitRoute("OnboardingChoice", timeoutMillis = 30_000)
        compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
    }

    private fun openExample() {
        choose(R.string.first_entry_example)
        compose.awaitRoute("OnboardingExample")
    }

    private fun openExampleRepayment() {
        compose.awaitTag("debtExampleList").performScrollToNode(hasTestTag("repay-1"))
        compose.onNodeWithTag("repay-1").performClick()
        compose.awaitTag("repaymentAmountInput").assertIsDisplayed()
    }

    private fun awaitExampleSheetClosed() {
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("repaymentSaveButton").fetchSemanticsNodes().isEmpty() }
    }

    private fun assertExampleBalance(amount: Int) {
        compose.awaitTag("debtExampleList").performScrollToNode(hasTestTag("personBalanceCard"))
        val money = hasText(BigDecimal(amount).financeMoney("RUB")) and hasAnyAncestor(hasTestTag("personBalanceCard"))
        compose.waitUntil(8_000) { compose.onNode(money, useUnmergedTree = true).isDisplayed() }
    }

    private fun assertEmptyDraft() {
        for (tag in listOf("debtSumEditText", "humanNameEditText")) {
            val draft = compose.awaitTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            assertEquals("", draft)
        }
    }

    private fun saveDebt(name: String, amount: String) {
        compose.awaitTag("debtSumEditText").performTextReplacement(amount)
        compose.awaitTag("humanNameEditText").performScrollTo().performTextReplacement(name)
        val save = checkNotNull(compose.awaitTag("setFinanceButton")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            save()
            save()
        }
        compose.awaitRoute("DebtPerson")
    }

    private fun assertNoRealDebt() {
        val book = repository.getAllAppData()
        assertTrue(book.humanList.isEmpty())
        assertTrue(book.debtList.isEmpty())
        assertTrue(backupBook().debtList.isEmpty())
        assertFalse((context.applicationContext as App).onboarding.history().debts)
    }

    private fun backupBook() = runBlocking {
        val transfer = BackupTransfer(repository::getAllAppData, repository::replaceAllAppData)
        var snapshot = ""
        transfer.upload { snapshot = it }
        transfer.preview(snapshot).data
    }

    private fun awaitText(label: Int) {
        compose.waitUntil(8_000) { compose.onNodeWithText(context.getString(label)).isDisplayed() }
    }

    private fun screenshot(label: String) {
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "onboarding-debt-$label.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
    }
}
