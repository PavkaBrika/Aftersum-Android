package com.breckneck.deptbook.domain.model

import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.util.UUID

enum class CardMode { DEBTS, JOURNAL }

data class JournalEntry(
    val id: Int,
    val humanId: Int,
    val amount: BigDecimal,
    val day: String,
    val comment: String?,
    val requestId: String,
) {
    fun validate(currency: String) {
        require(amount.signum() != 0 && MoneyPolicy.parse(amount.toPlainString(), currency) != null)
        require(LedgerDate.canonical(day) == day)
        require(UUID.fromString(requestId).toString() == requestId)
    }
}
