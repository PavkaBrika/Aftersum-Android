package com.breckneck.debtbook.core.onboarding

import android.content.Context
import android.view.KeyEvent
import android.view.Window
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.navigation.OnboardingChoice
import com.breckneck.debtbook.core.navigation.OnboardingWelcome
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.hideKeyboardBeforeBack
import com.breckneck.debtbook.settings.edgeSwipe
import com.breckneck.debtbook.settings.requirePredictiveGestures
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import repository.AppDataRepositoryImpl

/** The fixture replaces ledger contents while this test runs on a disposable test installation. */
class OnboardingChoiceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = AppDataRepositoryImpl(context)
    private val app = context as App
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private lateinit var previousBook: AppDataLists
    private lateinit var previousAnalytics: EntryAnalytics

    @Before fun prepareFreshLedger() {
        previousAnalytics = app.entryAnalytics
        app.entryAnalytics = EntryAnalytics(enabled = true) { name, parameters -> events.add(name to parameters) }
        previousBook = repository.getAllAppData()
        repository.replaceAllAppData(previousBook.copy(
            humanList = emptyList(), debtList = emptyList(), financeList = emptyList(),
            goalList = emptyList(), goalDepositList = emptyList(), journalEntryList = emptyList(),
        ))
        resetFirstRun(context)
    }

    @After fun restoreLedger() {
        finishLauncherActivities()
        app.entryAnalytics = previousAnalytics
        repository.replaceAllAppData(previousBook)
    }

    @Test fun touchOpensEachFormAndReturnsWithoutFocusBeforeRelaunch() {
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        action(R.string.first_entry_welcome).assertIsDisplayed()
        action(R.string.first_entry_welcome_description).assertIsDisplayed()
        compose.startFirstEntry(context)
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("OnboardingChoicePanel")))
            .assertCountEquals(6) // Back, four first actions, and Skip.
        for ((label, route) in listOf(
            R.string.finance_add_expense to "FinanceForm",
            R.string.finance_add_income to "FinanceForm",
            R.string.first_entry_add_debt to "DebtForm",
            R.string.goal_create to "GoalForm",
        )) {
            compose.onboardingAction(context, label).performScrollTo().performTouchInput { click() }
            compose.awaitRoute(route)
            pressBack()
            compose.awaitFirstEntryChoice(context)
            compose.onboardingAction(context, label).assertIsNotFocused()
        }
        compose.runOnIdle {
            assertEquals(
                listOf("onboarding_shown" to emptyMap<String, String>()) + listOf("expense", "income", "debt", "goal").map {
                    "onboarding_action_selected" to mapOf("action" to it)
                },
                events,
            )
        }
        finishLauncherActivities()
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        compose.onboardingAction(context, R.string.first_entry_start).assertIsDisplayed()
        compose.onNodeWithTag("OnboardingChoicePanel").assertDoesNotExist()
        compose.startFirstEntry(context)
        compose.onboardingAction(context, R.string.first_entry_skip).performScrollTo().performClick()
        compose.awaitRoute("Finances")
        compose.runOnIdle {
            assertEquals(listOf(
                "onboarding_shown" to emptyMap(),
                "onboarding_action_selected" to mapOf("action" to "skip"),
                "screen_shown" to mapOf("screen" to "finances"),
            ), events.takeLast(3))
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun amountFillMatchesTheDirectionInEachFirstEntryForm() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        val amount = compose.onNode(hasText(context.getString(R.string.sum)) and hasSetTextAction())
        val outgoingFill = listOf(Color(0xFFF6ECE8), Color(0xFF333234))
        val incomingFill = listOf(Color(0xFFDBEDCD), Color(0xFF314E39))
        fun assertFill(expected: List<Color>) {
            val pixels = amount.captureToImage().toPixelMap()
            // Sample the fill below the editor and currency control.
            val fill = pixels[pixels.width / 2, pixels.height - 5]
            assertTrue("Expected amount fill $expected, got $fill", fill in expected)
        }

        compose.onboardingAction(context, R.string.finance_add_expense).performScrollTo().performClick()
        compose.awaitRoute("FinanceForm")
        assertFill(outgoingFill)
        pressBack()
        compose.awaitFirstEntryChoice(context)

        compose.onboardingAction(context, R.string.finance_add_income).performScrollTo().performClick()
        compose.awaitRoute("FinanceForm")
        assertFill(incomingFill)
        pressBack()
        compose.awaitFirstEntryChoice(context)

        compose.onboardingAction(context, R.string.first_entry_add_debt).performScrollTo().performClick()
        compose.awaitRoute("DebtForm")
        assertFill(incomingFill)
        compose.onNodeWithTag("directionNegative").performClick()
        assertFill(outgoingFill)
    }

    @Test fun keyboardOpensTheFormAndBackRestoresFocusToItsRow() {
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        val row = compose.onboardingAction(context, R.string.finance_add_expense)
        row.activateWithKeyboard()
        compose.awaitRoute("FinanceForm")
        pressBack()
        compose.awaitFirstEntryChoice(context)
        row.assertIsFocused()
    }

    @Test fun predictiveBackLowersTheFormAndCanCancelOrReturnToChoice() {
        requirePredictiveGestures(context)
        assumeTrue(context.screenAnimationsEnabled())
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        val row = compose.onboardingAction(context, R.string.finance_add_expense)
        row.performScrollTo().performTouchInput { click() }
        compose.awaitRoute("FinanceForm")
        val form = compose.onNodeWithTag("FinanceForm")
        // The first system swipe would otherwise be consumed by the amount keyboard.
        lateinit var window: Window
        onResumedLauncherActivity { window = it.window }
        compose.hideKeyboardBeforeBack(window)
        val openBounds = form.getUnclippedBoundsInRoot()
        val instrumentation = InstrumentationRegistry.getInstrumentation()

        instrumentation.edgeSwipe(cancel = true) {
            val previewBounds = form.getUnclippedBoundsInRoot()
            assertEquals(openBounds.left, previewBounds.left)
            assertTrue(previewBounds.top > openBounds.top + 1.dp)
        }
        compose.awaitRoute("FinanceForm")
        assertEquals(openBounds, form.getUnclippedBoundsInRoot())

        instrumentation.edgeSwipe(cancel = false) {
            assertTrue(form.getUnclippedBoundsInRoot().top > openBounds.top + 1.dp)
        }
        compose.awaitFirstEntryChoice(context)
        row.assertIsNotFocused()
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
        compose.onboardingAction(context, R.string.first_entry_add_debt).assertIsNotFocused()
        compose.runOnIdle {
            assertEquals(listOf(
                "onboarding_shown" to emptyMap(),
                "onboarding_action_selected" to mapOf("action" to "debt"),
            ), events)
        }
    }

    @Test fun touchReturnsToWelcomeWithoutFocusAfterRecreation() {
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        val start = compose.onboardingAction(context, R.string.first_entry_start)
        val restore = compose.onboardingAction(context, R.string.first_entry_restore)
        start.performTouchInput { click() }
        compose.awaitFirstEntryChoice(context)
        compose.recreateLauncherActivity()
        compose.awaitFirstEntryChoice(context)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performTouchInput { click() }
        start.assertIsNotFocused()

        restore.performScrollTo().performTouchInput { click() }
        compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
        compose.recreateLauncherActivity()
        compose.awaitRoute("OnboardingWelcome")
        compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
        pressBack()
        restore.assertIsNotFocused()
        action(R.string.first_entry_file).assertDoesNotExist()
    }

    @Test fun keyboardReturnsFocusToTheWelcomeAction() {
        context.launchFromFirstRunLauncher()
        compose.awaitRoute("OnboardingWelcome")
        val start = compose.onboardingAction(context, R.string.first_entry_start)
        start.activateWithKeyboard()
        compose.awaitFirstEntryChoice(context)
        pressBack()
        start.assertIsFocused()

        val restore = compose.onboardingAction(context, R.string.first_entry_restore)
        restore.activateWithKeyboard()
        compose.onboardingAction(context, R.string.first_entry_file).assertIsDisplayed()
        pressBack()
        restore.assertIsFocused()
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

    private fun SemanticsNodeInteraction.activateWithKeyboard() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        repeat(6) {
            if (fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) != true) {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            }
        }
        assertIsFocused()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
    }

    private fun action(@StringRes label: Int) = compose.onNodeWithText(context.getString(label))

}
