package com.breckneck.debtbook.debt

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.onboardingAction
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.debtbook.testing.startFirstEntry
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.After
import org.junit.Assert.assertEquals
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
            compose.startFirstEntry(context)
            compose.onboardingAction(context, R.string.first_entry_add_debt).performScrollTo().performClick()
            compose.awaitRoute("DebtForm")
            compose.awaitTag("directionNegative").performClick()
            saveDebt("Nikita onboarding", "2000")
            compose.recreateLauncherActivity()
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

    private fun launch(): ActivityScenario<MainActivity> {
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return ActivityScenario.launch(intent)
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

    private fun awaitText(label: Int) {
        compose.waitUntil(8_000) { compose.onNodeWithText(context.getString(label)).isDisplayed() }
    }

}
