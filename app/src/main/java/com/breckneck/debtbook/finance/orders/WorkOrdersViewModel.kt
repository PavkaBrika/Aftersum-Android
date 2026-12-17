package com.breckneck.debtbook.finance.orders

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceOrders
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.planning.SavedPlan
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.model.BookEntry
import com.breckneck.deptbook.domain.model.FinanceBook
import com.breckneck.deptbook.domain.model.OrderReport
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.WorkOrderRepository
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

internal data class OrderBook(
    val reports: List<OrderReport>,
    val selected: OrderReport?,
    val available: List<BookEntry>,
    val editable: Boolean,
)

@HiltViewModel
internal class WorkOrdersViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val categories: GetAllCategoriesWithFinances,
    private val repository: WorkOrderRepository,
    private val deleteFinance: DeleteFinance,
) : LedgerViewModel<OrderBook>(access) {
    private val route = saved.toRoute<FinanceOrders>()
    val currency = saved.getStateFlow("currencyCode", route.currency)
    val orderId = route.orderId
    fun selectCurrency(code: String) { saved["currencyCode"] = code }

    override fun read(subscribed: Boolean): OrderBook {
        val (groups, orders, links) = transaction.run {
            Triple(categories.execute(), repository.orders(), repository.links())
        }
        val book = FinanceBook(groups)
        val reports = book.reports(orders, links)
        val selected = reports.find { it.order.id == orderId }
        val editable = subscribed || orders.firstOrNull()?.id == orderId
        val available = if (selected != null && editable) {
            val assigned = links.mapTo(hashSetOf()) { it.financeId }
            book.newestFirst.filter { it.finance.currency == selected.order.currency && it.finance.id !in assigned }
        } else emptyList()
        return OrderBook(reports.asReversed(), selected, available, editable)
    }

    private var createdId: Int? = null
    fun takeCreated(): Int? = createdId.also { createdId = null }

    fun saveName(name: String) = change(SavedPlan.ORDER) {
        if (orderId > 0) repository.renameOrder(orderId, name)
        else createdId = repository.createOrder(name, currency.value)
    }

    fun remove() = change { repository.deleteOrder(orderId) }
    fun link(entry: BookEntry) = change(SavedPlan.LINK) { repository.linkEntry(orderId, entry.finance.id) }
    fun unlink(entry: BookEntry) = change { repository.unlinkEntry(orderId, entry.finance.id) }
    fun delete(entry: BookEntry) = change { deleteFinance.execute(entry.finance) }
}
