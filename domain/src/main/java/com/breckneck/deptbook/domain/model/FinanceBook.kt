package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate

data class BookEntry(val category: FinanceCategory, val finance: Finance) {
    val day = finance.calendarDay ?: LedgerDate.fromDate(finance.date)
    val expense get() = category.state == FinanceCategoryState.EXPENSE
    fun matches(query: String) = finance.info?.contains(query, ignoreCase = true) == true
}

data class LimitProgress(val limit: ExpenseLimit, val category: FinanceCategory, val purchases: List<BookEntry>) {
    val spent = purchases.sumOf { it.finance.sum }
    val remaining = limit.amount - spent
}

data class OrderReport(val order: WorkOrder, val entries: List<BookEntry>) {
    val received = entries.filterNot { it.expense }.sumOf { it.finance.sum }
    val spent = entries.filter { it.expense }.sumOf { it.finance.sum }
    val difference = received - spent
}

/** One snapshot of the original ledger, including archived categories and each entry's own currency. */
class FinanceBook(groups: List<FinanceCategoryWithFinances>) {
    val categories = groups.map { it.financeCategory }
    val entries = groups.flatMap { group -> group.financeList.map { BookEntry(group.financeCategory, it) } }
    val currencies = entries.map { it.finance.currency }.distinct()
    val newestFirst by lazy { entries.sortedWith(byDate) }

    fun search(query: String): List<BookEntry> {
        val term = query.trim()
        return if (term.isEmpty()) emptyList() else newestFirst.filter { it.matches(term) }
    }

    fun expenses(currency: String, days: ClosedRange<String>) = entries.filter {
        it.expense && it.finance.currency == currency && it.day in days
    }

    fun progress(limits: List<ExpenseLimit>, subscribed: Boolean, today: String): List<LimitProgress> {
        val active = limits.activeLimits(subscribed)
        if (active.isEmpty()) return emptyList()
        val month = monthToDate(today)
        val categoriesById = categories.associateBy { it.id }
        val spending = entries.asSequence().filter { it.expense && it.day in month }
            .groupBy { it.category.id to it.finance.currency }
        return active.mapNotNull { limit ->
            val category = categoriesById[limit.categoryId] ?: return@mapNotNull null
            val purchases = spending[limit.categoryId to limit.currency].orEmpty().sortedWith(byDate)
            LimitProgress(limit, category, purchases)
        }.sortedWith(compareBy({ it.remaining }, { it.category.id }, { it.limit.currency }))
    }

    fun reports(orders: List<WorkOrder>, links: List<OrderLink>): List<OrderReport> {
        val assignments = links.associate { it.financeId to it.orderId }
        val byOrder = newestFirst.filter { it.finance.id in assignments }.groupBy { assignments[it.finance.id] }
        return orders.map { order -> OrderReport(order, byOrder[order.id].orEmpty()) }
    }

    private companion object {
        val byDate = compareByDescending<BookEntry> { it.day }.thenByDescending { it.finance.id }
    }
}

fun monthToDate(today: String): ClosedRange<String> = (today.dropLast(2) + "01")..today
