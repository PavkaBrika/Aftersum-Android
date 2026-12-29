package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.main.FinanceAnalyticsScreen
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.FinanceSummary
import com.breckneck.debtbook.finance.main.analyticsWeeks
import com.breckneck.debtbook.finance.main.summarizeFinances
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FinanceChartEventsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun repeatedMarkersAndWeeksShareImpressionsButEachAcceptedTapHasItsOwnSource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val period = FinancePeriod(FinanceInterval.MONTH, "2026-12-01")
        val direction = FinanceCategoryState.EXPENSE
        val data = (1..16).map { id ->
            val amount = if (id == 1) 85000 else 1000
            FinanceCategoryWithFinances(
                FinanceCategory(id, "Category $id", direction, "#C5E1A5", 0x1F34F),
                financeList = mutableListOf(Finance(id, amount.toBigDecimal(), Date(0), null, id, "RUB", period.day)),
            )
        }
        val selection = summarizeFinances(data, "RUB", period)
        val state = FinanceSummary("RUB", direction, period, selection)
        val weeks = analyticsWeeks(period, selection)
        val active = mutableStateOf(false)
        val visit = mutableIntStateOf(0)
        val events = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val analytics = EntryAnalytics(true) { name, parameters -> events += name to parameters }
        val opened = mutableListOf<Int>()
        compose.setContent {
            DebtBookTheme {
                key(visit.intValue) {
                    FinanceAnalyticsScreen(
                        state, PaddingValues(0.dp), onBack = {}, retry = {}, onStep = {}, onPeriod = {},
                        weeks = weeks, analytics = analytics, active = active.value,
                    ) { category, _ -> opened += category.id }
                }
            }
        }
        val screen = mapOf("screen" to "finance_analytics")
        fun action(name: String, placement: String? = null) = buildMap {
            putAll(screen)
            put("action", name)
            if (placement != null) put("placement", placement)
        }
        fun click(tag: String) = compose.onNodeWithTag(tag).scrollIntoViewIfNeeded().performClick()
        fun toggle(description: Int) = compose.onNodeWithContentDescription(context.getString(description)).performClick()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            active.value = true
        }
        compose.runOnIdle {
            assertTrue(events.none { it.second["placement"] == "marker" || it.second["action"] == "select_week" })
        }
        click("financeSmallGroup")
        click("financeMarker-16")
        click("financeGroupHistory")
        compose.runOnIdle {
            assertEquals(listOf(16), opened)
            active.value = false
        }
        compose.runOnIdle { active.value = true }
        click("financeMarker-16")
        click("financeSmallGroup")
        toggle(R.string.finance_chart_weekly)
        click("financeWeek-2026-12-01")
        click("financeWeek-2026-12-01")
        click("financeWeek-2026-12-01")
        click("financeWeekReset")
        toggle(R.string.finance_chart_ring)
        val presses = listOf(
            action("expand_categories", "button"), action("select_category", "marker"),
            action("view_category", "group"), action("clear_category", "marker"),
            action("collapse_categories", "header"), action("show_weekly_chart"),
            action("select_week"), action("clear_week", "bar"),
            action("select_week"), action("clear_week", "button"), action("show_ring_chart"),
        )
        compose.runOnIdle {
            assertEquals(listOf("screen_shown" to screen), events.filter { it.first == "screen_shown" })
            assertEquals(presses.map { "action_pressed" to it }, events.filter { it.first == "action_pressed" })
            val shown = events.filter { it.first == "action_shown" }.map { it.second }
            assertEquals(shown.distinct(), shown)
            for (item in presses + action("expand_categories", "ring")) {
                assertTrue("Missing $item in $shown", item in shown)
            }
            visit.intValue++
        }
        compose.runOnIdle { assertEquals(2, events.count { it == "screen_shown" to screen }) }
    }
}
