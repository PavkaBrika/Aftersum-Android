package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.deptbook.domain.model.ExpenseLimit
import org.junit.Assert.*
import org.junit.Test

class FinancePlanningTest : PlanningJourney() {
    private fun open(item: Int, name: String) {
        act(R.string.csv_finance_menu)
        act(item)
        compose.awaitRoute(name)
    }

    @Test fun freeLimitPaidLimitsAndChoiceOnExpiry() {
        subscription(false)
        tab("finances")
        act(R.string.expenses)
        fun add(name: String, value: String) {
            act(str(R.string.limit_add, "RUB"))
            act(name)
            input(R.string.limit_plan, value)
            act(R.string.save)
            compose.waitForIdle()
        }
        open(R.string.limits_title, "FinanceLimits")
        add("Продукты", "5000")
        node(hasText(str(R.string.limit_left, rub(1350))))
        text(R.string.limits_more)
        hideKeyboard()
        checkOffer(R.string.plus_limits, "limits", "FinanceLimits")
        act(R.string.back)
        compose.awaitRoute("Finances")
        subscription(true)
        tab("finances")
        open(R.string.limits_title, "FinanceLimits")
        add("Кафе", "800")
        node(hasText(str(R.string.limit_over, rub(160))))
        capture("limits")
        act("Кафе")
        node(hasText("Кофемашина в кафе"))
        capture("limit-detail")
        act(R.string.limit_edit)
        input(R.string.limit_plan, "2400")
        act(R.string.save)
        node(hasText(rub(1440)))
        back()
        node(hasText(str(R.string.limit_left, rub(1440))))
        back()
        subscription(false)
        tab("finances")
        open(R.string.limits_title, "FinanceLimits")
        text(R.string.limit_choose)
        act("Продукты · RUB")
        node(hasText(str(R.string.limit_left, rub(1350))))
        compose.onNodeWithText(str(R.string.limit_left, rub(1440))).assertDoesNotExist()
        assertEquals(2, repo.getAllAppData().expenseLimits.size)
    }

    @Test fun aNewExpenseReducesTheLimitAndSurvivesLimitRemoval() {
        subscription(false)
        repo.replaceAllAppData(fixture().copy(expenseLimits = listOf(ExpenseLimit(1, "RUB", 2400.toBigDecimal()))))
        tab("finances")
        act(R.string.expenses)
        open(R.string.limits_title, "FinanceLimits")
        node(hasText(str(R.string.limit_left, rub(1440))))
        back()
        compose.awaitRoute("Finances")
        act(R.string.finance_add_expense)
        compose.awaitRoute("FinanceForm")
        input(R.string.sum, "600")
        hideKeyboard()
        act(R.string.category)
        node(hasText("Кафе") and hasClickAction() and !hasText(str(R.string.category))).performClick()
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        open(R.string.limits_title, "FinanceLimits")
        compose.recreateLauncherActivity()
        node(hasText(str(R.string.limit_left, rub(840))))
        act("Кафе")
        node(hasText(rub(600)) and hasClickAction())
        val entries = repo.getAllAppData().financeList
        assertEquals(5, entries.size)
        act(R.string.limit_delete)
        act(R.string.delete)
        text(R.string.limits_start)
        assertEquals(entries, repo.getAllAppData().financeList)
        assertTrue(repo.getAllAppData().expenseLimits.isEmpty())
    }

    @Test fun purchaseShowsTheCategoryOverrunWithoutChargingTheLimitAgainstCash() {
        subscription(true)
        repo.replaceAllAppData(fixture().copy(expenseLimits = listOf(
            ExpenseLimit(1, "RUB", 1800.toBigDecimal()),
            ExpenseLimit(2, "RUB", 5000.toBigDecimal()),
        )))
        val original = repo.getAllAppData()
        tab("finances")
        act(R.string.expenses)
        open(R.string.limits_title, "FinanceLimits")
        act("Кафе")
        act(R.string.limit_try_purchase)
        compose.awaitRoute("PurchaseCheck")
        input(R.string.purchase_balance, "18000")
        input(R.string.purchase_reserve, "8000")
        act(R.string.purchase_payday)
        act(android.R.string.ok)
        scrollTo(hasText(str(R.string.purchase_price)))
        input(R.string.purchase_price, "1000")
        hideKeyboard()
        scrollTo(hasText(str(R.string.purchase_no_save)))
        node(hasText(str(R.string.limit_over, rub(160))))
        node(hasText(rub(4800)))
        capture("purchase-limit")
        scrollTo(hasText(str(R.string.purchase_limit)))
        act(R.string.purchase_limit)
        act("Продукты")
        scrollTo(hasText(str(R.string.limit_left, rub(350))))
        node(hasText(rub(4800)))
        assertEquals(original, repo.getAllAppData())
        back()
        compose.awaitRoute("FinanceLimits")
        node(hasText(rub(840)))
    }

    @Test fun purchaseCheckRequiresAccessAndNeverCreatesTransactions() {
        subscription(false)
        tab("finances")
        act(R.string.expenses)
        open(R.string.purchase_check, "PurchaseCheck")
        text(R.string.purchase_locked)
        back()
        subscription(true)
        tab("finances")
        open(R.string.purchase_check, "PurchaseCheck")
        val before = repo.getAllAppData()
        input(R.string.purchase_balance, "18000")
        input(R.string.purchase_reserve, "8000")
        act(R.string.purchase_payday)
        act(android.R.string.ok)
        scrollTo(hasText("Михаил Орлов", substring = true))
        node(hasText("Михаил Орлов", substring = true))
        compose.onNodeWithText("Анна Соколова", substring = true).assertDoesNotExist()
        scrollTo(hasText(str(R.string.purchase_price)))
        input(R.string.purchase_price, "6500")
        hideKeyboard()
        scrollTo(hasText(rub(700)))
        text(R.string.purchase_shortfall)
        input(R.string.purchase_price, "1000")
        hideKeyboard()
        scrollTo(hasText(rub(4800)))
        scrollTo(hasText(str(R.string.purchase_no_save)))
        capture("purchase-check")
        assertEquals(before, repo.getAllAppData())
        act(R.string.back)
        compose.awaitRoute("Finances")
        open(R.string.purchase_check, "PurchaseCheck")
        text(R.string.purchase_balance)
        compose.onNodeWithText("18000").assertDoesNotExist()
    }
}
