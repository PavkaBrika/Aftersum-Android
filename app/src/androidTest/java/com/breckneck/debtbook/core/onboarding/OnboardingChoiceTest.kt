package com.breckneck.debtbook.core.onboarding

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.deptbook.domain.model.AppDataLists
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import repository.AppDataRepositoryImpl

/** The fixture replaces ledger contents while this test runs on a disposable test installation. */
class OnboardingChoiceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val repository = AppDataRepositoryImpl(context)
    private lateinit var previousBook: AppDataLists

    @Before fun prepareFreshLedger() {
        previousBook = repository.getAllAppData()
        repository.replaceAllAppData(previousBook.copy(
            humanList = emptyList(), debtList = emptyList(), financeList = emptyList(),
            goalList = emptyList(), goalDepositList = emptyList(), journalEntryList = emptyList(),
        ))
        resetFirstRun(context)
    }

    @After fun restoreLedger() {
        finishMain()
        repository.replaceAllAppData(previousBook)
    }

    @Test fun cancellingEveryFormAndRestartingStillShowsTheChoice() {
        launch()
        for ((label, route) in listOf(
            R.string.finance_add_expense to "FinanceForm",
            R.string.finance_add_income to "FinanceForm",
            R.string.first_entry_add_debt to "DebtForm",
            R.string.goal_create to "GoalForm",
        )) {
            action(label).performScrollTo().performClick()
            compose.awaitRoute(route)
            pressBack()
            compose.awaitRoute("OnboardingChoice")
        }
        finishMain()
        launch()
        compose.awaitRoute("OnboardingChoice")
    }

    @Test fun restoredFormStillReturnsToChoiceWithTheToolbar() {
        launch()
        action(R.string.first_entry_add_debt).performScrollTo().performClick()
        compose.awaitRoute("DebtForm")
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().single().recreate()
        }
        instrumentation.waitForIdleSync()
        compose.awaitRoute("DebtForm")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("OnboardingChoice")
    }

    @Test fun skippingRemovesTheChoiceAndKeepsTheFinanceHint() {
        launch()
        action(R.string.first_entry_skip).performClick()
        compose.awaitRoute("Finances")
        action(R.string.first_entry_expense_title).assertExists()
        compose.onNodeWithTag("OnboardingChoice").assertDoesNotExist()
        finishMain()
        launch()
        compose.awaitRoute("Finances")
        action(R.string.first_entry_expense_title).assertExists()
    }

    private fun action(@StringRes label: Int) = compose.onNodeWithText(context.getString(label))

    private fun launch() {
        val intent = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun finishMain() {
        instrumentation.runOnMainSync {
            Stage.values().flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
                .filterIsInstance<MainActivity>().distinct().forEach { it.finish() }
        }
        instrumentation.waitForIdleSync()
    }
}
