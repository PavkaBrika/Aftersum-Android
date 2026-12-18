package com.breckneck.debtbook.planning

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.LoanCheck
import org.junit.Test

class OverviewJourneyTest : PlanningJourney() {
    private fun show(tag: String) {
        val list = node(hasTestTag("overviewList"))
        list.performScrollToNode(hasTestTag(tag))
        node(hasTestTag(tag)).centerIn(list)
    }

    @Test fun monthLimitAndChecksOpenTheirRecordsAndRespectPostponement() {
        settings(legacyPlus = true)
        val data = fixture().copy(expenseLimits = listOf(
            ExpenseLimit(1, "RUB", 800.toBigDecimal()), ExpenseLimit(2, "RUB", 7000.toBigDecimal()),
        ))
        repo.replaceAllAppData(data)
        tab("overview")
        show("overviewLimit")
        node(hasText(str(R.string.limit_over, rub(160)))).assertIsDisplayed()
        val list = node(hasTestTag("overviewList"))
        val bounds = list.fetchSemanticsNode().boundsInRoot
        val top = node(hasTestTag("overviewPlanning")).fetchSemanticsNode().boundsInRoot.top
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, top - bounds.top - bounds.height * .26f) }
        node(hasTestTag("overviewChecks")).assertIsDisplayed()
        node(hasTestTag("overviewLimit")).assertIsDisplayed()
        capture("overview-planning")
        show("overviewLimit")
        act("Кафе")
        compose.awaitRoute("FinanceLimits")
        node(hasText("Кофемашина в кафе"))
        back()
        compose.awaitRoute("Overview")
        show("overviewChecks")
        node(hasTestTag("overviewChecks")).performClick()
        compose.awaitRoute("LoanChecks")
        node(hasText("Анна Соколова"))
        repo.replaceAllAppData(data.copy(loanChecks = listOf(LoanCheck(2, day(1)))))
        back()
        compose.awaitRoute("Overview")
        show("overviewLimit")
        compose.onNodeWithTag("overviewChecks").assertDoesNotExist()
    }

    @Test fun savedLimitsAndChecksSurviveAChangeOfAccess() {
        settings()
        repo.replaceAllAppData(fixture().copy(expenseLimits = listOf(
            ExpenseLimit(1, "RUB", 800.toBigDecimal()), ExpenseLimit(2, "RUB", 5000.toBigDecimal()),
        )))
        tab("overview")
        show("overviewChecks")
        node(hasTestTag("overviewChecks")).performClick()
        compose.awaitRoute("LoanChecks")
        if (BuildConfig.PLUS_ENABLED) {
            checkOffer(R.string.plus_checks, "overview", "LoanChecks")
        } else {
            node(hasText("Анна Соколова"))
        }
        back()
        compose.awaitRoute("Overview")
        if (BuildConfig.PLUS_ENABLED) {
            show("overviewPlanning")
            act(R.string.limit_choose)
            compose.awaitRoute("FinanceLimits")
            act("Кафе · RUB")
            node(hasText(str(R.string.limit_over, rub(160))))
            back()
            compose.awaitRoute("Overview")
        } else {
            compose.onNodeWithText(str(R.string.limit_choose)).assertDoesNotExist()
        }
        show("overviewLimit")
        node(hasText(str(R.string.limit_over, rub(160))))
        org.junit.Assert.assertEquals(2, repo.getAllAppData().expenseLimits.size)
    }
}
