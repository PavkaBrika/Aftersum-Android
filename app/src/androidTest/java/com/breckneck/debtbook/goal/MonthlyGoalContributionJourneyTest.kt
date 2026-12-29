package com.breckneck.debtbook.goal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.text.format.DateFormat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.GoalData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.Date

class MonthlyGoalContributionJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()
    private val preferences get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val overrides = mapOf("pin_code_is_enabled" to false, "ads_disabled" to true)
    private lateinit var previousPreferences: Map<String, *>
    private val goalName = "Автостраховка"
    private var goalId: Int? = null

    @Before fun prepare() {
        previousPreferences = preferences.all
        val editor = preferences.edit()
        overrides.forEach { (key, value) -> editor.putBoolean(key, value) }
        editor.commit()
    }

    @After fun cleanup() {
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().forEach { it.finish() }
        }
        goalId?.let { dao.getGoal(it)?.let(dao::deleteGoal) }
        val editor = preferences.edit()
        for (key in overrides.keys) {
            val old = previousPreferences[key] as? Boolean
            if (old == null) editor.remove(key) else editor.putBoolean(key, old)
        }
        editor.commit()
    }

    @Test fun recalculatesFromSavedBalanceWhenTheNextContributionChanges() {
        val firstContribution = Calendar.getInstance().apply {
            if (get(Calendar.DAY_OF_MONTH) > 15) add(Calendar.MONTH, 1)
            set(Calendar.DAY_OF_MONTH, 15)
        }
        val (first, second, last) = List(3) { month ->
            LedgerDate.fromDate((firstContribution.clone() as Calendar).apply { add(Calendar.MONTH, month) }.time)
        }
        val deadline = LedgerDate.fromDate((firstContribution.clone() as Calendar).apply {
            add(Calendar.MONTH, 3)
            set(Calendar.DAY_OF_MONTH, 1)
        }.time)
        seedGoal(deadline)
        launchGoals()
        openGoal()

        scrollToDetails(R.string.goal_calculate_contribution).assertIsDisplayed()
        capture("entry")
        openCalculation()
        chooseDate(first)
        assertCalculation(amount = 4_000, count = 3, first = first, last = last)
        capture("three")
        closeCalculation()
        assertBalance(saved = 6_000, movements = 1)

        backToGoals()
        openGoal()
        openCalculation()
        chooseDate(second)
        assertCalculation(amount = 6_000, count = 2, first = second, last = last)
        capture("two")
        closeCalculation()
        assertBalance(saved = 6_000, movements = 1)

        topUp()
        assertBalance(saved = 12_000, movements = 2)
        backToGoals()
        launchGoals()
        openGoal()
        openCalculation()
        chooseDate(last)
        assertCalculation(amount = 6_000, count = 1, first = last, last = last)
        capture("one")
        closeCalculation()

        topUp()
        assertBalance(saved = 18_000, movements = 3)
        backToGoals()
        openGoal()
        scrollToDetails(R.string.goal_remaining).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.goal_calculate_contribution)).assertDoesNotExist()
    }

    private fun seedGoal(deadline: String) {
        require(dao.getAllGoals().none { it.name == goalName }) { "Use a dedicated device without a goal named $goalName" }
        dao.createGoal(
            GoalData(
                id = 0,
                name = goalName,
                sum = 18_000.toBigDecimal(),
                savedSum = 6_000.toBigDecimal(),
                currency = "RUB",
                photoPath = null,
                creationDate = Date(),
                goalDate = null,
                goalDay = deadline,
            ),
        )
        goalId = dao.getAllGoals().single { it.name == goalName }.id
    }

    private fun launchGoals() {
        val previousActivity = resumedActivity()
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        compose.waitUntil(30_000) { resumedActivity()?.let { it !== previousActivity } == true }
        awaitNode(hasText(str(R.string.goals)) and isSelectable(), timeoutMillis = 30_000).performClick()
        compose.awaitRoute("Goals")
    }

    private fun resumedActivity(): MainActivity? {
        var activity: MainActivity? = null
        instrumentation.runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()
        }
        return activity
    }

    private fun openGoal() {
        awaitNode(hasText(goalName) and hasClickAction()).performClick()
        compose.awaitRoute("GoalDetails")
    }

    private fun backToGoals() {
        compose.onNodeWithContentDescription(str(R.string.back)).performClick()
        compose.awaitRoute("Goals")
    }

    private fun openCalculation() {
        scrollToDetails(R.string.goal_calculate_contribution).performClick()
        awaitNode(hasText(str(R.string.goal_monthly_contribution))).assertIsDisplayed()
    }

    private fun closeCalculation() {
        compose.onNodeWithContentDescription(str(R.string.cancel)).performClick()
        compose.waitUntil(8_000) { !exists(hasText(str(R.string.goal_monthly_contribution))) }
    }

    private fun chooseDate(day: String) {
        compose.onNode(hasText(str(R.string.goal_first_contribution_date)) and hasClickAction()).performClick()
        val inputMode = hasContentDescription(str(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode))
        val field = hasSetTextAction()
        awaitNode(field or inputMode)
        if (!exists(field)) compose.onNode(inputMode).performClick()
        val (year, month, date) = day.split('-')
        val digits = DateFormat.getDateFormatOrder(context).joinToString("") {
            when (it) {
                'd' -> date
                'M' -> month
                else -> year
            }
        }
        awaitNode(field).performTextReplacement(digits)
        compose.onNodeWithText(str(android.R.string.ok)).assertIsEnabled().performClick()
        compose.waitUntil(8_000) { !exists(hasText(str(android.R.string.ok))) }
    }

    private fun assertCalculation(amount: Int, count: Int, first: String, last: String) {
        val locale = context.regionalDateLocale()
        val firstDate = LedgerDate.display(first, locale)
        val period = if (first == last) {
            context.getString(R.string.goal_contribution_single_date, firstDate)
        } else {
            context.getString(R.string.goal_contribution_period, firstDate, LedgerDate.display(last, locale))
        }
        sheetText(amount.toBigDecimal().formatGoalMoney("RUB", exact = true)).assertIsDisplayed()
        val label = if (first == last) {
            context.getString(R.string.goal_contribution_single_count, 1)
        } else {
            context.resources.getQuantityString(R.plurals.goal_contribution_count, count, count)
        }
        sheetText(label).assertIsDisplayed()
        sheetText(period).scrollIntoViewIfNeeded()
    }

    private fun sheetText(label: String) = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))

    private fun topUp() {
        scrollToDetails(R.string.goal_top_up).performClick()
        awaitNode(hasSetTextAction()).performTextReplacement("6000")
        compose.onNodeWithTag("goal_adjustment_confirm").scrollIntoViewIfNeeded().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8_000) { !exists(hasText(str(R.string.goal_add_money))) }
    }

    private fun assertBalance(saved: Int, movements: Int) {
        val id = checkNotNull(goalId)
        assertEquals(0, saved.toBigDecimal().compareTo(checkNotNull(dao.getGoal(id)).savedSum))
        assertEquals(movements, dao.getGoalDepositsByGoalId(id).size)
    }

    private fun scrollToDetails(resource: Int): SemanticsNodeInteraction {
        val matcher = hasText(str(resource))
        awaitNode(hasScrollToIndexAction()).performScrollToNode(matcher)
        return compose.onNode(matcher)
    }

    private fun capture(step: String) {
        if (InstrumentationRegistry.getArguments().getString("capture") != "monthly-goal") return
        compose.waitForIdle()
        val automation = instrumentation.uiAutomation
        val bitmap = automation.takeScreenshot() ?: automation.executeShellCommand("screencap -p").let {
            requireNotNull(ParcelFileDescriptor.AutoCloseInputStream(it).use(BitmapFactory::decodeStream))
        }
        try {
            File(context.getExternalFilesDir(null), "monthly-goal-$step.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun str(resource: Int) = context.getString(resource)

    private fun exists(matcher: SemanticsMatcher) =
        compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun awaitNode(matcher: SemanticsMatcher, timeoutMillis: Long = 8_000): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis) { exists(matcher) }
        return compose.onNode(matcher)
    }
}
