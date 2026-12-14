package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FinanceChartExpansionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun analyticsRingShrinksAndReopensAroundTheSameCenter() {
        val amount = 60.toBigDecimal()
        val category = FinanceCategory(name = "Salary QA", state = FinanceCategoryState.INCOME, color = "#C5E1A5", image = 0x1F4B5)
        val totals = FinanceTotals(listOf(CategoryTotal(category, amount, 100.toBigDecimal())), amount)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val shares = compose.onNode(hasText(context.getString(R.string.finance_category_shares)) and hasClickAction())
        compose.setContent { DebtBookTheme { AnalyticsChart(totals, "RUB") } }
        val open = shares.fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 232.dp.toPx() }, open.width, 1f)
        compose.mainClock.autoAdvance = false
        try {
            shares.performClick()
            compose.mainClock.advanceTimeBy(144)
            val closing = shares.fetchSemanticsNode().boundsInRoot
            compose.mainClock.advanceTimeBy(500)
            val closed = shares.fetchSemanticsNode().boundsInRoot
            assertTrue(closing.width > closed.width && closing.width < open.width)
            assertEquals(open.center.x, closed.center.x, 1f)
            shares.performClick()
            compose.mainClock.advanceTimeBy(144)
            val opening = shares.fetchSemanticsNode().boundsInRoot
            assertTrue(opening.width > closed.width && opening.width < open.width)
            compose.mainClock.advanceTimeBy(500)
            assertEquals(open, shares.fetchSemanticsNode().boundsInRoot)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun reportStartsWithTheLargestSectorAndReplacesSelectionForNewDates() {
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
                    AnalyticsChart(FinanceTotals(sets[month.intValue], 100.toBigDecimal()), "RUB")
                }
            }
        }
        fun sector(id: Int) = compose.onNode(hasText("Category $id") and hasClickAction())
        sector(1).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.finance_next_sector)).performClick()
        sector(2).assertIsDisplayed()
        compose.runOnIdle { month.intValue = 1 }
        sector(3).assertIsDisplayed()
        sector(2).assertDoesNotExist()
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
