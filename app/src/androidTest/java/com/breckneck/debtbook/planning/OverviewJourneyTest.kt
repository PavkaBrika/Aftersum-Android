package com.breckneck.debtbook.planning

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.label
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.monthToDate
import com.breckneck.deptbook.domain.util.FinanceInterval
import org.junit.Assert.assertEquals
import org.junit.Test

class OverviewJourneyTest : PlanningJourney() {
    private fun openRow(tag: String) {
        val target = hasTestTag(tag)
        scrollTo(target)
        if (tag == "overviewExpenses") {
            // The last card can first appear behind the floating tabs. Bring it above them.
            node(hasTestTag("overviewList")).performTouchInput { swipeUp() }
            val card = node(target).fetchSemanticsNode().boundsInWindow
            val tabs = node(hasTestTag("bubbleBottomBar-overview")).fetchSemanticsNode().boundsInWindow
            check(card.bottom <= tabs.top) { "Last card overlaps tabs: $card, $tabs" }
            capture(if (compose.onAllNodes(hasText(rub(4610))).fetchSemanticsNodes().isEmpty()) "overview-eur" else "overview-expenses")
        }
        node(target).assertIsDisplayed().performClick()
    }

    @Test fun partialPaymentKeepsTheLoanFirstAndFullPaymentPromotesTheNextLoan() {
        subscription(false)
        val original = fixture().copy(expenseLimits = listOf(
            ExpenseLimit(2, "RUB", 5000.toBigDecimal(), selected = true),
            ExpenseLimit(1, "RUB", 800.toBigDecimal()),
        ))
        repo.replaceAllAppData(original)
        tab("overview")
        node(hasText("Билеты") and hasText(rub(4200)))
        node(hasText(str(R.string.limit_left, rub(1350))))
        listOf(
            "overview" to R.string.overview_title,
            "finances" to R.string.finances,
            "debts" to R.string.debts,
            "goals" to R.string.goals,
            "settings" to R.string.settings,
        ).forEach { (key, title) ->
            val label = str(title)
            node(hasTestTag("bottomTab-$key")).assert(hasText(label) or hasContentDescription(label))
        }
        capture("overview-free")
        subscription(true)
        tab("overview")
        node(hasText(str(R.string.limit_over, rub(160))))
        capture("overview")
        act("Кафе")
        compose.awaitRoute("FinanceLimits")
        node(hasText("Кофемашина в кафе"))
        act(R.string.back)
        compose.awaitRoute("Overview")

        fun pay(amount: String?, count: Int) {
            openRow("overviewLoan-1")
            compose.awaitRoute("DebtPerson")
            if (count == 2) {
                val history = node(hasTestTag("debtActionList"))
                history.performScrollToNode(hasText(rub(1200)))
                history.performScrollToIndex(0)
            }
            node(hasTestTag("repaymentButton")).performClick()
            if (amount == null) node(hasTestTag("repaymentFullButton")).performClick()
            else node(hasTestTag("repaymentAmountInput")).performTextReplacement(amount)
            node(hasTestTag("repaymentSaveButton")).performClick()
            compose.waitUntil(8000) { repo.getAllAppData().debtList.count { it.repaymentOfId == 1 } == count }
            compose.waitUntil(8000) { compose.onAllNodesWithTag("repaymentSaveButton").fetchSemanticsNodes().isEmpty() }
            back()
            compose.awaitRoute("Overview")
        }
        pay("1200", 1)
        node(hasTestTag("overviewLoan-1") and hasText(rub(3000)))
        scrollTo(hasTestTag("overview-NEGATIVE"))
        node(hasTestTag("overview-NEGATIVE") and hasText(rub(3000)))
        pay(null, 2)
        node(hasTestTag("overviewLoan-2") and hasText(rub(12400)))
        compose.onNodeWithTag("overviewLoan-1").assertDoesNotExist()
        compose.recreateLauncherActivity()
        node(hasTestTag("overviewLoan-2") and hasText(rub(12400)))
        val result = repo.getAllAppData()
        assertEquals(original.financeList, result.financeList)
        assertEquals(original.goalList, result.goalList)
    }

    @Test fun entriesOpenTheirOwnCurrencyPeriodGoalAndDirection() {
        tab("finances")
        act(R.string.revenues)
        tab("overview")
        node(hasText("Билеты"))
        openRow("overviewGoal")
        compose.awaitRoute("GoalDetails")
        scrollTo(hasText(str(R.string.goal_calculate_contribution)))
        act(R.string.goal_calculate_contribution)
        text(R.string.goal_monthly_contribution)
        back()
        back()
        compose.awaitRoute("Overview")
        openRow("overview-NEGATIVE")
        compose.awaitRoute("Debts")
        node(hasTestTag("person-1"))
        compose.onNodeWithTag("person-2").assertDoesNotExist()
        back()
        compose.awaitRoute("Overview")
        openRow("overview-POSITIVE")
        compose.awaitRoute("Debts")
        node(hasTestTag("person-2"))
        compose.onNodeWithTag("person-1").assertDoesNotExist()
        tab("overview")
        openRow("overviewExpenses")
        compose.awaitRoute("Finances")
        val month = FinancePeriod(FinanceInterval.DATE_RANGE, monthToDate(today).start, today)
        node(hasText(month.label(context.regionalDateLocale())) and hasClickAction())
        node(hasText(str(R.string.expenses)) and isSelected())
        node(hasText(rub(4610)))
        back()
        compose.awaitRoute("Overview")
        scrollTo(hasText("RUB") and hasClickAction())
        act("RUB")
        compose.awaitRoute("Currencies")
        act(R.string.eur)
        compose.awaitRoute("Overview")
        node(hasText("EUR") and hasClickAction())
        compose.recreateLauncherActivity()
        node(hasText("EUR") and hasClickAction())
        compose.onNodeWithTag("overviewLoan-1").assertDoesNotExist()
        openRow("overviewExpenses")
        compose.awaitRoute("Finances")
        node(hasText("EUR") and hasClickAction())
        node(hasText(0.toBigDecimal().financeMoney("EUR")))
        tab("goals")
        tab("finances")
        node(hasText("RUB") and hasClickAction())
        node(hasText(str(R.string.revenues)) and isSelected())
        tab("overview")
        node(hasText("EUR") and hasClickAction())
    }

    @Test fun emptyBookOpensAllFormsAndAcceptsFirstLoan() {
        tab("settings")
        repo.replaceAllAppData(fixture().copy(
            humanList = emptyList(), debtList = emptyList(), financeList = emptyList(), goalList = emptyList(),
        ))
        tab("overview")
        text(R.string.overview_start)
        capture("overview-empty")
        act(R.string.goal_create)
        compose.awaitRoute("GoalForm")
        act(R.string.back)
        compose.awaitRoute("Overview")
        act(R.string.finance_add_expense)
        compose.awaitRoute("FinanceForm")
        act(R.string.back)
        compose.awaitRoute("Overview")
        act(R.string.first_entry_add_debt)
        compose.awaitRoute("DebtForm")
        node(hasTestTag("debtSumEditText")).performTextReplacement("120")
        node(hasTestTag("humanNameEditText")).performScrollTo().performTextReplacement("Алексей")
        hideKeyboard()
        node(hasTestTag("setFinanceButton")).performSemanticsAction(SemanticsActions.OnClick)
        compose.awaitRoute("DebtPerson")
        back()
        compose.awaitRoute("Overview")
        node(hasText(rub(120)))
    }
}
