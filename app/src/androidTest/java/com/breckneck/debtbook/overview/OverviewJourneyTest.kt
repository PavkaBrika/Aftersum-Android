package com.breckneck.debtbook.overview

import android.content.Context
import android.content.Intent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.settings.dev.ReportTestData
import com.breckneck.debtbook.settings.edgeSwipe
import com.breckneck.debtbook.settings.requirePredictiveGestures
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
import com.breckneck.deptbook.domain.util.LedgerDate
import repository.SettingsRepositoryImpl
import sharedprefs.SharedPrefsSettingsStorageImpl
import database.AppDataBase
import entity.FinanceData
import entity.GoalData
import entity.toEntity
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Run each method on a fresh dedicated emulator with -e overviewFixture true. */
class OverviewJourneyTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val args = InstrumentationRegistry.getArguments()
    private val db get() = AppDataBase(context)
    private val today = LedgerDate.today()

    private fun populate(example: Example) {
        assumeTrue(args.getString("overviewFixture") == "true")
        val photo = File(context.filesDir, "travel.jpg").takeIf { it.isFile }?.path
        val data = overviewExample(example, today, photo)
        val dao = db.appDao()
        db.runInTransaction {
            check(!dao.hasFinanceEntries() && !dao.hasDebtPeople() && !dao.hasGoalEntries())
            dao.insertAllHumans(data.people.map { it.toEntity() })
            dao.insertAllDebts(data.rows.map { it.toEntity() })
            dao.insertAllGoals(data.goals.map { goal ->
                GoalData(goal.id, goal.name, goal.sum, goal.savedSum, goal.currency, goal.photoPath,
                    goal.creationDate, goal.presentationGoalDate, goal.savedSum, goal.goalDay)
            })
            val categories = dao.getAllFinanceCategories()
            data.finances.forEach { group ->
                val id = categories.first { it.state.name == group.financeCategory.state.name }.id
                dao.insertAllFinances(group.financeList.map {
                    FinanceData(0, it.sum, it.presentationDate, null, id, it.currency, it.calendarDay)
                })
            }
        }
        (context.applicationContext as App).onboarding.skip()
        context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putString("default_currency", "RUB").putString("finance_currency", "RUB")
            .putBoolean("ads_disabled", true).commit()
    }

    @Test fun seed() = populate(Example.valueOf(args.getString("example") ?: "MANY"))

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        ui.waitUntil(40_000) {
            ui.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return ui.onAllNodes(matcher).onFirst()
    }

    private fun tag(name: String) = await(hasTestTag(name))
    private fun text(id: Int) = hasText(context.getString(id))
    private fun scroll(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        val list = tag("overviewList").performScrollToNode(matcher)
        val item = await(matcher).performScrollTo()
        // The floating tab bar overlaps the bottom of the lazy list.
        val offset = item.fetchSemanticsNode().boundsInRoot.center.y - list.fetchSemanticsNode().boundsInRoot.center.y
        if (offset > 0) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, offset) }
        return item
    }

    private fun start(example: Example, largeHistory: Boolean = false) {
        populate(example)
        if (largeHistory) {
            val settings = SettingsRepositoryImpl(SharedPrefsSettingsStorageImpl(context))
            check(ReportTestData(context, GetDefaultCurrency(settings), GetFinanceCurrency(settings)).add())
        }
        context.startActivity(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        ui.awaitRoute("Finances", 60_000)
        tag("bottomTab-overview").performClick()
        ui.awaitRoute("Overview", 30_000)
        tag("overviewList")
    }

    @Test fun emptyFormsAndRestoredTab() {
        start(Example.EMPTY)
        val first = tag("bubbleRootTitle").fetchSemanticsNode().config[SemanticsProperties.Text]
        tag("bottomTab-overview").performClick()
        assertEquals(first, tag("bubbleRootTitle").fetchSemanticsNode().config[SemanticsProperties.Text])
        listOf(R.string.finance_add_expense to "FinanceForm", R.string.first_entry_add_debt to "DebtForm",
            R.string.goal_create to "GoalForm").forEach { (label, route) ->
            scroll(text(label)).performClick()
            ui.awaitRoute(route, 30_000)
            pressBack()
            ui.awaitRoute("Overview", 30_000)
            scroll(text(label)).assertIsDisplayed()
        }
        tag("bottomTab-goals").performClick()
        ui.awaitRoute("Goals", 30_000)
        tag("bottomTab-overview").performClick()
        ui.awaitRoute("Overview", 30_000)
        tag("bottomTab-overview").assertIsSelected()
        assertEquals(first, tag("bubbleRootTitle").fetchSemanticsNode().config[SemanticsProperties.Text])
    }

    @Test fun deadlinesAndPartialRepayment() {
        start(Example.MANY)
        val loans = hasText(context.resources.getQuantityString(R.plurals.overview_more_debts, 12, 12))
        val goals = hasText(context.resources.getQuantityString(R.plurals.overview_more_goals, 3, 3))
        scroll(goals).performClick()
        scroll(hasText("Палатка")).assertIsDisplayed()
        scroll(loans).performClick()
        scroll(hasText("Вера")).assertIsDisplayed()
        scroll(text(R.string.overview_collapse)).performClick()
        scroll(loans).assertIsDisplayed()
        repay("Михаил Орлов", "1200")
        scroll(hasText("Михаил Орлов") and hasText(3000.toBigDecimal().financeMoney("RUB"))).assertIsDisplayed()
        scroll(hasText("Палатка")).assertIsDisplayed()
        repay("Михаил Орлов")
        scroll(hasText(context.resources.getQuantityString(R.plurals.overview_more_debts, 11, 11))).assertIsDisplayed()
        ui.onNodeWithText("Михаил Орлов").assertDoesNotExist()
    }

    private fun repay(person: String, amount: String? = null) {
        scroll(hasText(person)).performClick()
        ui.awaitRoute("DebtPerson", 30_000)
        tag("repaymentButton").performClick()
        if (amount == null) tag("repaymentFullButton").performClick()
        else tag("repaymentAmountInput").performTextReplacement(amount)
        tag("repaymentSaveButton").performClick()
        ui.waitUntil(30_000) { ui.onAllNodesWithTag("repaymentSaveButton").fetchSemanticsNodes().isEmpty() }
        pressBack()
        ui.awaitRoute("Overview", 30_000)
    }

    @Test fun lastLoanRemovesUrgentCard() {
        start(Example.ANNA)
        val original = db.appDao().getAllFinances().size
        repay("Анна Соколова", "2400")
        scroll(hasText("Анна Соколова") and hasText(10000.toBigDecimal().financeMoney("RUB"))).assertIsDisplayed()
        repay("Анна Соколова")
        ui.waitUntil(30_000) { ui.onAllNodes(text(R.string.overview_urgent_debts)).fetchSemanticsNodes().isEmpty() }
        scroll(hasTestTag("overviewChart")).assertIsDisplayed()
        assertEquals(original, db.appDao().getAllFinances().size)
    }

    @Test fun interruptedBackKeepsGoalOpen() {
        requirePredictiveGestures(context)
        start(Example.SAVING)
        scroll(hasText("Наушники")).performClick()
        ui.awaitRoute("GoalDetails", 30_000)
        await(text(R.string.goal_top_up))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.edgeSwipe(cancel = true) {}
        ui.awaitRoute("GoalDetails", 30_000)
        instrumentation.edgeSwipe(cancel = false) {}
        ui.awaitRoute("Overview", 30_000)
        scroll(hasText("Наушники")).assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun largeBookAndKeyboard() {
        start(Example.MANY, largeHistory = true)
        assertTrue(db.appDao().getAllFinances().size >= 12_000)
        scroll(hasText(context.resources.getQuantityString(R.plurals.overview_more_debts, 12, 12))).performClick()
        scroll(hasText("Вера")).assertIsDisplayed()
        scroll(text(R.string.overview_collapse)).performClick()
        val chart = scroll(hasTestTag("overviewChart"))
        chart.performTouchInput { swipe(centerLeft, centerRight, 500) }
        chart.performSemanticsAction(SemanticsActions.RequestFocus)
        val last = chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        chart.performKeyInput { pressKey(Key.DirectionLeft) }
        assertNotEquals(last, chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        chart.performKeyInput { pressKey(Key.DirectionRight) }
        assertEquals(last, chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        scroll(text(R.string.overview_currencies)).assertIsDisplayed()
    }

    @Test fun readChartAndChangePeriod() {
        start(Example.FINANCE)
        val chart = tag("overviewChart")
        chart.performTouchInput { swipe(centerLeft, centerRight, 500) }
        await(text(R.string.overview_cumulative)).assertIsDisplayed()
        chart.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        chart.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
        tag("overviewPeriod").performClick()
        val custom = await(text(R.string.finance_date_range))
        ui.onAllNodes(text(R.string.finance_range_start)).assertCountEquals(0)
        custom.performClick()
        await(text(R.string.finance_range_start)).assertIsDisplayed()
        await(text(R.string.finance_range_end)).assertIsDisplayed()
        await(text(R.string.overview_week)).performClick()
        await(text(R.string.finance_apply_period)).performClick()
        await(hasText(1580.toBigDecimal().financeMoney("RUB"))).assertIsDisplayed()
        await(text(R.string.finances) and hasAnyAncestor(hasTestTag("overviewList"))).performClick()
        ui.awaitRoute("Finances", 30_000)
        tag("bottomTab-overview").performClick()
        ui.awaitRoute("Overview", 30_000)
        tag("overviewChart").assertIsDisplayed()
    }

    private fun input(label: Int, value: String) {
        await(text(label) and hasSetTextAction()).performScrollTo().performTextReplacement(value)
    }

    @Test fun createFromAllThreeInvitations() {
        start(Example.EMPTY)
        scroll(text(R.string.first_entry_add_debt)).performClick()
        ui.awaitRoute("DebtForm", 30_000)
        tag("humanNameEditText").performTextReplacement("Pavel")
        tag("debtSumEditText").performTextReplacement("250")
        tag("setFinanceButton").performClick()
        ui.awaitRoute("Overview", 30_000)
        await(text(R.string.overview_currencies))
        scroll(text(R.string.goal_create)).performClick()
        ui.awaitRoute("GoalForm", 30_000)
        input(R.string.name, "Camera")
        input(R.string.goal_target_amount, "4000")
        input(R.string.already_saved_sum, "100")
        await(text(R.string.goal_create) and hasClickAction()).performClick()
        ui.awaitRoute("GoalDetails", 30_000)
        await(text(R.string.goal_top_up))
        pressBack()
        ui.awaitRoute("Overview", 30_000)
        scroll(hasText("Camera"))
        scroll(text(R.string.finance_add_expense)).performClick()
        ui.awaitRoute("FinanceForm", 30_000)
        input(R.string.sum, "125")
        await(text(R.string.category) and hasClickAction()).performScrollTo().performClick()
        await(text(R.string.food) and hasClickAction()).performClick()
        await(text(R.string.finance_save_entry) and isEnabled()).performSemanticsAction(SemanticsActions.OnClick)
        ui.awaitRoute("Overview", 30_000)
        scroll(hasTestTag("overviewChart")).assertIsDisplayed()
        assertEquals(1, db.appDao().getAllFinances().size)
    }

    @Test fun depositsUpdateTheSameGoal() {
        start(Example.SAVING)
        val title = tag("bubbleRootTitle").fetchSemanticsNode().config[SemanticsProperties.Text]
        for (amount in listOf("1000","5000")) {
            scroll(hasText("Наушники")).performClick()
            ui.awaitRoute("GoalDetails", 30_000)
            await(text(R.string.goal_top_up)).performScrollTo().performClick()
            await(hasSetTextAction()).performTextReplacement(amount)
            tag("goal_adjustment_confirm").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
            ui.waitUntil(30_000) { ui.onAllNodesWithTag("goal_adjustment_confirm").fetchSemanticsNodes().isEmpty() }
            pressBack()
            ui.awaitRoute("Overview", 30_000)
            if (amount == "1000") {
                await(hasText("Наушники") and hasText(context.getString(R.string.overview_remaining,
                    5000.toBigDecimal().financeMoney("RUB"))))
                assertEquals(title,tag("bubbleRootTitle").fetchSemanticsNode().config[SemanticsProperties.Text])
            } else scroll(text(R.string.goal_reached)).assertIsDisplayed()
        }
        assertEquals(18000, db.appDao().getAllGoals().single().savedSum.toInt())
    }

    @Test fun currencySheetsAndDebtFilter() {
        start(Example.CURRENCIES)
        scroll(hasText("RUB") and hasClickAction()).performClick()
        await(text(R.string.overview_finance_currencies))
        await(hasText("USD") and hasClickAction()).performClick()
        await(hasText("USD") and hasClickAction()).assertIsDisplayed()
        scroll(text(R.string.overview_currencies)).performClick()
        await(text(R.string.overview_debt_currencies))
        val list = hasScrollToIndexAction() and hasAnyAncestor(isDialog())
        val last = hasContentDescription("CHF · " + context.getString(R.string.show_positive))
        // Compact sheets fit every row and expose no scroll semantics.
        await(list or last)
        if (ui.onAllNodes(list).fetchSemanticsNodes().isNotEmpty()) {
            ui.onNode(list).performScrollToNode(last)
        }
        await(last).assertIsDisplayed().performClick()
        ui.awaitRoute("Debts", 30_000)
        await(hasText("CHF") and hasClickAction()).assertIsDisplayed()
        tag("bottomTab-overview").performClick()
        ui.awaitRoute("Overview", 30_000)
        scroll(hasText("USD") and hasClickAction()).assertIsDisplayed()
    }
}
