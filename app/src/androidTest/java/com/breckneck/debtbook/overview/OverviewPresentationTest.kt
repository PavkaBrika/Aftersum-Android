package com.breckneck.debtbook.overview

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.label
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.deptbook.domain.util.FinanceInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OverviewPresentationTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val greeting = Greeting(DayPart.DAY, 0)

    @Test fun loadingKeepsTheTitleAndDelaysTheProgressBar() {
        val state = mutableStateOf(OverviewState(greeting = greeting))
        val progress = compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DebtBookTheme {
                OverviewScreen(state.value, PaddingValues(), false, 0, {}, {}, {}, {})
            }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("bubbleRootTitle").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.loading)).assertDoesNotExist()
        progress.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(200)
        progress.assertIsDisplayed()
        state.value = state.value.copy(failed = true)
        compose.mainClock.advanceTimeBy(100)
        progress.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.form_retry)).assertIsEnabled()
        compose.onNodeWithTag("bubbleRootTitle").assertIsDisplayed()
    }

    @Test fun dayAndCumulativeAreSideBySideWithoutMovingTheChart() {
        val data = OverviewData(overviewExample(Example.FINANCE), demoDay, "RUB")
        compose.setContent { DebtBookTheme { FinanceCard(data, {}, {}) } }
        val chart = compose.onNodeWithTag("overviewChart")
        val bounds = chart.fetchSemanticsNode().boundsInRoot
        chart.performTouchInput { click(centerRight) }
        val amounts = listOf(470, 5850).map {
            compose.onAllNodesWithText(it.toBigDecimal().financeMoney("RUB")).onFirst()
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertEquals(amounts.first().center.y, amounts.last().center.y, 2f)
        assertTrue(amounts.first().right < amounts.last().left)
        assertTrue(amounts.last().bottom < bounds.top)
        assertEquals(bounds, chart.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("overviewPeriod").assertHasClickAction()
        chart.performTouchInput { click(centerLeft) }
        assertEquals(bounds, chart.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun periodAndCurrencyChangesExposeOnlyTheNewChart() {
        val snapshot = overviewExample(Example.FINANCE)
        val data = mutableStateOf(OverviewData(snapshot, demoDay, "RUB"))
        compose.mainClock.autoAdvance = false
        compose.setContent { DebtBookTheme { FinanceCard(data.value, {}, {}) } }
        fun checkPeriod() {
            val range = data.value.range
            val period = FinancePeriod(FinanceInterval.DATE_RANGE, range.start, range.end)
            compose.onNodeWithTag("overviewPeriod")
                .assert(hasText(period.label(context.regionalDateLocale()))).assertHasClickAction()
            compose.onNodeWithTag("overviewChart").assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(data.value.spending.lastIndex.toFloat(),
                        0f..data.value.spending.lastIndex.toFloat(), data.value.spending.lastIndex - 1)))
        }
        checkPeriod()
        val week = OverviewRange(demoDay.shiftDays(-6), demoDay, PeriodChoice.WEEK)
        data.value = OverviewData(snapshot, demoDay, "RUB", week)
        compose.mainClock.advanceTimeBy(80)
        checkPeriod()
        compose.mainClock.advanceTimeBy(300)
        data.value = OverviewData(snapshot, demoDay, "RUB", week, "USD")
        compose.mainClock.advanceTimeBy(80)
        checkPeriod()
        compose.mainClock.advanceTimeBy(300)
        checkPeriod()
    }

    @Test fun repaidLoanReleasesSpaceOnlyAfterReturningToTheOverview() {
        val book = overviewExample(Example.DEBTS)
        val current = mutableStateOf(OverviewData(book, demoDay, "RUB"))
        val active = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DebtBookTheme {
                OverviewScreen(OverviewState(current.value, greeting = greeting), PaddingValues(),
                    active.value, 0, {}, {}, {}, {})
            }
        }
        fun nextTop() = compose.onNodeWithText("Софья Миронова").fetchSemanticsNode().boundsInRoot.top
        val before = nextTop()
        active.value = false
        val payment = book.rows.single { it.repaymentOfId == 2 }.copy(
            id = 100, operationId = "overview-full-payment", sum = (-12400).toBigDecimal())
        current.value = OverviewData(OverviewSnapshot(book.people, book.rows + payment, book.journal,
            book.goals, book.finances), demoDay, "RUB")
        compose.mainClock.advanceTimeBy(400)
        assertEquals(before, nextTop(), 1f)
        active.value = true
        compose.mainClock.advanceTimeBy(110)
        val midway = nextTop()
        compose.mainClock.advanceTimeBy(300)
        assertTrue("Expected a gradual collapse, got $before, $midway, ${nextTop()}",
            midway < before && midway > nextTop())
        compose.onNodeWithText("Анна Соколова").assertDoesNotExist()
    }

    @Test fun emptyRangeKeepsTheGraphAndHidesTheTable() {
        val empty = OverviewRange("2026-10-01", "2026-10-02", PeriodChoice.CUSTOM)
        val data = OverviewData(overviewExample(Example.FINANCE), demoDay, "RUB", empty)
        compose.setContent { DebtBookTheme { FinanceCard(data, {}, {}) } }
        compose.onNodeWithTag("overviewChart").assertIsDisplayed()
        compose.onNodeWithText("RUB").assertHasClickAction()
        compose.onNodeWithText(context.getString(R.string.settings_currency)).assertDoesNotExist()
    }
}
