package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import org.junit.Assert.*
import org.junit.Test

class LoanChecksTest : PlanningJourney() {
    @Test fun scheduleAndRecordTwoPaymentsFromTheQueue() {
        settings()
        tab("debts")
        act(R.string.loan_checks)
        compose.awaitRoute("LoanChecks")
        if (BuildConfig.PLUS_ENABLED) {
            text(R.string.checks_locked)
            back()
            settings(legacyPlus = true)
            tab("debts")
            act(R.string.loan_checks)
            compose.awaitRoute("LoanChecks")
        } else {
            compose.onNodeWithText(str(R.string.checks_locked)).assertDoesNotExist()
        }
        node(hasText("Анна Соколова") and hasText(rub(12400)))
        compose.onNodeWithText("Михаил Орлов").assertDoesNotExist()
        act(R.string.checks_schedule)
        act(android.R.string.ok)
        text(R.string.checks_later)
        capture("check-later")
        back()
        compose.awaitRoute("Debts")
        act(R.string.loan_checks)
        compose.awaitRoute("LoanChecks")
        text(R.string.checks_later)
        val deferred = repo.getAllAppData()
        assertEquals(day(1), deferred.loanChecks.single().day)
        assertEquals(today, deferred.debtList.single { it.id == 2 }.dueDay)
        scrollTo(hasText(str(R.string.checks_now)))
        act(R.string.checks_now)
        compose.waitUntil(8000) { repo.getAllAppData().loanChecks.isEmpty() }
        act(R.string.debt_repay)
        node(hasTestTag("repaymentAmountInput")).performTextReplacement("2400")
        capture("check-preview")
        node(hasTestTag("repaymentSaveButton")).performClick()
        node(hasText("Анна Соколова") and hasText(rub(10000)))
        compose.waitUntil(8000) { compose.onAllNodesWithTag("repaymentSaveButton").fetchSemanticsNodes().isEmpty() }
        capture("check-paid")
        act(R.string.checks_draft)
        val message = node(hasText(rub(10000), substring = true) and hasAnyAncestor(isDialog()))
        message.assertTextContains(rub(10000), substring = true)
        compose.onNode(hasText("Анна", substring = true) and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNode(hasText("Доставка", substring = true) and hasAnyAncestor(isDialog())).assertDoesNotExist()
        capture("check-draft")
        act(R.string.checks_copy)
        compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        act(R.string.debt_repay)
        node(hasTestTag("repaymentFullButton")).performClick()
        node(hasTestTag("repaymentSaveButton")).performClick()
        text(R.string.checks_empty)
        val result = repo.getAllAppData()
        assertEquals(2, result.debtList.count { it.repaymentOfId == 2 })
        assertEquals(deferred.financeList, result.financeList)
    }
}
