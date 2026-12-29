package com.breckneck.debtbook.goal

import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.core.ui.routeIsVisible
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.debtbook.testing.startFirstEntry
import entity.GoalDepositData
import entity.GoalData
import java.util.Calendar
import java.util.Date
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import database.AppDataBase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

class GoalsFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private val dao get() = AppDataBase(context).appDao()
    private val prefs get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val initialName = "Bubble QA · Trip"
    private val editedName = "Bubble QA · Renamed"
    private val finalName = "Bubble QA · Details"
    private val historyName = "Путешествие по городам Японии · Bubble QA"
    private val scrollGoals = (1..7).map { "Bubble QA · Plan $it" }
    private val longGoalName = "Alexandra Montgomery Studio Polar 2027"
    private val goalNames = listOf(longGoalName, initialName, editedName, finalName, historyName) + scrollGoals
    private lateinit var oldPrefs: Map<String, *>

    @Before fun launch() {
        oldPrefs = prefs.all
        val theme = if (InstrumentationRegistry.getArguments().getString("bubbleTheme") == "dark") "DARK" else "LIGHT"
        prefs.edit().putString("app_theme", theme).putString("default_currency", "RUB")
            .putBoolean("pin_code_is_enabled", false).putBoolean("ads_disabled", true)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        cleanGoals()
        markIntroComplete(context)
        launchGoalsFromLauncher()
    }

    private fun launchGoalsFromLauncher() {
        launchFromLauncher()
        tab(R.string.goals, "Goals")
    }

    private fun launchFromLauncher() {
        val previousActivity = onMain { it }
        val launchIntent = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        compose.waitUntil(45_000) { onMain { it !== previousActivity } == true }
    }

    @After fun cleanup() {
        cleanGoals()
        val editor = prefs.edit()
        for (key in listOf("app_theme", "default_currency", "pin_code_is_enabled", "ads_disabled", "debts_quantity_for_app_rate_dialog_show")) {
            when (val value = oldPrefs[key]) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                null -> editor.remove(key)
            }
        }
        editor.commit()
    }

    @Test fun goalAndOpeningSavingsAcceptGroupedDevanagariAmounts() {
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("१२ ३४५.७८")
        textField(R.string.already_saved_sum).performTextReplacement("१\u202F२३४,५०")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        val goal = dao.getAllGoals().single { it.name == initialName }
        assertEquals(0, goal.sum.compareTo("12345.78".toBigDecimal()))
        assertEquals(0, goal.savedSum.compareTo("1234.50".toBigDecimal()))
    }

    @Test fun removingMistakenDepositRestoresSavingsWithoutAWithdrawal() {
        val name = "Kit"
        require(dao.getAllGoals().none { it.name == name })
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(name)
        textField(R.string.goal_target_amount).performTextReplacement("4000")
        textField(R.string.already_saved_sum).performTextReplacement("300")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        awaitText(R.string.goal_top_up)
        val goal = dao.getAllGoals().single { it.name == name }
        try {
            val opening = dao.getGoalDepositsByGoalId(goal.id).single()
            click(R.string.goal_top_up)
            textField(R.string.sum).performTextReplacement("425.50")
            compose.onNodeWithTag("goal_adjustment_confirm").performSemanticsAction(SemanticsActions.OnClick)
            awaitGoalContent(R.string.goal_deposit)
            assertDisplayedAmount("725.50")
            val history = dao.getGoalDepositsByGoalId(goal.id)
            val list = compose.onNode(hasScrollToIndexAction())
            val height = list.fetchSemanticsNode().boundsInRoot.height
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, height) }
            val deposit = node(R.string.goal_deposit)
            capture("deposit-before")
            deposit.assertIsDisplayed().performClick()
            awaitText(R.string.cancel)
            capture("deposit-confirm")
            click(R.string.cancel)
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            assertBalance(name, "725.50", 2)
            assertEquals(history, dao.getGoalDepositsByGoalId(goal.id))

            deposit.performClick()
            awaitText(R.string.goal_delete_deposit)
            click(R.string.goal_delete_deposit)
            compose.waitUntil(8000) {
                compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodesWithText(context.getString(R.string.goal_deposit)).fetchSemanticsNodes().isEmpty()
            }
            assertBalance(name, "300", 1)
            assertEquals(listOf(opening), dao.getGoalDepositsByGoalId(goal.id))
            assertDisplayedAmount("300")
            assertDisplayedAmount("3700")
            scrollToGoalContent(R.string.already_saved_sum).assertIsDisplayed()
            node(R.string.goal_withdrawal).assertDoesNotExist()
            scrollToGoalContent(R.string.finance_today).assertIsDisplayed()
            capture("deposit-after")
            ordinaryBack("Goals")
            awaitGoal("300".toBigDecimal().formatGoalMoney("RUB"))
            openGoal(name)
            awaitGoalContent(R.string.already_saved_sum)
            node(R.string.goal_deposit).assertDoesNotExist()
            assertDisplayedAmount("300")
            scrollToGoalContent(R.string.already_saved_sum).performTouchInput {
                click(Offset(right - 23.dp.toPx(), centerY))
            }
            awaitText(R.string.goal_delete_initial)
            capture("initial-confirm")
            click(R.string.goal_delete_initial)
            awaitGoalContent(R.string.goal_empty_history)
            assertBalance(name, "0", 0)
            assertDisplayedAmount("4000")
        } finally {
            dao.deleteGoal(goal)
        }
    }

    @Test fun goalsFromLauncherThroughCompletionAndDeletion() {
        capture("empty")
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        click(R.string.goal_create)
        node(R.string.youmustentername).performScrollTo().assertIsDisplayed()
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        textField(R.string.already_saved_sum).performTextReplacement("1000")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        ordinaryBack("Goals")
        assertBalance(initialName, "1000", 1)
        val goal = dao.getAllGoals().single { it.name == initialName }
        val openingDeposit = dao.getGoalDepositsByGoalId(goal.id).single()
        assertEquals(goal.creationDate, openingDeposit.date)
        assertEquals(0, goal.savedSum.compareTo(openingDeposit.sum))
        compose.waitUntil(10000) { !keyboardVisible() }
        val goalCard = hasTestTag("goal-card-${goal.id}")
        val topUp = hasText(context.getString(R.string.goal_top_up)) and hasClickAction()
        compose.onNode(topUp and hasAnyAncestor(goalCard)).assertIsDisplayed()
        compose.onAllNodes(hasClickAction() and hasAnyAncestor(goalCard)).assertCountEquals(2)
        node(R.string.goal_edit).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.goal_actions)).assertDoesNotExist()
        capture("active")
        openGoal(initialName)
        for (label in listOf(R.string.goal_top_up, R.string.goal_withdraw)) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(context.getString(label)) and hasAnyAncestor(hasTestTag("GoalDetails")), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(context.getString(label), 1, layouts.single().lineCount)
        }
        capture("active-details")
        scrollToGoalContent(R.string.already_saved_sum).assertIsDisplayed()
        scrollToGoalContent("1000".toBigDecimal().formatGoalMoney("RUB", showPlus = true)).assertIsDisplayed()
        ordinaryBack("Goals")

        compose.waitUntil(8000) { onMain { it.hasWindowFocus() } == true && !keyboardVisible() }
        compose.onNode(topUp).performTouchInput { click(center) }
        compose.waitUntil(8000) { node(R.string.goal_add_money).isDisplayed() }
        capture("deposit-sheet")
        textField(R.string.sum).performTextReplacement("99")
        compose.onNodeWithContentDescription(context.getString(R.string.cancel))
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8000) {
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() && onMain { it.hasWindowFocus() } == true
        }
        assertBalance(initialName, "1000", 1)
        val confirmAdjustment = compose.onNodeWithTag("goal_adjustment_confirm")
        click(R.string.goal_top_up)
        textField(R.string.sum).performClick().performTextReplacement("2500")
        confirmAdjustment.scrollIntoViewIfNeeded()
        capture("deposit-entry")
        confirmAdjustment.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8000) { dao.getAllGoals().any { it.name == initialName && it.savedSum.compareTo("3500".toBigDecimal()) == 0 } }
        openGoal(initialName)

        click(R.string.goal_withdraw)
        node(R.string.goal_withdraw_money).assertIsDisplayed()
        capture("withdraw-sheet")
        textField(R.string.sum).performTextReplacement("3501")
        confirmAdjustment.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        awaitText(R.string.goal_overdrawn)
        node(R.string.goal_overdrawn).scrollIntoViewIfNeeded()
        assertBalance(initialName, "3500", 2)
        textField(R.string.sum).performTextReplacement("300")
        confirmAdjustment.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        awaitHistory()
        assertBalance(initialName, "3200", 3)
        assertDisplayedAmount("3200")
        assertDisplayedAmount("16800")
        capture("details")

        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(finalName)
        click(R.string.goal_save)
        compose.awaitRoute("GoalDetails")
        compose.onNodeWithText(finalName).assertIsDisplayed()
        awaitHistory()
        assertBalance(finalName, "3200", 3)
        ordinaryBack("Goals")
        openGoal(finalName)

        // Scroll back to the balance actions before completing the goal.
        scrollToGoalContent(R.string.goal_top_up).performClick()
        textField(R.string.sum).performTextReplacement("16800")
        confirmAdjustment.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        awaitText(R.string.goal_reached)
        assertBalance(finalName, "20000", 4)
        compose.onAllNodesWithText(context.getString(R.string.goal_top_up)).assertCountEquals(0)
        scrollToGoalContent(R.string.goal_withdraw).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.goal_actions)).assertIsDisplayed()
        compose.waitUntil(10000) { onMain { it.hasWindowFocus() } == true && !keyboardVisible() }
        ordinaryBack("Goals")
        val total = "20000".toBigDecimal().formatGoalMoney("RUB")
        compose.onNodeWithText(context.getString(R.string.goal_balance, total)).assertIsDisplayed()
        compose.onAllNodesWithText(context.getString(R.string.goal_target_caption, total)).assertCountEquals(0)
        capture("complete")

        val deleteButton = compose.onNodeWithContentDescription(context.getString(R.string.goal_delete_named, finalName))
        deleteButton.assertIsDisplayed().performClick()
        node(R.string.goal_delete_title).assertIsDisplayed()
        click(R.string.cancel)
        openGoal(finalName)
        awaitHistory()
        chooseGoalAction(R.string.goal_delete)
        node(R.string.goal_delete_title).assertIsDisplayed()
        capture("delete-sheet")
        click(R.string.cancel)
        assertBalance(finalName, "20000", 4)
        chooseGoalAction(R.string.goal_delete)
        click(R.string.delete)
        compose.awaitRoute("Goals")
        awaitText(R.string.first_entry_goal_title)
        assertTrue(dao.getAllGoals().none { it.name == finalName })
    }

    @Test fun singleMovementDaysHaveTheirOwnHeadingsBesideMultipleMovements() {
        val calendar = Calendar.getInstance()
        val today = calendar.time
        calendar.add(Calendar.DATE, -1)
        val yesterday = calendar.time
        calendar.add(Calendar.DATE, -1)
        val opening = calendar.time
        val id = dao.insertGoal(GoalData(
            0, initialName, 1000.toBigDecimal(), 700.toBigDecimal(), "USD", null, opening, null,
            openingAdjustment = 0.toBigDecimal(),
        )).toInt()
        listOf(400 to opening, 100 to yesterday, -50 to today, 250 to today).forEachIndexed { index, (amount, date) ->
            dao.insertGoalDeposit(GoalDepositData(0, amount.toBigDecimal(), date, id, isInitial = index == 0))
        }
        launchGoalsFromLauncher()
        openGoal(initialName)
        awaitGoalContent(R.string.finance_today)
        scrollToGoalContent(R.string.finance_yesterday).assertIsDisplayed()
        val amount = 100.toBigDecimal().formatGoalMoney("USD", showPlus = true)
        val row = scrollToGoalContent(amount).fetchSemanticsNode().config
        val fullDate = LedgerDate.display(LedgerDate.fromDate(yesterday), context.regionalDateLocale())
        assertEquals(fullDate, row[SemanticsProperties.StateDescription])
        assertTrue(row[SemanticsProperties.Text].none { it.text == fullDate })
        scrollToGoalContent(R.string.already_saved_sum).assertIsDisplayed()
        capture("history-days")
    }

    @Test fun sameDayHistoryHasOneHeadingAndSeparateDatedActions() {
        val name = "Kyoto"
        require(dao.getAllGoals().none { it.name == name })
        val day = LedgerDate.today()
        val date = requireNotNull(LedgerDate.localDate(day))
        val id = dao.insertGoal(GoalData(
            0, name, 1000.toBigDecimal(), 600.toBigDecimal(), "USD", null, date, null,
            openingAdjustment = 0.toBigDecimal(),
        )).toInt()
        val goal = dao.getAllGoals().single { it.id == id }
        try {
            listOf(400, -50, 250).forEachIndexed { index, amount ->
                dao.insertGoalDeposit(GoalDepositData(0, amount.toBigDecimal(), date, id, isInitial = index == 0))
            }
            launchGoalsFromLauncher()
            openGoal(name)
            awaitGoalContent(R.string.already_saved_sum)
            capture("history-day")
            compose.onAllNodesWithText(context.getString(R.string.finance_today)).assertCountEquals(1)
            val fullDate = LedgerDate.display(day, context.regionalDateLocale())
            for ((amount, action) in listOf(
                250 to R.string.goal_delete_deposit,
                -50 to R.string.goal_delete_withdrawal,
                400 to R.string.goal_delete_initial,
            )) {
                val text = amount.toBigDecimal().formatGoalMoney("USD", showPlus = true)
                val row = scrollToGoalContent(text).assertHeightIsAtLeast(56.dp)
                val semantics = row.fetchSemanticsNode().config
                assertEquals(fullDate, semantics[SemanticsProperties.StateDescription])
                assertTrue(semantics[SemanticsProperties.Text].none { it.text == fullDate })
                row.performClick()
                awaitText(action)
                click(R.string.cancel)
                compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            }
            assertBalance(name, "600", 3)
        } finally {
            dao.deleteGoal(goal)
        }
    }

    @Test fun longSignedHistoryAmountsStayOnOneLineAfterWithdrawalAndReopening() {
        prefs.edit().putString("default_currency", "USD").commit()
        val locale = checkNotNull(ConfigurationCompat.getLocales(context.resources.configuration)[0])
        val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(longGoalName)
        textField(R.string.goal_target_amount).performTextReplacement("12345678901234${separator}56")
        textField(R.string.already_saved_sum).performTextReplacement("12345678901234${separator}55")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        scrollToGoalContent(R.string.goal_withdraw).performClick()
        textField(R.string.sum).performTextReplacement("12345678901234${separator}54")
        compose.onNodeWithTag("goal_adjustment_confirm").performSemanticsAction(SemanticsActions.OnClick)
        awaitGoalContent(R.string.goal_withdrawal)
        assertBalance(longGoalName, "0.01", 2)

        val amounts = listOf("-12345678901234.54", "12345678901234.55").map {
            it.toBigDecimal().formatGoalMoney("USD", showPlus = true)
        }
        val layouts = mutableListOf<TextLayoutResult>()
        repeat(2) { visit ->
            if (visit == 1) {
                ordinaryBack("Goals")
                openGoal(longGoalName)
            }
            for (amount in amounts) {
                scrollToGoalContent(amount).assertIsDisplayed()
                compose.onNodeWithText(amount, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            }
            capture("long-history-$visit")
        }
        assertEquals(4, layouts.size)
        assertEquals(listOf(1, 1, 1, 1), layouts.map { it.lineCount })
        assertTrue(layouts.none { it.hasVisualOverflow })
    }

    @Test fun changingToYenKeepsFractionalSavingsInDollars() {
        prefs.edit().putString("default_currency", "USD").commit()
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("10")
        textField(R.string.already_saved_sum).performTextReplacement("0.49")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        val goalId = dao.getAllGoals().single { it.name == initialName }.id
        repeat(2) { index ->
            click(R.string.goal_top_up)
            textField(R.string.sum).performTextReplacement("0.49")
            compose.onNodeWithTag("goal_adjustment_confirm").performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(8000) {
                dao.getGoalDepositsByGoalId(goalId).size == index + 2 &&
                    compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()
            }
        }
        assertBalance(initialName, "1.47", 3)
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        awaitGoal("USD")
        selectGoalCurrency("USD", "JPY", R.string.jpy, editingGoal = true)
        awaitGoal("JPY")
        val error = context.getString(R.string.goal_currency_precision, "JPY")
        awaitGoal(error)
        node(R.string.goal_currency_warning).assertIsDisplayed()
        compose.onNodeWithText(error).assertIsDisplayed()
        node(R.string.goal_save).assertIsNotEnabled()
        capture("goal-currency-warning")
        assertEquals("USD", dao.getAllGoals().single { it.name == initialName }.currency)
        assertBalance(initialName, "1.47", 3)

        selectGoalCurrency("JPY", "USD", R.string.usd, editingGoal = true)
        awaitGoal("USD")
        node(R.string.goal_currency_warning).assertDoesNotExist()
        node(R.string.goal_save).assertIsEnabled().performClick()
        compose.awaitRoute("GoalDetails")
        assertBalance(initialName, "1.47", 3)
    }

    @Test fun editingGoalKeepsSavingsAndHistory() {
        prefs.edit().putString("default_currency", "USD").commit()
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        awaitText(R.string.goal_target_amount)
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("500")
        textField(R.string.already_saved_sum).performTextReplacement("100")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        assertBalance(initialName, "100", 1)

        val goal = dao.getAllGoals().single { it.name == initialName }
        assertEquals("USD", goal.currency)
        val deadline = "2099-12-31"
        dao.updateGoalDetails(goal.copy(goalDay = deadline, goalDate = LedgerDate.localDate(deadline)))
        launchGoalsFromLauncher()
        openGoal(initialName)
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")

        awaitGoal(initialName)
        compose.onNode(hasAnyAncestor(hasTestTag("GoalForm")) and hasText(context.getString(R.string.already_saved_sum)))
            .assertDoesNotExist()
        dao.addGoalDeposit(GoalDepositData(0, "60".toBigDecimal(), Date(), goal.id))
        textField(R.string.name).performTextReplacement(finalName)
        compose.onNodeWithContentDescription(context.getString(R.string.goal_clear_date)).performScrollTo().performClick()
        click(R.string.goal_save)
        compose.awaitRoute("GoalDetails")
        awaitGoal(finalName)
        assertBalance(finalName, "160", 2)
        assertNull(checkNotNull(dao.getGoal(goal.id)).goalDay)

        ordinaryBack("Goals")
        leaveMainScreen()
        launchGoalsFromLauncher()
        openGoal(finalName)
        awaitGoalContent(R.string.goal_deposit)
        scrollToGoalContent("60".toBigDecimal().formatGoalMoney("USD", showPlus = true)).assertIsDisplayed()
        awaitGoalContent(R.string.already_saved_sum)
        scrollToGoalContent("100".toBigDecimal().formatGoalMoney("USD", showPlus = true)).assertIsDisplayed()
        compose.onAllNodesWithText(context.getString(R.string.already_saved_sum)).assertCountEquals(1)
        node(R.string.goal_opening_adjustment).assertDoesNotExist()
    }

    @Test fun showsSignedOpeningAdjustmentsWithStoredDepositDates() {
        val created = Date(1727740800000)
        val deposited = Date(1728000000000)
        val cases = listOf(
            Triple(historyName, "80.25", "19.75"),
            Triple(editedName, "-5.125", "6.125"),
            Triple(finalName, "0", "12.5"),
        )
        for ((name, adjustment, deposit) in cases) {
            val opening = adjustment.toBigDecimal()
            val contribution = deposit.toBigDecimal()
            val id = dao.insertGoal(GoalData(
                0, name, "500".toBigDecimal(), opening + contribution, "USD", null, created, null,
                openingAdjustment = opening,
            )).toInt()
            dao.insertGoalDeposit(GoalDepositData(0, contribution, deposited, id))
        }

        launchGoalsFromLauncher()
        for ((name, adjustment, deposit) in cases) {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))
            compose.onNode(hasText(name) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
            compose.awaitRoute("GoalDetails")
            awaitGoalContent(R.string.goal_deposit)
            scrollToGoalContent(LedgerDate.display(LedgerDate.fromDate(deposited), context.regionalDateLocale())).assertIsDisplayed()
            scrollToGoalContent(deposit.toBigDecimal().formatGoalMoney("USD", showPlus = true, exact = true)).assertIsDisplayed()
            val opening = adjustment.toBigDecimal()
            if (opening.signum() == 0) {
                node(R.string.goal_opening_adjustment).assertDoesNotExist()
            } else {
                scrollToGoalContent(R.string.goal_opening_adjustment).assertIsDisplayed()
                scrollToGoalContent(opening.formatGoalMoney("USD", showPlus = true, exact = true)).assertIsDisplayed()
            }
            node(R.string.already_saved_sum).assertDoesNotExist()
            ordinaryBack("Goals")
        }
    }

    @Test fun goalsCreatedWithZeroOrBlankSavingsHaveEmptyHistory() {
        for ((name, savings) in listOf(initialName to "0", editedName to "")) {
            addGoalButton().performClick()
            compose.awaitRoute("GoalForm")
            textField(R.string.name).performTextReplacement(name)
            textField(R.string.goal_target_amount).performTextReplacement("20000")
            if (savings.isNotEmpty()) textField(R.string.already_saved_sum).performTextReplacement(savings)
            click(R.string.goal_create)
            compose.awaitRoute("GoalDetails")
            scrollToGoalContent(R.string.goal_empty_history).assertIsDisplayed()
            assertBalance(name, "0", 0)
            scrollToGoalContent(R.string.goal_top_up).performClick()
            textField(R.string.sum).performTextReplacement("1000")
            compose.onNodeWithTag("goal_adjustment_confirm").performClick()
            awaitGoalContent(R.string.goal_deposit)
            assertBalance(name, "1000", 1)
            ordinaryBack("Goals")
        }
    }

    @Test fun firstGoalFromLauncherWithBlankSavings() {
        createFirstGoal(savings = "")
    }

    @Test fun firstGoalFromLauncherWithInitialSavings() {
        createFirstGoal(savings = "6000")
    }

    private fun createFirstGoal(savings: String) {
        assumeTrue("Run first-entry tests with an empty test ledger",
            dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() &&
                dao.getAllHuman().isEmpty() && dao.getAllFinances().isEmpty())
        resetFirstRun(context)
        launchFromLauncher()
        compose.startFirstEntry(context)
        node(R.string.goal_create).performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("30000")
        if (savings.isNotEmpty()) textField(R.string.already_saved_sum).performTextReplacement(savings)
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        awaitGoal(initialName)
        compose.onNodeWithText(initialName).assertIsDisplayed()
        node(R.string.goal_saved_title).assertIsDisplayed()
        val initialSavings = savings.ifEmpty { "0" }.toBigDecimal()
        compose.onNodeWithText(initialSavings.formatGoalMoney("RUB")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(
            R.string.goal_target_caption, "30000".toBigDecimal().formatGoalMoney("RUB"),
        )).assertIsDisplayed()
        val percent = NumberFormat.getPercentInstance().format(if (savings.isEmpty()) 0.0 else 0.2)
        compose.onNodeWithText(percent).assertIsDisplayed()
        node(R.string.goal_top_up).assertIsDisplayed()
        node(R.string.goal_withdraw).assertIsDisplayed()
        capture(if (savings.isEmpty()) "onboarding-goal-zero" else "onboarding-goal-savings")

        assertBalance(initialName, initialSavings.toPlainString(), if (savings.isEmpty()) 0 else 1)
        if (savings.isEmpty()) {
            scrollToGoalContent(R.string.goal_empty_history).assertIsDisplayed()
        } else {
            awaitGoalContent(R.string.already_saved_sum)
            scrollToGoalContent(initialSavings.formatGoalMoney("RUB", showPlus = true)).assertIsDisplayed()
        }
        ordinaryBack("Goals")
        val tip = node(R.string.first_entry_add_tip)
        compose.waitUntil(10_000) { tip.isDisplayed() }
        addGoalButton().assertIsDisplayed()
    }

    @Test fun cancelingPhotoPickerWithKeyboardOpenRestoresGoalList() {
        val names = scrollGoals.take(3)
        dao.insertAllGoals(names.map { name ->
            GoalData(0, name, "20000".toBigDecimal(), "1000".toBigDecimal(), "RUB", null, Date(), null)
        })
        launchGoalsFromLauncher()

        val editedGoal = names[1]
        val addButton = addGoalButton()
        awaitGoalContent(editedGoal)
        val initialAddButtonBounds = addButton.fetchSemanticsNode().boundsInRoot
        val initialGoals = dao.getAllGoals().filter { it.name in names }.sortedBy { it.id }

        openGoal(editedGoal)
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        textField(R.string.goal_target_amount).performClick()
        compose.waitUntil(10_000) { keyboardVisible() }
        val choosePhoto = node(R.string.goal_photo_choose).performScrollTo()
        assertTrue("The keyboard should still be open when choosing a photo", keyboardVisible())
        val automation = instrumentation.uiAutomation
        choosePhoto.performTouchInput { click(center) }
        compose.waitUntil(12_000) {
            automation.rootInActiveWindow?.packageName?.endsWith("documentsui") == true
        }

        ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("input keyevent KEYCODE_BACK"),
        ).use { it.readBytes() }
        compose.waitUntil(10_000) { onMain { it.hasWindowFocus() } == true }
        compose.awaitRoute("GoalForm")
        ordinaryBack("GoalDetails")
        ordinaryBack("Goals")

        assertEquals(initialAddButtonBounds, addButton.fetchSemanticsNode().boundsInRoot)
        assertEquals(initialGoals, dao.getAllGoals().filter { it.name in names }.sortedBy { it.id })
    }

    @Test fun goalListScrollsUnderTheBarsAndClearsTheLastAction() {
        val label = context.getString(R.string.goal_create)
        val initialWidth = addGoalButton().assertTextEquals(label).fetchSemanticsNode().boundsInRoot.width
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        dao.insertAllGoals(scrollGoals.mapIndexed { index, name ->
            GoalData(0, name, "20000".toBigDecimal(), (1000 * (index + 1)).toBigDecimal(), "RUB", null, Date(), null)
        })
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        awaitGoal(initialName)
        compose.waitUntil(10_000) { onMain { it.hasWindowFocus() } == true && !keyboardVisible() }
        ordinaryBack("Goals")
        compose.waitUntil(10000) { !keyboardVisible() }
        val list = compose.onNode(hasScrollToIndexAction())
        val viewport = list.fetchSemanticsNode().boundsInRoot
        val screenHeight = checkNotNull(onMain { it.window.decorView.height })
        assertEquals(0f, viewport.top, 1f)
        assertEquals(screenHeight.toFloat(), viewport.bottom, 1f)
        val createButton = addGoalButton().assertTextEquals(label).fetchSemanticsNode().boundsInRoot
        val sidePadding = with(compose.density) { 16.dp.toPx() }
        assertEquals(viewport.right - sidePadding, createButton.right, 1f)
        val buttonSize = with(compose.density) { 56.dp.toPx() }
        // The extended action keeps its localized label and width across the return.
        assertTrue(createButton.width > buttonSize)
        assertEquals(initialWidth, createButton.width, 1f)
        assertEquals(buttonSize, createButton.height, 1f)
        val goalsTab = compose.onNode(hasText(context.getString(R.string.goals)) and isSelectable())
        assertTrue("The create button should clear the tabs", createButton.bottom < goalsTab.fetchSemanticsNode().boundsInRoot.top)
        list.performScrollToIndex(3)
        val statusHeight = checkNotNull(onMain { activity ->
            ViewCompat.getRootWindowInsets(activity.window.decorView)!!.getInsets(WindowInsetsCompat.Type.statusBars()).top
        })
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, statusHeight + 60f) }
        compose.waitForIdle()
        val card = compose.onNodeWithText(scrollGoals[2]).fetchSemanticsNode().boundsInRoot
        assertTrue("A card should scroll behind the system clock", card.top < statusHeight && card.bottom > statusHeight)
        assertEquals(createButton, addGoalButton().fetchSemanticsNode().boundsInRoot)
        capture("list-under-bars")
        list.performScrollToIndex(scrollGoals.size + 1)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, screenHeight.toFloat()) }
        val lastTopUp = compose.onAllNodesWithText(context.getString(R.string.goal_top_up)).fetchSemanticsNodes().last()
        assertTrue("Last top-up button must clear the floating button", lastTopUp.boundsInRoot.bottom <= createButton.top)
        capture("list-end")
    }

    @Test fun goalHistoryScrollsBehindTheFloatingHeaderAndSystemBars() {
        val now = System.currentTimeMillis()
        dao.insertAllGoals(listOf(GoalData(0, historyName, 20000.toBigDecimal(), 1000.toBigDecimal(),
            "RUB", null, Date(now - 24 * 86_400_000L), null)))
        val goal = dao.getAllGoals().single { it.name == historyName }
        for (day in 1..24) {
            val movement = if (day % 4 == 0) -day else day
            dao.addGoalDeposit(GoalDepositData(0, movement.toBigDecimal(), Date(now - (24 - day) * 86_400_000L), goal.id))
        }
        launchGoalsFromLauncher()
        openGoal(historyName)
        val list = compose.onNode(hasScrollToIndexAction())
        val title = compose.onNodeWithText(historyName)
        val titleBounds = title.fetchSemanticsNode().boundsInRoot
        val (width, height, bars) = checkNotNull(onMain { activity ->
            val decor = activity.window.decorView
            Triple(decor.width, decor.height, ViewCompat.getRootWindowInsets(decor)!!.getInsets(WindowInsetsCompat.Type.systemBars()))
        })
        val viewport = list.fetchSemanticsNode().boundsInRoot
        assertEquals(0f, viewport.top, 1f)
        assertEquals(height.toFloat(), viewport.bottom, 1f)
        assertEquals(0f, viewport.left, 1f)
        assertEquals(width.toFloat(), viewport.right, 1f)
        assertTrue(titleBounds.top >= bars.top)
        val menu = compose.onNodeWithContentDescription(context.getString(R.string.goal_actions)).fetchSemanticsNode().boundsInRoot
        val back = compose.onNodeWithContentDescription(context.getString(R.string.back)).fetchSemanticsNode().boundsInRoot
        assertEquals(back.height, titleBounds.height, 1f)
        assertEquals(menu.height, titleBounds.height, 1f)
        val layouts = mutableListOf<TextLayoutResult>()
        // The unmerged tree includes the covered list. Only the detail header is visible.
        compose.onNode(
            hasText(historyName) and hasAnyAncestor(hasTestTag("GoalDetails")),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val fitsOneLine = layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.size.width
        assertEquals(if (fitsOneLine) 1 else 2, layout.lineCount)
        assertTrue(menu.left >= bars.left && menu.right <= width - bars.right)
        capture("detail-header")

        list.performTouchInput { swipeUp() }
        val amount = 18.toBigDecimal().formatGoalMoney("RUB", showPlus = true)
        list.performScrollToNode(hasText(amount))
        val amountNode = compose.onNodeWithText(amount)
        fun moveAmountTo(y: Float) {
            val distance = amountNode.fetchSemanticsNode().boundsInRoot.center.y - y
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
            compose.waitForIdle()
            val visible = amountNode.fetchSemanticsNode().boundsInRoot
            assertTrue("The movement must be visible at y=$y within $visible", y in visible.top..visible.bottom)
        }
        moveAmountTo(titleBounds.center.y)
        assertEquals(titleBounds, title.fetchSemanticsNode().boundsInRoot)
        capture("history-under-header")
        moveAmountTo(bars.top / 2f)
        openGoalActions()
        node(R.string.goal_edit).assertIsDisplayed()
        node(R.string.goal_delete).assertIsDisplayed()
        ordinaryBack("GoalDetails")
        val oldest = 1.toBigDecimal().formatGoalMoney("RUB", showPlus = true)
        list.performScrollToNode(hasText(oldest))
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, height.toFloat()) }
        val lastRow = compose.onNodeWithText(oldest).fetchSemanticsNode().boundsInRoot
        assertTrue(lastRow.top > titleBounds.bottom && lastRow.bottom <= height - bars.bottom)
        capture("history-end")
        ordinaryBack("Goals")
    }

    @Test fun tabSelectionAndSystemInsetsFollowNavHost() {
        val (width, height, safe) = checkNotNull(onMain { activity ->
            val decor = activity.window.decorView
            val insets = checkNotNull(ViewCompat.getRootWindowInsets(decor))
            Triple(decor.width, decor.height, insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            ))
        })
        val tabPositions = listOf("overview", "finances", "debts", "goals", "settings").map { key ->
            val bounds = compose.onNodeWithTag("bottomTab-$key").fetchSemanticsNode().boundsInWindow
            assertTrue("$key overlaps system navigation or cutout: $bounds, $safe",
                bounds.left >= safe.left && bounds.right <= width - safe.right && bounds.bottom <= height - safe.bottom)
            bounds.center.x
        }
        assertTrue(tabPositions.zipWithNext().all { (left, right) -> left < right })
        for ((title, id) in listOf(
            R.string.debts to "Debts", R.string.finances to "Finances",
            R.string.settings to "Settings", R.string.goals to "Goals",
        )) {
            tab(title, id)
            tab(title, id)
            compose.awaitRoute(id)
        }
        val goalsTab = compose.onNode(hasText(context.getString(R.string.goals)) and isSelectable())
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        goalsTab.assertDoesNotExist()
        val back = compose.onNodeWithContentDescription(context.getString(R.string.back))
        assertTrue("Back button overlaps status bar or cutout", back.fetchSemanticsNode().boundsInWindow.top >= safe.top)
        back.performClick()
        compose.awaitRoute("Goals")
        goalsTab.assertIsSelected().assertIsDisplayed()
    }

    @Test fun revisitingTabsDuringTheirFadeKeepsOneStateOwner() {
        tab(R.string.finances, "Finances")
        compose.mainClock.autoAdvance = false
        try {
            // Let the outgoing and incoming tabs overlap before selecting a previously saved tab.
            for (id in listOf("debts", "goals", "settings", "finances", "goals", "debts", "finances")) {
                compose.onNodeWithTag("bottomTab-$id").performSemanticsAction(SemanticsActions.OnClick)
                compose.mainClock.advanceTimeBy(96)
            }
            compose.mainClock.advanceTimeBy(500)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.awaitRoute("Finances")
        compose.onNodeWithTag("bottomTab-finances").assertIsSelected().assertIsDisplayed()
        compose.onNodeWithTag("addFinanceButton").assertIsDisplayed()
    }

    @Test fun rapidTabChangesAndBackKeepTheIndicatorOnTheVisibleScreen() {
        fun checkTab(title: Int, destination: String) {
            compose.awaitRoute(destination)
            compose.onNode(hasTestTag("bubbleRootTitle") and hasText(context.getString(title))).assertIsDisplayed()
            val selected = compose.onNodeWithTag("bottomTab-${destination.lowercase()}").assertIsSelected()
            val indicator = compose.onNodeWithTag("bottomTabIndicator", useUnmergedTree = true)
            assertEquals(
                "The indicator must finish over the visible screen's tab",
                selected.fetchSemanticsNode().boundsInWindow.center.x,
                indicator.fetchSemanticsNode().boundsInWindow.center.x,
                3f,
            )
        }

        tab(R.string.finances, "Finances")
        tab(R.string.settings, "Settings")
        val bar = compose.onNodeWithTag("bubbleBottomBar-settings")
        val barOrigin = bar.fetchSemanticsNode().boundsInWindow.topLeft
        val taps = listOf("finances", "goals", "debts").map { id ->
            compose.onNodeWithTag("bottomTab-$id").fetchSemanticsNode().boundsInWindow.center - barOrigin
        }
        bar.performTouchInput { taps.forEach { click(it) } }
        checkTab(R.string.debts, "Debts")

        val previous = onMain { activity -> activity.also { it.recreate() } }
        compose.waitUntil(15_000) { onMain { it !== previous } == true }
        checkTab(R.string.debts, "Debts")
        tab(R.string.debts, "Debts")
        leaveMainScreen()
    }

    @Test fun launcherRestoresLastTabAfterTaskIsCleared() {
        fun relaunchOn(destination: String) {
            compose.mainClock.autoAdvance = false
            try {
                launchFromLauncher()
                compose.waitUntil(15_000) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.onAllNodes(hasTestTag(destination)).fetchSemanticsNodes(false).isNotEmpty()
                }
                if (destination != "Finances") compose.onNodeWithTag("Finances").assertDoesNotExist()
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.awaitRoute(destination)
        }

        for ((title, destination) in listOf(
            R.string.finances to "Finances",
            R.string.debts to "Debts",
            R.string.goals to "Goals",
        )) {
            tab(title, destination)
            relaunchOn(destination)

            tab(R.string.settings, "Settings")
            relaunchOn(destination)
            compose.onNode(hasText(context.getString(title)) and isSelectable()).assertIsSelected()
        }
        leaveMainScreen()
    }

    @Test fun launcherFallsBackToFinancesForAnUnknownTab() {
        onMain { activity ->
            activity.getPreferences(Context.MODE_PRIVATE).edit()
                .putString(MainActivity.LAST_TAB, "unknown-section").commit()
        }
        launchFromLauncher()
        compose.awaitRoute("Finances")
        compose.onNodeWithTag("bottomTab-finances").assertIsSelected()
    }

    @Test fun goalFormsScrollUnderFixedControlsAndKeepInputAboveTheKeyboard() {
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        fun verifyForm(title: Int, submit: Int) {
            awaitText(R.string.goal_photo_choose)
            val target = textField(R.string.goal_target_amount).fetchSemanticsNode().boundsInRoot
            val name = textField(R.string.name).fetchSemanticsNode().boundsInRoot
            assertTrue("The target amount is above the goal name", target.bottom <= name.top)
            val form = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(context.getString(R.string.goal_photo_choose))))
            val window = checkNotNull(onMain { it.window.decorView.height })
            // On API 23 Compose can still be applying IME insets after the window reports it hidden.
            compose.waitUntil(5_000) {
                !keyboardVisible() && form.fetchSemanticsNode().boundsInRoot.height >= window - 1f
            }
            val viewport = form.fetchSemanticsNode().boundsInRoot
            assertEquals(0f, viewport.top, 1f)
            assertEquals(window.toFloat(), viewport.bottom, 1f)
            val header = node(title).fetchSemanticsNode().boundsInRoot
            val back = compose.onNodeWithContentDescription(context.getString(R.string.back)).fetchSemanticsNode().boundsInRoot
            assertEquals(back.height, header.height, 1f)
            val save = node(submit).fetchSemanticsNode().boundsInRoot
            form.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, window.toFloat()) }
            compose.waitForIdle()
            assertTrue(node(R.string.goal_photo_choose).fetchSemanticsNode().boundsInRoot.bottom <= save.top)
            assertEquals(header, node(title).fetchSemanticsNode().boundsInRoot)
            assertEquals(save, node(submit).fetchSemanticsNode().boundsInRoot)
            capture(if (title == R.string.goal_new) "form-new" else "form-edit")
        }
        verifyForm(R.string.goal_new, R.string.goal_create)
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        val amount = textField(R.string.already_saved_sum)
        amount.performClick().performTextReplacement("1000")
        compose.waitUntil(10000) { keyboardVisible() }
        compose.waitUntil(5000) {
            val imeTop = checkNotNull(onMain { activity ->
                val decor = activity.window.decorView
                decor.height - ViewCompat.getRootWindowInsets(decor)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
            })
            val save = node(R.string.goal_create).fetchSemanticsNode().boundsInRoot
            val field = amount.fetchSemanticsNode().boundsInRoot
            field.height > 0 && field.top >= node(R.string.goal_new).fetchSemanticsNode().boundsInRoot.bottom &&
                field.bottom <= save.top && save.bottom <= imeTop + 1
        }
        capture("form-keyboard")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        verifyForm(R.string.goal_edit, R.string.goal_save)
        ordinaryBack("GoalDetails")
    }

    @Test fun keyboardKeepsEveryCharacterWhenMovingBetweenGoalFields() {
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performClick()
        compose.waitUntil(8000) { keyboardVisible() }
        ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("input text CoverReviewTrip2026"),
        ).use { it.readBytes() }
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
        compose.onNodeWithText("CoverReviewTrip2026").performScrollTo().assertIsDisplayed()
    }

    @Test fun currencyScreenKeepsTheGoalDraft() {
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        selectGoalCurrency("RUB", "JPY", R.string.jpy)
        awaitGoal("JPY")
        compose.onNodeWithText(initialName).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("20000").performScrollTo().assertIsDisplayed()
    }

    @Test fun rotationPreservesFormDraftAndCurrency() {
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        textField(R.string.already_saved_sum).performScrollTo().performClick().performTextReplacement("1000")
        compose.waitUntil(10000) { keyboardVisible() }
        ordinaryBack("GoalForm")
        compose.waitUntil(10000) { !keyboardVisible() }
        selectGoalCurrency("RUB", "JPY", R.string.jpy)
        compose.waitUntil(10000) {
            compose.onAllNodesWithText(context.getString(R.string.select_currency)).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
        try {
            rotate(UiAutomation.ROTATION_FREEZE_90, Configuration.ORIENTATION_LANDSCAPE)
            compose.awaitRoute("GoalForm")
            if (keyboardVisible()) {
                ordinaryBack("GoalForm")
                compose.waitUntil(10000) { !keyboardVisible() }
            }
            compose.onNodeWithText(initialName).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("20000").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("1000").performScrollTo().assertIsDisplayed()
            val header = node(R.string.goal_new).fetchSemanticsNode().boundsInRoot
            val save = node(R.string.goal_create).fetchSemanticsNode().boundsInRoot
            val photoText = context.getString(R.string.goal_photo_choose)
            val form = compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(photoText)))
            val height = form.fetchSemanticsNode().boundsInRoot.height
            form.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -height) }
            val currency = compose.onNodeWithText("JPY")
            compose.waitUntil(8000) { currency.isDisplayed() }
            form.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, height) }
            val photo = node(R.string.goal_photo_choose)
            compose.waitUntil(8000) { photo.isDisplayed() && photo.fetchSemanticsNode().boundsInRoot.bottom <= save.top }
            assertEquals(header, node(R.string.goal_new).fetchSemanticsNode().boundsInRoot)
            capture("rotated-draft")
            assertTrue(dao.getAllGoals().none { it.name == initialName })
        } finally {
            try {
                rotate(UiAutomation.ROTATION_FREEZE_0, Configuration.ORIENTATION_PORTRAIT)
            } finally {
                automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            }
        }
    }

    @Test fun edgeSwipePreviewsThePreviousScreenAndCanBeCancelled() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        assumeTrue(Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0) == 2)
        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performScrollTo().performClick().performTextReplacement("20000")
        compose.waitUntil(10000) { keyboardVisible() }
        node(R.string.goal_date_optional).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        click(R.string.cancel)
        compose.waitUntil(10000) {
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() &&
                onMain { it.hasWindowFocus() } == true && !keyboardVisible()
        }
        swipeBack(current = "GoalForm", previous = "Goals", cancel = true, label = "new-goal")
        compose.awaitRoute("GoalForm")
        compose.onNodeWithText(initialName).assertIsDisplayed()
        compose.onNodeWithText("20000").assertIsDisplayed()
        assertTrue(dao.getAllGoals().none { it.name == initialName })
        swipeBack(current = "GoalForm", previous = "Goals", label = "new-goal")
        compose.awaitRoute("Goals")

        addGoalButton().performClick()
        compose.awaitRoute("GoalForm")
        textField(R.string.name).performTextReplacement(initialName)
        textField(R.string.goal_target_amount).performTextReplacement("20000")
        click(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        swipeBack(current = "GoalForm", previous = "GoalDetails", label = "edit-from-details")
        compose.awaitRoute("GoalDetails")
        swipeBack(current = "GoalDetails", previous = "Goals", cancel = true, label = "details")
        compose.awaitRoute("GoalDetails")
        swipeBack(current = "GoalDetails", previous = "Goals", label = "details")
        compose.awaitRoute("Goals")
    }

    private fun rotate(rotation: Int, orientation: Int) {
        // Android owns configuration changes. Keep the test clock from forcing a layout
        // while the old window is being replaced.
        compose.mainClock.autoAdvance = false
        try {
            assertTrue(automation.setRotation(rotation))
            compose.waitUntil(10000) {
                onMain { activity ->
                    activity.resources.configuration.orientation == orientation
                } == true && compose.routeIsVisible("GoalForm")
            }
            instrumentation.waitForIdleSync()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun swipeBack(current: String, previous: String, cancel: Boolean = false, label: String) {
        compose.waitForIdle()
        val (width, height) = checkNotNull(onMain { it.window.decorView.run { width to height } })
        val y = height * .42f
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        touch(MotionEvent.ACTION_DOWN, 1f)
        try {
            for (step in 1..20) {
                SystemClock.sleep(18)
                touch(MotionEvent.ACTION_MOVE, width * .60f * step / 20)
            }
            compose.waitUntil(2500) { compose.routeIsVisible(previous) }
            capture("preview-$label${if (cancel) "-before-cancel" else ""}")
            assertTrue("Outgoing screen follows the gesture",
                compose.onNodeWithTag(current).fetchSemanticsNode().boundsInRoot.left > 0f)
            if (previous == "Goals") {
                compose.onNode(hasText(context.getString(R.string.goals)) and isSelected()).assertIsDisplayed()
            }
            if (cancel) {
                for (step in 19 downTo 0) {
                    SystemClock.sleep(18)
                    touch(MotionEvent.ACTION_MOVE, 1f + width * .60f * step / 20)
                }
                SystemClock.sleep(200)
            }
        } finally {
            touch(MotionEvent.ACTION_UP, if (cancel) 1f else width * .60f)
        }
    }

    private fun cleanGoals() = dao.getAllGoals().filter { it.name in goalNames }.forEach(dao::deleteGoal)
    private fun node(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun click(id: Int) = node(id).performClick()
    private fun addGoalButton() = compose.onNodeWithTag("addGoalButton")
    private fun textField(id: Int): SemanticsNodeInteraction =
        compose.onNode(hasSetTextAction() and hasText(context.getString(id))).scrollIntoViewIfNeeded()

    private fun awaitGoal(name: String) = compose.waitUntil(8000) {
        compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
    }
    private fun selectGoalCurrency(from: String, code: String, label: Int, editingGoal: Boolean = false) {
        compose.onNodeWithText(from).performScrollTo().performClick()
        compose.awaitRoute("Currencies")
        val notice = node(R.string.goal_currency_picker_title)
        if (editingGoal) notice.assertIsDisplayed() else notice.assertDoesNotExist()
        val search = hasContentDescription(context.getString(R.string.search_currency))
        compose.waitUntil(8000) { compose.onAllNodes(search).fetchSemanticsNodes(false).isNotEmpty() }
        compose.onNode(search).performClick()
        compose.waitUntil(8000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes(false).isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(code)
        awaitText(label)
        click(label)
        compose.awaitRoute("GoalForm")
    }
    private fun openGoal(name: String) {
        awaitGoal(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
    }
    private fun openGoalActions() =
        compose.onNodeWithContentDescription(context.getString(R.string.goal_actions)).performClick()

    private fun chooseGoalAction(action: Int) {
        openGoalActions()
        node(action).assertIsDisplayed().performClick()
    }
    private fun awaitText(id: Int) = awaitGoal(context.getString(id))
    private fun awaitHistory() {
        awaitGoalContent(R.string.goal_withdrawal)
        for (amount in listOf("2500", "1000")) {
            scrollToGoalContent(amount.toBigDecimal().formatGoalMoney("RUB", showPlus = true)).assertIsDisplayed()
        }
    }
    private fun awaitGoalContent(id: Int) = awaitGoalContent(context.getString(id))

    private fun awaitGoalContent(text: String) {
        // A narrow viewport may only compose the heading. Scroll to the actual
        // movement while waiting for the asynchronous history refresh.
        compose.waitUntil(8000) {
            try {
                scrollToGoalContent(text).assertIsDisplayed()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }
    private fun scrollToGoalContent(id: Int): SemanticsNodeInteraction =
        scrollToGoalContent(context.getString(id))
    private fun scrollToGoalContent(text: String): SemanticsNodeInteraction {
        val matcher = hasText(text)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return compose.onNode(matcher)
    }
    private fun assertDisplayedAmount(amount: String) {
        scrollToGoalContent(amount.toBigDecimal().formatGoalMoney("RUB")).assertIsDisplayed()
    }
    private fun assertBalance(name: String, expected: String, movements: Int) {
        val goal = dao.getAllGoals().single { it.name == name }
        assertEquals(0, expected.toBigDecimal().compareTo(goal.savedSum))
        assertEquals(movements, dao.getGoalDepositsByGoalId(goal.id).size)
    }
    private fun tab(title: Int, destination: String) {
        val tab = hasText(context.getString(title)) and isSelectable()
        compose.waitUntil(45_000) {
            compose.onAllNodes(tab).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNode(tab).performClick()
        compose.awaitRoute(destination)
        compose.onNode(hasText(context.getString(title)) and isSelected()).assertIsDisplayed()
    }
    private fun ordinaryBack(destination: String) {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.awaitRoute(destination)
    }
    private fun leaveMainScreen() {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { onMain { true } == null }
    }
    private fun keyboardVisible(): Boolean = onMain {
        ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())
    } == true

    private fun <T> onMain(get: (MainActivity) -> T): T? {
        var result: T? = null
        instrumentation.runOnMainSync {
            result = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().firstOrNull()?.let(get)
        }
        return result
    }
    private fun capture(label: String) {
        val suffix = InstrumentationRegistry.getArguments().getString("bubbleTheme") ?: "light"
        val bitmap = automation.takeScreenshot() ?: automation.executeShellCommand("screencap -p").let {
            ParcelFileDescriptor.AutoCloseInputStream(it).use(BitmapFactory::decodeStream)
        } ?: return
        File(context.getExternalFilesDir(null), "bubble-$label-$suffix.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
