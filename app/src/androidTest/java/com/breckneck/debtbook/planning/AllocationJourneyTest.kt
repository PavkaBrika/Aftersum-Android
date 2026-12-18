package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.subscription.DebugSubscriptionAccess
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.DebtDomain
import org.junit.Assert.*
import org.junit.Test

class AllocationJourneyTest : PlanningJourney() {
    override fun initialData(): AppDataLists {
        val original = fixture()
        val loans = listOf(
            DebtDomain(2, 3000.toBigDecimal(), 2, "Детали", day(-14), dueDay = day(3), recordedAsLoan = true),
            DebtDomain(3, 1500.toBigDecimal(), 2, "Первый выезд", day(-7), recordedAsLoan = true),
            DebtDomain(4, 1500.toBigDecimal(), 2, "Второй выезд", day(-5), recordedAsLoan = true),
            DebtDomain(5, (-500).toBigDecimal(), 2, "Встречный", day(-3), recordedAsLoan = true),
            DebtDomain(6, 500.toBigDecimal(), 2, "Ранняя запись", day(-30)),
        )
        return original.copy(
            humanList = listOf(original.humanList.last().copy(sumDebt = 6000.toBigDecimal())),
            debtList = loans,
        )
    }

    private fun begin() {
        DebugSubscriptionAccess(context).setActive(false)
        tab("debts")
        node(hasTestTag("person-2")).centerIn(node(hasTestTag("peopleList"))).performClick()
        compose.awaitRoute("DebtPerson")
        node(hasTestTag("openAllocation")).centerIn(node(hasTestTag("personHistory"))).performClick()
        compose.awaitRoute("AllocateRepayment")
        node(hasTestTag("allocationTotal")).performTextReplacement("3000")
        hideKeyboard()
        compose.onAllNodes(hasTestTag("allocationLoan-5") or hasTestTag("allocationLoan-6")).assertCountEquals(0)
    }

    private fun item(tag: String): SemanticsNodeInteraction {
        val matcher = hasTestTag(tag)
        // A pinned footer restores its button after the IME animation. It is never a list item.
        val pinned = hasTestTag("allocationProgress") and !hasAnyAncestor(hasTestTag("allocationList"))
        if (tag == "saveAllocation" && compose.onAllNodes(pinned).fetchSemanticsNodes().isNotEmpty()) {
            return node(matcher).assertIsDisplayed()
        }
        if (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            node(hasTestTag("allocationList")).performScrollToNode(matcher)
        }
        val found = node(matcher)
        return if (hasAnyAncestor(hasTestTag("allocationList")).matches(found.fetchSemanticsNode())) {
            found.centerIn(node(hasTestTag("allocationList")))
        } else found.assertIsDisplayed()
    }

    private fun toggle(id: Int) {
        item("allocationLoan-$id").performTouchInput { click() }
        compose.waitForIdle()
    }

    private fun change(id: Int, amount: String) {
        item("allocationPart-$id").performTextReplacement(amount)
        hideKeyboard()
    }

    @Test fun twoVisitsArePaidWithoutApplyingTheTransferToTheParts() {
        begin()
        item("saveAllocation").assertIsNotEnabled()
        item("allocationLoan-4").assertIsOff()
        item("allocationLoan-3").assertIsOff()
        toggle(4)
        item("allocationProgress")
        text(R.string.allocation_left)
        item("saveAllocation").assertIsNotEnabled()
        toggle(3)
        change(3, "1450")
        item("saveAllocation").assertIsNotEnabled()
        text(R.string.allocation_left)
        toggle(2)
        change(2, "100")
        item("saveAllocation").assertIsNotEnabled()
        text(R.string.allocation_excess)
        toggle(2)
        item("allocationPart-3").performTouchInput { click() }.assertIsFocused()
        // The platform keyboard resizes the list outside Compose's test clock. Let the
        // window settle before centering the next row, even with a hardware keyboard.
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(350, 4_000)
        item("allocationFull-3").assertIsEnabled().performTouchInput { click() }
        item("allocationPart-3").assertTextContains("1500")
        item("saveAllocation").assertIsEnabled()
        text(R.string.allocation_match)
        item("allocationLoan-4")
        capture("allocation")
        item("saveAllocation").performClick()
        compose.awaitRoute("DebtPerson")
        val history = node(hasTestTag("personHistory"))
        history.performScrollToNode(hasTestTag("openDebtsTab"))
        compose.onNodeWithTag("openAllocation").assertDoesNotExist()
        history.performScrollToNode(hasTestTag("record-2"))
        node(hasTestTag("record-2")).centerIn(history)
        capture("allocation-result")
        val after = repo.getAllAppData()
        assertEquals(0, after.humanList.single().sumDebt.compareTo(3000.toBigDecimal()))
        val payments = after.debtList.filter { it.repaymentOfId != null }
        assertEquals(2, payments.size)
        assertEquals(setOf(3, 4), payments.map { it.repaymentOfId }.toSet())
        assertTrue(payments.all { it.date == today && it.sum.compareTo((-1500).toBigDecimal()) == 0 })
    }

    @Test fun staleBalanceClearsSelectionsAndAsksForASecondConfirmation() {
        begin()
        toggle(3)
        toggle(2)
        change(2, "3001")
        item("saveAllocation").assertIsNotEnabled()
        item("allocationPart-2")
        text(R.string.allocation_exceeds)
        change(2, "1500")
        item("saveAllocation").assertIsEnabled()
        val copy = repo.getAllAppData()
        repo.replaceAllAppData(copy.copy(
            humanList = listOf(copy.humanList.single().copy(sumDebt = 5500.toBigDecimal())),
            debtList = copy.debtList.map { if (it.id == 2) it.copy(sum = 2500.toBigDecimal()) else it },
        ))
        item("saveAllocation").performClick()
        text(R.string.allocation_changed)
        item("saveAllocation").assertIsNotEnabled()
        assertEquals(5, repo.getAllAppData().debtList.size)
        item("allocationLoan-3").assertIsOff()
        item("allocationLoan-2").assertIsOff()
        toggle(2)
        item("allocationPart-2").assertTextContains("2500")
        change(2, "1500")
        toggle(3)
        item("saveAllocation").assertIsEnabled().performClick()
        compose.awaitRoute("DebtPerson")
        assertEquals(setOf(2, 3), repo.getAllAppData().debtList.mapNotNull { it.repaymentOfId }.toSet())
    }
}
