package com.breckneck.debtbook.planning

import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.recreateLauncherActivity
import org.junit.Assert.*
import org.junit.Test

class OrderJourneyTest : PlanningJourney() {
    private fun open() {
        tab("finances")
        act(R.string.csv_finance_menu)
        act(R.string.orders_title)
        compose.awaitRoute("FinanceOrders")
    }

    private fun create(name: String) {
        act(R.string.orders_new)
        input(R.string.order_name, name)
        act(R.string.save)
        text(R.string.order_attach)
        node(hasText(name))
    }

    private fun attach(query: String, text: String) {
        act(R.string.order_attach)
        input(R.string.operation_keyword, query)
        act(text)
        compose.waitUntil(8000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun renamingAndDeletingAnOrderKeepsTheOriginalIncome() {
        val before = repo.getAllAppData()
        settings()
        open()
        create("Монтаж")
        attach("аванс", "Аванс за монтаж")
        act(R.string.orders_title)
        act(R.string.order_rename)
        input(R.string.order_name, "Кухня")
        act(R.string.save)
        node(hasText("Кухня"))
        compose.waitUntil(8000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        assertEquals("Кухня", repo.getAllAppData().workOrders.single().name)
        act(R.string.orders_title)
        act(R.string.order_delete)
        act(R.string.delete)
        text(R.string.orders_new)
        val after = repo.getAllAppData()
        assertTrue(after.workOrders.isEmpty())
        assertTrue(after.orderLinks.isEmpty())
        assertEquals(before.financeList, after.financeList)
    }

    @Test fun ordersLinkExistingRowsAndRecalculateAfterEditingTheOriginal() {
        val before = repo.getAllAppData()
        settings()
        open()
        create("Монтаж кухни")
        attach("аванс", "Аванс за монтаж")
        node(hasText(rub(25000)) and hasClickAction())
        attach("кофе", "Кофемашина в кафе")
        node(hasText(rub(24040)))
        val linked = repo.getAllAppData()
        assertEquals(before.financeList, linked.financeList)
        assertEquals(2, linked.orderLinks.size)
        compose.recreateLauncherActivity()
        node(hasText(rub(24040)))
        capture("order")
        act("Кофемашина в кафе")
        act(R.string.finance_edit_entry)
        compose.awaitRoute("FinanceForm")
        input(R.string.sum, "500")
        hideKeyboard()
        act(R.string.finance_save_entry)
        compose.awaitRoute("FinanceOrders")
        node(hasText(rub(24500)))
        val unlink = hasContentDescription(str(R.string.order_detach)) and
            hasAnyAncestor(hasText("Кофемашина в кафе"))
        node(unlink).performClick()
        compose.waitUntil(8000) { repo.getAllAppData().orderLinks.size == 1 }
        assertEquals(4, repo.getAllAppData().financeList.size)
        node(hasText(rub(0)))
        act(R.string.back)
        if (BuildConfig.PLUS_ENABLED) {
            text(R.string.orders_more)
            checkOffer(R.string.plus_orders, "orders", "FinanceOrders")
            compose.onNodeWithText(str(R.string.orders_new)).assertDoesNotExist()
            back()
            settings(legacyPlus = true)
            open()
        } else {
            compose.onNodeWithText(str(R.string.orders_more)).assertDoesNotExist()
            text(R.string.orders_new)
        }
        create("Ремонт студии")
        act(R.string.order_attach)
        val choices = node(hasTestTag("orderChoices"))
        fun showEntry(name: String) {
            val label = hasText(name)
            if (!compose.onNode(label).isDisplayed()) choices.performScrollToNode(label)
            node(label).assertIsDisplayed()
        }
        showEntry("Кофемашина в кафе")
        compose.onNodeWithText("Аванс за монтаж").assertDoesNotExist()
        compose.onNodeWithText("Фильтр кофемашины").assertDoesNotExist()
        showEntry("Покупки в супермаркете")
        act("Покупки в супермаркете")
        node(hasText(rub(-3650)))
        compose.waitUntil(8000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() }
        act(R.string.back)
        node(hasText("Монтаж кухни · RUB"))
        capture("orders")
        back()
        settings()
        open()
        act("Ремонт студии · RUB")
        node(hasText(rub(-3650)))
        if (BuildConfig.PLUS_ENABLED) {
            text(R.string.orders_more)
            compose.onNodeWithText(str(R.string.order_attach)).assertDoesNotExist()
            scrollTo(hasText("Покупки в супермаркете"))
            compose.onNodeWithContentDescription(str(R.string.order_detach)).assertDoesNotExist()
        } else {
            text(R.string.order_attach)
            compose.onNodeWithText(str(R.string.orders_more)).assertDoesNotExist()
            scrollTo(hasText("Покупки в супермаркете"))
            node(hasContentDescription(str(R.string.order_detach))).assertIsDisplayed()
        }
    }
}
