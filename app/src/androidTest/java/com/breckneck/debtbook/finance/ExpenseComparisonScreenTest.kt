package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.comparison.ComparisonState
import com.breckneck.debtbook.finance.comparison.ExpenseComparisonScreen
import com.breckneck.debtbook.finance.comparison.compareExpenses
import com.breckneck.debtbook.finance.comparison.expenseRanges
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Rule
import org.junit.Test
import java.util.Date

class ExpenseComparisonScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val data = listOf(
        FinanceCategoryWithFinances(
            FinanceCategory(1, "Bistro", FinanceCategoryState.EXPENSE, "#FFFFFF", 0x2615),
            financeList = mutableListOf(
                Finance(1, 20.toBigDecimal(), Date(0), "Coffee", 1, "USD", "2026-03-28"),
                Finance(2, 10.toBigDecimal(), Date(0), "Tea", 1, "USD", "2026-02-28"),
            ),
        ),
    )

    @Test fun revokingAccessClosesTheSheetAndDoesNotRestoreItOnRenewal() {
        val paid = compareExpenses(data, "USD", expenseRanges("2026-03-31", false), subscribed = true)
        val state = mutableStateOf(ComparisonState.Ready(paid))
        compose.setContent {
            DebtBookTheme { ExpenseComparisonScreen(state.value, PaddingValues(0.dp), {}, {}) }
        }
        compose.onNodeWithText(context.getString(R.string.finance_comparison_shortened)).assertIsDisplayed()
        compose.onNodeWithText("Bistro").performScrollTo().performClick()
        compose.onNodeWithText("Coffee").assertIsDisplayed()
        compose.runOnIdle { state.value = ComparisonState.Ready(paid.copy(changes = null)) }
        compose.onNodeWithText("Coffee").assertDoesNotExist()
        compose.onNodeWithText("Bistro").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.finance_comparison_locked)).assertExists()
        compose.runOnIdle { state.value = ComparisonState.Ready(paid) }
        compose.onNodeWithText("Bistro").assertHasClickAction()
        compose.onNodeWithText("Coffee").assertDoesNotExist()
    }

    @Test fun missingMonthShowsTheRecordedTotalWithoutSuggestingAnIncrease() {
        val report = compareExpenses(data, "USD", expenseRanges("2026-04-29", false), subscribed = true)
        compose.setContent {
            DebtBookTheme { ExpenseComparisonScreen(ComparisonState.Ready(report), PaddingValues(0.dp), {}, {}) }
        }
        compose.onNodeWithText(context.getString(R.string.finance_comparison_empty, "USD")).assertIsDisplayed()
        compose.onNodeWithText(20.toBigDecimal().financeMoney("USD")).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.finance_comparison_difference, "USD")).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.finance_comparison_categories)).assertDoesNotExist()
    }
}
