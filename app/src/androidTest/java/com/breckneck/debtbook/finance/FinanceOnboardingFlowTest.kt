package com.breckneck.debtbook.finance

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.RouteResumed
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.hideKeyboardBeforeBack
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.label
import com.breckneck.debtbook.finance.main.FINANCE_FEED_INTERVAL
import com.breckneck.debtbook.finance.main.LAST_FINANCE_ENTRY_DIRECTION
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.debtbook.testing.startFirstEntry
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import util.FinanceCategoryStateData
import java.io.File

class FinanceOnboardingFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val prefsBefore = preferences.all
    private val keys = listOf(
        "ads_disabled", "pin_code_is_enabled", "default_currency", "finance_currency",
        "debts_quantity_for_app_rate_dialog_show", FINANCE_FEED_INTERVAL, LAST_FINANCE_ENTRY_DIRECTION,
    )
    private var prepared = false
    private var cafeId: Int? = null

    @Before fun prepareCleanBook() {
        assumeTrue("Requires an empty test book", !dao.hasFinanceEntries() && !dao.hasDebtPeople() && !dao.hasGoalEntries())
        prepared = true
        resetFirstRun(context)
        preferences.edit()
            .putBoolean("ads_disabled", true)
            .putBoolean("pin_code_is_enabled", false)
            .putString("default_currency", "RUB")
            .putString("finance_currency", "USD")
            .remove(FINANCE_FEED_INTERVAL)
            .remove(LAST_FINANCE_ENTRY_DIRECTION)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE)
            .commit()
    }

    @After fun restoreBook() {
        if (!prepared) return
        runBlocking {
            dao.getAllFinances().forEach { dao.deleteFinance(it) }
        }
        cafeId?.let { id ->
            dao.getAllFinanceCategories().firstOrNull { it.id == id }?.let(dao::deleteFinanceCategory)
        }
        val editor = preferences.edit()
        keys.forEach { key ->
            when (val value = prefsBefore[key]) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                null -> editor.remove(key)
            }
        }
        editor.commit()
        markIntroComplete(context)
    }

    @Test fun firstIncomeShowsTheCategoryAndCanBeFollowedByAnotherIncomeAfterRelaunch() {
        runFromLauncher {
            compose.startFirstEntry(context)
            capture("choice")
            tap(R.string.finance_add_income)
            compose.awaitRoute("FinanceForm")
            node(hasText(str(R.string.revenues)) and isSelected()).assertIsDisplayed()
            node(hasText(str(R.string.finance_new_income))).assertIsDisplayed()
            node(hasText(dayLabel(LedgerDate.today()))).assertIsDisplayed()
            // The launcher can apply a different app locale from the test process.
            val salary = str(R.string.salary)
            pickCategory(salary)
            inputAmount("50000")
            tap(R.string.finance_add_income)
            compose.awaitRoute("Finances")
            node(hasText(str(R.string.first_entry_add_tip))).assertIsDisplayed()
            assertMonth(LedgerDate.today())
            assertFinanceRow(salary, "50000")
            node(hasText(str(R.string.finance_all)) and isSelected()).assertIsDisplayed()
            node(hasTestTag("addFinanceButton") and hasText(str(R.string.finance_add_expense))).assertIsDisplayed()
            capture("finance-income-after")
        }

        runFromLauncher {
            compose.awaitRoute("Finances")
            val salary = str(R.string.salary)
            assertMonth(LedgerDate.today())
            assertFinanceRow(salary, "50000")
            compose.onNode(hasText(str(R.string.first_entry_add_tip))).assertDoesNotExist()
            tap(R.string.revenues)
            tap(R.string.finance_add_income)
            compose.awaitRoute("FinanceForm")
            node(hasText(str(R.string.revenues)) and isSelected()).assertIsDisplayed()
            pickCategory(salary)
            inputAmount("2500")
            compose.hideKeyboardBeforeBack(requireNotNull(withResumedActivity { it.window }))
            tap(R.string.finance_save_entry)
            compose.awaitRoute("Finances")
            assertFinanceRow(salary, "52500")
        }
        assertEquals(setOf("RUB"), dao.getAllFinances().map { it.currency }.toSet())
        assertEquals(2, dao.getAllFinances().size)

        runBlocking { dao.getAllFinances().forEach { dao.deleteFinance(it) } }
        runFromLauncher {
            compose.awaitRoute("Finances")
            tap(R.string.revenues)
            node(hasText(str(R.string.first_entry_income_title))).assertIsDisplayed()
            compose.onNode(hasTestTag("financeBalance")).assertDoesNotExist()
            compose.onNode(hasText(str(R.string.first_entry_add_tip))).assertDoesNotExist()
        }
    }

    @Test fun firstDatedExpenseSurvivesRecreationAndCanBeFollowedByAnotherExpense() {
        val cafe = "Кафе"
        cafeId = dao.insertFinanceCategory(FinanceCategoryData(
            0, cafe, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x2615,
        )).toInt()
        val yesterday = FinancePeriod(FinanceInterval.DAY, LedgerDate.today()).shifted(-1).day
        runFromLauncher {
            compose.startFirstEntry(context)
            tap(R.string.finance_add_expense)
            compose.awaitRoute("FinanceForm")
            node(hasText(str(R.string.expenses)) and isSelected()).assertIsDisplayed()
            chooseDate(yesterday)
            node(hasContentDescription(str(R.string.finance_next_day))).performScrollTo().performClick()
            node(hasText(dayLabel(LedgerDate.today())) and hasClickAction()).assertIsDisplayed()
            node(hasContentDescription(str(R.string.finance_previous_day))).performClick()
            node(hasText(dayLabel(yesterday)) and hasClickAction()).assertIsDisplayed()
            capture("expense-date")
            pickCategory(cafe)
            node(hasContentDescription(str(R.string.select_currency)) and hasClickAction()).performClick()
            compose.awaitRoute("Currencies")
            tap(R.string.eur)
            compose.awaitRoute("FinanceForm")
            inputAmount("250")
            compose.hideKeyboardBeforeBack(requireNotNull(withResumedActivity { it.window }))
            recreateActivity()
            compose.awaitRoute("FinanceForm")
            compose.hideKeyboardBeforeBack(requireNotNull(withResumedActivity { it.window }))
            node(hasText(dayLabel(yesterday)) and hasClickAction()).performScrollTo().assertIsDisplayed()
            tap(R.string.finance_add_expense)
            compose.awaitRoute("Finances")
            assertFinanceRow(cafe, "250", currency = "EUR")
            assertMonth(yesterday)

            tap(R.string.expenses)
            tap(R.string.finance_add_expense)
            compose.awaitRoute("FinanceForm")
            pickCategory(cafe)
            inputAmount("50")
            compose.hideKeyboardBeforeBack(requireNotNull(withResumedActivity { it.window }))
            tap(R.string.finance_save_entry)
            compose.awaitRoute("Finances")
            assertFinanceRow(cafe, "300", currency = "EUR")
        }
        val saved = dao.getAllFinances()
        assertEquals(listOf("250", "50"), saved.map { it.sum.toPlainString() }.sorted())
        val nextDay = FinancePeriod(FinanceInterval.MONTH, yesterday).entryDay(LedgerDate.today())
        assertEquals(setOf(yesterday, nextDay), saved.map { it.calendarDay }.toSet())
        assertEquals(setOf("EUR"), saved.map { it.currency }.toSet())
    }

    @Test fun firstIncomeCurrencyAndSaveUseRegularNavigationTiming() {
        val animationScale = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        )
        assumeTrue("Requires a system animator scale of 1x", animationScale == 1f)
        runFromLauncher {
            compose.startFirstEntry(context)
            tap(R.string.finance_add_income)
            compose.awaitRoute("FinanceForm")
            assertRegularTransitionTo("Currencies") {
                node(hasContentDescription(str(R.string.select_currency)) and hasClickAction()).performClick()
            }
            assertRegularTransitionTo("FinanceForm") { tap(R.string.eur) }
            val salary = str(R.string.salary)
            pickCategory(salary)
            inputAmount("250")
            compose.hideKeyboardBeforeBack(requireNotNull(withResumedActivity { it.window }))
            assertRegularTransitionTo("Finances") { tap(R.string.finance_add_income) }
            assertFinanceRow(salary, "250", currency = "EUR")
        }
    }

    @Test fun anUnusedFinanceSectionKeepsItsHintAfterAbandoningTheForm() {
        preferences.edit().putString("finance_currency", "EUR").commit()
        runFromLauncher {
            compose.startFirstEntry(context)
            tap(R.string.first_entry_skip)
            compose.awaitRoute("Finances")
            tap(R.string.revenues)
            val incomeHint = hasText(str(R.string.first_entry_income_title))
            node(incomeHint).assertIsDisplayed()
            capture("finance-income-before")
            tap(R.string.finance_add_income)
            compose.awaitRoute("FinanceForm")
            node(hasText("RUB") and hasClickAction()).assertIsDisplayed()
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.awaitRoute("Finances")
            node(incomeHint).assertIsDisplayed()
            node(hasContentDescription(str(R.string.finance_previous)) and hasClickAction()).performClick()
            assertMonth(FinancePeriod(FinanceInterval.MONTH, LedgerDate.today()).shifted(-1).day)
            node(incomeHint).assertIsDisplayed()
            compose.onNode(hasTestTag("financeBalance")).assertDoesNotExist()
            compose.onNode(hasText("EUR") and hasClickAction()).assertDoesNotExist()
        }
    }

    private fun assertRegularTransitionTo(route: String, navigate: () -> Unit) {
        val target = hasTestTag(route)
        val resumed = target and SemanticsMatcher.expectValue(RouteResumed, true)
        val clock = compose.mainClock
        clock.autoAdvance = false
        try {
            navigate()
            // Advance just enough to stage the destination, including the asynchronous save result.
            compose.waitUntil(10_000) {
                if (compose.onAllNodes(target).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()) {
                    true
                } else {
                    clock.advanceTimeByFrame()
                    false
                }
            }
            clock.advanceTimeBy(96)
            compose.onNode(resumed).assertDoesNotExist()
            // The original 280 ms motion must still be running past the short-transition threshold.
            clock.advanceTimeBy(128)
            compose.onNode(resumed).assertDoesNotExist()
            clock.advanceTimeBy(144)
            compose.onNode(resumed).assertIsDisplayed()
        } finally {
            clock.autoAdvance = true
        }
    }

    private fun runFromLauncher(block: () -> Unit) {
        val launcher = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(launcher.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            block()
        } finally {
            withResumedActivity { it.finishAndRemoveTask() }
        }
    }

    private fun recreateActivity() {
        val previous = requireNotNull(withResumedActivity { it.also { activity -> activity.recreate() } })
        compose.waitUntil(15_000) { withResumedActivity { it !== previous } == true }
    }

    private fun <T> withResumedActivity(block: (MainActivity) -> T): T? {
        var result: T? = null
        instrumentation.runOnMainSync {
            result = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()?.let(block)
        }
        return result
    }

    private fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(20_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return compose.onNode(matcher)
    }

    private fun str(id: Int) = context.getString(id)

    private fun tap(id: Int) = node(hasText(str(id)) and hasClickAction()).performClick()

    private fun assertMonth(day: String) {
        val label = FinancePeriod(FinanceInterval.MONTH, day).label(context.regionalDateLocale())
        node(hasText(label) and hasClickAction()).assertIsDisplayed()
    }

    private fun dayLabel(day: String) = LedgerDate.display(day, context.regionalDateLocale())

    private fun inputAmount(value: String) {
        node(hasText(str(R.string.sum)) and hasSetTextAction()).performTextReplacement(value)
    }

    private fun pickCategory(name: String) {
        node(hasText(str(R.string.category)) and hasClickAction()).performScrollTo().performClick()
        node(hasText(name) and hasClickAction()).performScrollTo().performClick()
        node(hasText(str(R.string.category)) and hasText(name) and hasClickAction()).assertIsDisplayed()
    }

    private fun chooseDate(day: String) {
        node(hasText(str(R.string.finance_entry_date)) and hasClickAction()).performScrollTo().performClick()
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        val toggle = hasContentDescription(str(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode))
        node(field or toggle)
        if (compose.onAllNodes(field).fetchSemanticsNodes().isEmpty()) node(toggle).performClick()
        val (year, month, date) = day.split('-')
        val digits = DateFormat.getDateFormatOrder(context).joinToString("") {
            when (it) { 'd' -> date; 'M' -> month; else -> year }
        }
        node(field).performTextReplacement(digits)
        tap(android.R.string.ok)
    }

    private fun assertFinanceRow(category: String, sum: String, currency: String = "RUB") {
        val money = sum.toBigDecimal().financeMoney(currency)
        node(hasText(money) and hasAnyAncestor(hasTestTag("financeBalance"))).assertIsDisplayed()
        val row = compose.onAllNodes(hasText(category) and hasClickAction())[0].assertIsDisplayed()
        val fab = node(hasTestTag("addFinanceButton")).assertIsDisplayed()
        val rowBounds = row.fetchSemanticsNode().boundsInRoot
        val fabBounds = fab.fetchSemanticsNode().boundsInRoot
        assertTrue("Category and amount must sit above the add button $rowBounds $fabBounds", rowBounds.bottom <= fabBounds.top + 1f)
    }

    private fun capture(name: String) {
        instrumentation.uiAutomation.waitForIdle(250, 4000)
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            File(context.getExternalFilesDir(null), "onboarding-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }
}
