package com.breckneck.debtbook.core.onboarding

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.navigation.OnboardingChoice
import com.breckneck.debtbook.core.navigation.OnboardingWelcome
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.awaitFirstEntryChoice
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import com.breckneck.debtbook.testing.onboardingAction
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.debtbook.testing.startFirstEntry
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
        finishLauncherActivities()
        repository.replaceAllAppData(previousBook)
    }

    @Test fun cancellingEveryFormReturnsToChoiceAndRelaunchStartsAtWelcome() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("OnboardingChoicePanel")))
            .assertCountEquals(6) // Back, four first actions, and Skip.
        for ((label, route) in listOf(
            R.string.finance_add_expense to "FinanceForm",
            R.string.finance_add_income to "FinanceForm",
            R.string.first_entry_add_debt to "DebtForm",
            R.string.goal_create to "GoalForm",
        )) {
            compose.onboardingAction(context, label).performScrollTo().performClick()
            compose.awaitRoute(route)
            pressBack()
            compose.awaitFirstEntryChoice(context)
            compose.onboardingAction(context, label).assertIsFocused()
        }
        finishLauncherActivities()
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        compose.onboardingAction(context, R.string.first_entry_start).assertIsDisplayed()
        compose.onNodeWithTag("OnboardingChoicePanel").assertDoesNotExist()
    }

    @Test fun restoredFormStillReturnsToChoiceWithTheToolbar() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        val row = compose.onboardingAction(context, R.string.first_entry_add_debt).performScrollTo()
        val chooseDebt = checkNotNull(row.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            chooseDebt()
            chooseDebt()
        }
        compose.awaitRoute("DebtForm")
        compose.recreateLauncherActivity()
        compose.awaitRoute("DebtForm")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitFirstEntryChoice(context)
        compose.onboardingAction(context, R.string.first_entry_add_debt).assertIsFocused()
    }

    @Test fun choiceAndRestoreReturnToWelcomeWithFocusAfterRecreation() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        compose.recreateLauncherActivity()
        compose.awaitFirstEntryChoice(context)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.onboardingAction(context, R.string.first_entry_start).assertIsFocused()

        compose.onboardingAction(context, R.string.first_entry_restore).performScrollTo().performClick()
        compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
        compose.recreateLauncherActivity()
        compose.awaitRoute("OnboardingWelcome")
        compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
        pressBack()
        compose.onboardingAction(context, R.string.first_entry_restore).assertIsFocused()
        action(R.string.first_entry_file).assertDoesNotExist()
    }

    @Test fun aRestoredLegacyRootStillReturnsToChoiceAndCanComplete() {
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        onResumedLauncherActivity { activity ->
            requireNotNull(activity.navController).navigate(OnboardingChoice) {
                popUpTo<OnboardingWelcome> { inclusive = true }
            }
        }
        compose.awaitRoute("OnboardingChoice")
        compose.onboardingAction(context, R.string.first_entry_add_debt).performScrollTo().performClick()
        compose.awaitRoute("DebtForm")
        compose.recreateLauncherActivity()
        compose.awaitRoute("DebtForm")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("OnboardingChoice")
        compose.onboardingAction(context, R.string.first_entry_skip).performScrollTo().performClick()
        compose.awaitRoute("Finances")
        compose.onNodeWithTag("OnboardingChoice").assertDoesNotExist()
    }

    @Test fun skippingRemovesTheChoiceAndKeepsTheFinanceHint() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        compose.onboardingAction(context, R.string.first_entry_skip).performScrollTo().performClick()
        compose.awaitRoute("Finances")
        action(R.string.first_entry_expense_title).assertExists()
        compose.onNodeWithTag("OnboardingWelcome").assertDoesNotExist()
        finishLauncherActivities()
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("Finances")
        action(R.string.first_entry_expense_title).assertExists()
    }

    private fun action(@StringRes label: Int) = compose.onNodeWithText(context.getString(label))

}
