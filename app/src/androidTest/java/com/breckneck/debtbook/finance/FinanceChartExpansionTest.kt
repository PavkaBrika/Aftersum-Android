package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntryScreen
import com.breckneck.debtbook.core.ui.components.bubbleBalancePalette
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.main.AnalyticsChart
import com.breckneck.debtbook.finance.main.CategoryTotal
import com.breckneck.debtbook.finance.main.FinanceSummaryChart
import com.breckneck.debtbook.finance.main.FinanceTotals
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.text.NumberFormat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FinanceChartExpansionTest {
    @get:Rule val compose = createComposeRule()
    private val tracking = FinanceTracking(EntryAnalytics(false) { _, _ -> }, EntryScreen.FINANCE_ANALYTICS, false, mutableListOf())

    @Test fun reportKeepsItsSizeAndHasNoNavigationButton() {
        val amount = 60.toBigDecimal()
        val category = FinanceCategory(name = "Salary QA", state = FinanceCategoryState.INCOME, color = "#C5E1A5", image = 0x1F4B5)
        val totals = FinanceTotals(listOf(CategoryTotal(category, amount, 100.toBigDecimal())), amount)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { DebtBookTheme { AnalyticsChart(totals, "RUB", tracking, {}) } }
        val chart = compose.onNode(hasText(context.getString(R.string.finance_category_shares)))
        chart.assertHasNoClickAction()
        val before = chart.fetchSemanticsNode().boundsInRoot
        chart.performTouchInput { click(center) }
        assertEquals(before, chart.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription(context.getString(R.string.finance_next_sector)).assertDoesNotExist()
    }

    @Test fun reportShowsTheWholePeriodAndResetsSelectionForNewDates() {
        fun row(id: Int, value: String) = CategoryTotal(
            FinanceCategory(id, "Category $id", FinanceCategoryState.INCOME, "#C5E1A5", 65),
            value.toBigDecimal(), value.toBigDecimal(),
        )
        val sets = listOf(listOf(row(1, "87.5"), row(2, "12.5")), listOf(row(3, "90"), row(2, "10")))
        val month = androidx.compose.runtime.mutableIntStateOf(0)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            DebtBookTheme {
                androidx.compose.runtime.key(month.intValue) {
                    AnalyticsChart(FinanceTotals(sets[month.intValue], 100.toBigDecimal()), "RUB", tracking, {})
                }
            }
        }
        fun sector(id: Int) = compose.onNode(hasText("Category $id") and hasText(context.getString(R.string.finance_category_shares)))
        val total = hasText(context.getString(R.string.revenues)) and hasText(context.getString(R.string.finance_category_shares))
        compose.onNode(total).assertIsDisplayed().performTouchInput {
            click(Offset(center.x - height * .14f, center.y - height * .32f))
        }
        sector(2).assertIsDisplayed()
        compose.runOnIdle { month.intValue = 1 }
        compose.onNode(total).assertIsDisplayed()
        sector(2).assertDoesNotExist()
    }

    @Test fun aMarkerSelectsAndClearsTheOnePercentSector() {
        fun row(id: Int, name: String, amount: Int) = CategoryTotal(
            FinanceCategory(id, name, FinanceCategoryState.INCOME, "#C5E1A5", 65),
            amount.toBigDecimal(), amount.toBigDecimal(),
        )
        val totals = FinanceTotals(listOf(row(1, "Salary QA", 99), row(2, "Other QA", 1)), 100.toBigDecimal())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { DebtBookTheme { AnalyticsChart(totals, "RUB", tracking, {}) } }
        val shares = hasText(context.getString(R.string.finance_category_shares))
        val marker = compose.onNodeWithTag("financeMarker-2")
        marker.assertIsDisplayed().performClick().assertIsSelected()
        compose.onNode(shares and hasText("Other QA")).assertIsDisplayed()
        marker.performClick()
        compose.onNode(shares and hasText(context.getString(R.string.revenues))).assertIsDisplayed()
    }

    @Test fun tapInspectsTheSectorAndNextCanReachANarrowSector() {
        fun row(id: Int, name: String, amount: Int) = CategoryTotal(
            FinanceCategory(id, name, FinanceCategoryState.INCOME, "#C5E1A5", 0x1F4B5),
            amount.toBigDecimal(),
            amount.toBigDecimal(),
        )
        val totals = FinanceTotals(listOf(row(1, "Salary QA", 66), row(2, "Gifts QA", 33), row(3, "Interest QA", 1)), 100.toBigDecimal())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shares = hasText(context.getString(R.string.finance_category_shares)) and hasClickAction()
        val chart = compose.onNode(shares)

        compose.setContent {
            DebtBookTheme {
                FinanceSummaryChart(
                    totals, bubbleBalancePalette(), expanded = true, expansion = 1f,
                    onToggle = {}, modifier = Modifier.size(248.dp),
                )
            }
        }

        chart.assertIsDisplayed()
        compose.onNode(shares and hasText("Salary QA")).assertDoesNotExist()
        fun assertSector(name: String, share: Double) {
            compose.onNode(shares and hasText(name) and hasText(NumberFormat.getPercentInstance().format(share)))
                .assertIsDisplayed()
        }
        chart.performTouchInput { click(Offset(width * .92f, center.y)) }
        assertSector("Salary QA", .66)
        chart.performTouchInput { click(Offset(width * .08f, center.y)) }
        assertSector("Gifts QA", .33)
        compose.onNodeWithContentDescription(context.getString(R.string.finance_next_sector)).performClick()
        assertSector("Interest QA", .01)
    }
}
