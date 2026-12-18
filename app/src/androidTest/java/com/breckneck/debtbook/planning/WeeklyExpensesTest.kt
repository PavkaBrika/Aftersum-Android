package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.debtbook.finance.comparison.expenseRanges
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.util.LedgerDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeeklyExpensesTest : PlanningJourney() {
    override val weeklyFeed = true

    @Test fun previousCompletedWeekShowsBothListsAndLeavesTheBookUnchanged() {
        val ranges = expenseRanges(today, true)
        val data = fixture()
        fun entry(id: Int, date: String, sum: Int, label: String, category: Int = 1) = Finance(
            id, sum.toBigDecimal(), requireNotNull(LedgerDate.localDate(date)), label, category, "RUB", date,
        )
        repo.replaceAllAppData(data.copy(financeList = data.financeList + listOf(
            entry(11, ranges.previous.start, 800, "Два обеда"),
            entry(12, ranges.previous.endInclusive, 6400, "Продукты на неделю", 2),
            entry(13, ranges.current.start, 800, "Обеды"),
            entry(14, ranges.current.endInclusive, 1600, "Праздничный ужин"),
            entry(15, ranges.current.endInclusive, 6000, "Продукты", 2),
        )))
        val original = repo.getAllAppData().financeList
        fun open(paid: Boolean) {
            settings(legacyPlus = paid)
            tab("finances")
            node(hasText(str(R.string.expenses)) and hasClickAction()).performClick()
            val recap = node(hasTestTag("weeklyRecap")).centerIn(node(hasTestTag("financeFeed-EXPENSE")))
            if (!paid) capture("weekly-entry")
            recap.performClick()
            compose.awaitRoute("FinanceComparison")
            node(hasText("+" + rub(1200)))
            node(hasText(rub(8400)))
            node(hasText(rub(7200)))
        }
        open(false)
        if (BuildConfig.PLUS_ENABLED) {
            scrollTo(hasText(str(R.string.plus_plans)))
            text(R.string.finance_comparison_locked).assertIsDisplayed()
            compose.onNodeWithText("Кафе").assertDoesNotExist()
            capture("weekly-free")
            act(R.string.plus_plans)
            compose.awaitRoute("Plus")
            text(R.string.weekly_benefit)
            capture("weekly-plus")
            back()
            compose.awaitRoute("FinanceComparison")
            back()
            compose.awaitRoute("Finances")
            open(true)
        } else {
            compose.onNodeWithText(str(R.string.finance_comparison_locked)).assertDoesNotExist()
        }
        val cafe = hasText("Кафе") and hasText("+" + rub(1600))
        scrollTo(cafe)
        node(cafe).assertIsDisplayed()
        capture("weekly")
        act("Кафе")
        node(hasText("Праздничный ужин"))
        val sheet = hasScrollToIndexAction() and hasAnyAncestor(isDialog())
        if (compose.onAllNodes(sheet).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(sheet).performTouchInput { swipeUp() }
        }
        node(hasText("Два обеда")).assertIsDisplayed()
        compose.onNodeWithText("Кофемашина в кафе").assertDoesNotExist()
        capture("weekly-details")
        assertEquals(original, repo.getAllAppData().financeList)
    }
}
