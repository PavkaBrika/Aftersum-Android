package com.breckneck.debtbook.finance.comparison

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.details.screen.FinanceEntryAction
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.overview.shiftDays
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ExpenseComparisonScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LedgerDate.today()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
    private val analytics = EntryAnalytics(true) { name, params -> events += name to params }
    private val active = mutableStateOf(true)
    private var opened: Pair<Int, FinanceEntryAction>? = null
    private val data = listOf(
        FinanceCategoryWithFinances(
            FinanceCategory(1, "Bistro", FinanceCategoryState.EXPENSE, "#FFFFFF", 0x2615),
            financeList = mutableListOf(
                Finance(1, 20.toBigDecimal(), Date(0), "Coffee", 1, "USD", "2026-03-10"),
                Finance(2, 10.toBigDecimal(), Date(0), "Tea", 1, "USD", "2026-02-10"),
            ),
        ),
    )

    private fun state(choice: ComparisonChoice) = ComparisonState(
        choice, "USD", compareExpenses("USD", choice.ranges(today), data, data), loading = false,
    )

    private val screen = mutableStateOf(state(ComparisonChoice(FinanceInterval.MONTH, "2026-03-01")))

    private fun show() {
        compose.setContent {
            DebtBookTheme {
                ExpenseComparisonContent(
                    screen.value, PaddingValues(0.dp), active.value, analytics, onBack = {}, retry = {},
                    select = { screen.value = state(it) }, delete = {}, clearError = {},
                    onOpenForm = { entry, action -> opened = entry.id to action },
                )
            }
        }
    }

    private fun text(resource: Int) = compose.onNodeWithText(context.getString(resource))

    // Bubble sheets enable scrolling only when their contents exceed the available height.
    private fun SemanticsNodeInteraction.reveal(): SemanticsNodeInteraction =
        if (isDisplayed()) this else performScrollTo()

    private fun openCategory() {
        compose.onNodeWithTag("expenseComparison").performScrollToNode(hasText("Bistro"))
        compose.onNodeWithText("Bistro").assertHasClickAction().performClick()
        compose.onNodeWithTag("comparisonCategory").assertIsDisplayed()
    }

    @Test fun presetsAndCalendarNavigationUpdateOneScreenAndDoNotRepeatImpressions() {
        active.value = false
        show()
        text(R.string.finance_comparison_title).assertIsDisplayed()
        compose.runOnIdle { assertTrue(events.isEmpty()); active.value = true }
        for ((label, interval) in listOf(
            R.string.week to FinanceInterval.WEEK, R.string.year_full to FinanceInterval.YEAR,
            R.string.month to FinanceInterval.MONTH,
        )) {
            text(label).performClick()
            compose.runOnIdle {
                assertEquals(ComparisonChoice.forPeriod(FinancePeriod(interval, today), today), screen.value.choice)
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.finance_previous)).performClick()
        compose.runOnIdle { active.value = false }
        compose.runOnIdle { active.value = true }
        compose.onNodeWithContentDescription(context.getString(R.string.finance_current_period)).performClick()
        compose.runOnIdle {
            assertEquals(today, screen.value.choice.day)
            assertEquals(listOf("screen_shown" to mapOf("screen" to "expense_comparison")),
                events.filter { it.first == "screen_shown" })
            val actions = listOf("compare_week", "compare_year", "compare_month", "previous_period", "current_period")
            assertEquals(actions.map { "action_pressed" to mapOf("screen" to "expense_comparison", "action" to it) },
                events.filter { it.first == "action_pressed" })
            val impressions = events.filter { it.first == "action_shown" }
            assertEquals(impressions.distinct(), impressions)
            assertTrue(impressions.any { it.second["action"] == "current_period" })
        }
    }

    @Test fun detailsPreserveBothPeriodsAndOpenTheExistingEntryActionSheet() {
        show()
        openCategory()
        val list = compose.onNodeWithTag("comparisonCategory")
        if (!compose.onNodeWithText("Tea").isDisplayed()) list.performScrollToNode(hasText("Tea"))
        compose.onNodeWithText("Tea").assertIsDisplayed()
        if (!compose.onNodeWithText("Coffee").isDisplayed()) list.performScrollToNode(hasText("Coffee"))
        compose.onNodeWithText("Coffee").performClick()
        text(R.string.finance_edit_entry).reveal().performClick()
        compose.runOnIdle {
            assertEquals(1 to FinanceEntryAction.EDIT, opened)
            assertEquals(listOf("expense_comparison", "comparison_category"),
                events.filter { it.first == "screen_shown" }.map { it.second["screen"] })
            assertEquals(listOf("view_category", "view_entry"),
                events.filter { it.first == "action_pressed" }.map { it.second["action"] })
            assertFalse(events.any { it.second.values.contains("Bistro") })
        }
    }

    @Test fun closeDropsTheDraftAndAdvanceStartsTheSecondPeriodOnPayday() {
        show()
        val initial = screen.value.choice
        text(R.string.comparison_dates).performClick()
        text(R.string.comparison_around_payday).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.cancel)).performClick()
        compose.runOnIdle { assertEquals(initial, screen.value.choice) }

        text(R.string.comparison_dates).performClick()
        compose.onNodeWithTag("comparison-FIRST_START").performClick()
        text(android.R.string.ok).performClick()
        text(R.string.comparison_around_payday).performClick()
        compose.onNodeWithText("7").reveal().performClick()
        text(R.string.finance_apply_period).reveal().performClick()
        compose.runOnIdle {
            assertEquals(ComparisonChoice.aroundPayday(today.shiftDays(-9), 7), screen.value.choice)
            assertEquals(2, events.count { it == ("screen_shown" to mapOf("screen" to "comparison_period")) })
            assertEquals(1, events.count { it == ("screen_shown" to mapOf("screen" to "comparison_date")) })
            assertEquals(1, events.count { it.second["action"] == "apply_period" && it.first == "action_pressed" })
        }
    }

    @Test fun overlapCanShowOneOperationInBothListsAndStillOpenDateEditing() {
        screen.value = state(ComparisonChoice(
            FinanceInterval.DATE_RANGE, "2026-03-10", "2026-03-20", "2026-03-01", "2026-03-10",
        ))
        show()
        text(R.string.comparison_overlap).assertExists()
        openCategory()
        text(R.string.comparison_change_dates).performClick()
        compose.onNodeWithTag("comparison-SECOND_END").reveal().assertIsEnabled()
    }

    @Test fun missingPeriodDoesNotClaimSpendingHasIncreased() {
        screen.value = state(ComparisonChoice(FinanceInterval.MONTH, "2026-04-01"))
        show()
        text(R.string.comparison_missing).assertExists()
        text(R.string.comparison_more).assertDoesNotExist()
        text(R.string.comparison_less).assertDoesNotExist()
        text(R.string.comparison_same).assertDoesNotExist()
    }
}
