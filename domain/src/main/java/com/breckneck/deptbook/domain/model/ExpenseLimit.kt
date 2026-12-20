package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal

/** A recurring monthly amount in one currency. Changing the rule never edits the ledger. */
data class ExpenseLimit(
    val categoryId: Int,
    val currency: String,
    val amount: BigDecimal,
) {
    init {
        require(categoryId > 0 && currencyCode.matches(currency))
        require(amount.signum() > 0 && MoneyPolicy.parse(MoneyPolicy.stored(amount), currency) != null)
    }

    fun sameLimit(other: ExpenseLimit) = categoryId == other.categoryId && currency == other.currency

    private companion object {
        val currencyCode = Regex("[A-Z]{3}")
    }
}

data class BookEntry(val category: FinanceCategory, val finance: Finance) {
    val day = finance.calendarDay ?: LedgerDate.fromDate(finance.date)
}

data class LimitProgress(val limit: ExpenseLimit, val category: FinanceCategory, val purchases: List<BookEntry>) {
    val spent = purchases.sumOf { it.finance.sum }
    val remaining = limit.amount - spent
}

/** The whole calendar month matters even when editing a purchase from its first day. */
fun monthlyLimitProgress(
    limits: List<ExpenseLimit>,
    categories: List<FinanceCategory>,
    finances: List<Finance>,
    day: String,
    excludeFinanceId: Int? = null,
): List<LimitProgress> {
    require(LedgerDate.canonical(day) == day)
    val month = day.take(7)
    val expenses = categories.filter { it.state == FinanceCategoryState.EXPENSE }.associateBy { it.id }
    val purchases = finances.asSequence()
        .filterNot { it.id == excludeFinanceId }
        .mapNotNull { finance -> expenses[finance.financeCategoryId]?.let { BookEntry(it, finance) } }
        .filter { it.day.startsWith(month) }
        .groupBy { it.category.id to it.finance.currency }
    val newestFirst = compareByDescending<BookEntry> { it.day }.thenByDescending { it.finance.id }
    return limits.mapNotNull { limit ->
        val category = expenses[limit.categoryId] ?: return@mapNotNull null
        val rows = purchases[category.id to limit.currency].orEmpty()
        LimitProgress(limit, category, rows.sortedWith(newestFirst))
    }.sortedWith(compareBy({ it.limit.currency }, { it.remaining }, { it.category.id }))
}
