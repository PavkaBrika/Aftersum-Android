package com.breckneck.deptbook.domain.util

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import java.math.BigDecimal

fun sortHumans(
    debtList: List<HumanDomain>,
    order: Pair<HumanOrderAttribute, Boolean>,
    balance: (HumanDomain) -> BigDecimal = HumanDomain::sumDebt,
): List<HumanDomain> {
    val sortedList: List<HumanDomain>
    when (order.first) {
        HumanOrderAttribute.Date -> {
            if (order.second) {
                sortedList = debtList.sortedBy { it.id }.asReversed()
            } else {
                sortedList = debtList.sortedBy { it.id }
            }
        }
        HumanOrderAttribute.Sum -> {
            if (order.second) {
                sortedList = debtList.sortedBy(balance)
            } else {
                sortedList = debtList.sortedBy(balance).asReversed()
            }
        }
    }
    return sortedList
}

fun sortDebts(debtList: List<DebtDomain>, order: Pair<DebtOrderAttribute, Boolean>): List<DebtDomain> =
    sortDebtHistory(debtList, order, DebtDomain::id, DebtDomain::date, DebtDomain::sum)

internal fun <T> sortDebtHistory(
    rows: List<T>, order: Pair<DebtOrderAttribute, Boolean>, id: (T) -> Int, day: (T) -> String, amount: (T) -> BigDecimal,
): List<T> {
    val sorted = when (order.first) {
        DebtOrderAttribute.CreationDate -> rows.sortedBy(id)
        DebtOrderAttribute.Sum -> rows.sortedBy(amount)
        DebtOrderAttribute.Date -> {
            val dateKeys = mutableMapOf<String, String>()
            rows.sortedBy { dateKeys.getOrPut(day(it)) { LedgerDate.sortKey(day(it)) } }
        }
    }
    val descending = if (order.first == DebtOrderAttribute.Sum) !order.second else order.second
    return if (descending) sorted.asReversed() else sorted
}
