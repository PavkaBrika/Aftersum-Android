package com.breckneck.deptbook.domain.bank

import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import java.math.BigDecimal
import java.util.Currency

private val key = Regex("[a-zA-Z0-9._:-]{1,128}")
private val digestPattern = Regex("[0-9a-f]{64}")
private val masks = Regex("[0-9]{4}(?:,[0-9]{4}){0,7}")
private val kinds = setOf("posted", "transfer", "own", "hold", "refund", "reversal", "review")
private val states = setOf("review", "budget", "transfer", "skip", "linked")
private val sources = setOf("file", "push", "csv")
private val currencies by lazy {
    Currency.getAvailableCurrencies().filter { it.defaultFractionDigits == MoneyPolicy.scale(it.currencyCode) }
        .mapTo(hashSetOf()) { it.currencyCode }
}

private fun BigDecimal.validAmount(currency: String) = signum() > 0 &&
    MoneyPolicy.parse(MoneyPolicy.stored(this), currency) != null

fun BankAccount.validate() {
    require(key.matches(id) && bank.isNotBlank() && bank.length <= 100 && alias.isNotBlank() && alias.length <= 100)
    require(currency in currencies && (mask.isEmpty() || masks.matches(mask)))
}

fun BankBatch.validate() {
    require(key.matches(id) && digestPattern.matches(digest) && created > 0 && source in sources)
    require((source == "csv") == (accountId == null))
}

fun BankEntry.validate() {
    require(key.matches(id) && state in states && kind in kinds && merchant.length <= 160)
    require(merchant.none { it.code < 32 })
    require(state != "transfer" || kind !in setOf("hold", "reversal", "refund"))
    require(!createdFinance || snapshot != null)
    require(day.length == 10 && LedgerDate.canonical(day) == day && amount.validAmount(currency))
    require((originalCurrency == null) == (originalAmount == null))
    if (originalCurrency != null) require(originalCurrency in currencies && originalAmount!!.validAmount(originalCurrency))
    require(externalId == null || digestPattern.matches(externalId))
    require(transferRef == null || digestPattern.matches(transferRef))
    require(snapshot == null || digestPattern.matches(snapshot))
    require((parentId != null) == (state == "linked"))
    require(pairId == null || state == "transfer")
    require(financeId == null || state == "budget" || state == "transfer")
    require(!createdFinance || state == "budget" || state == "transfer")
}

/** Keep user edits to day, note, amount and currency separate from the observed fields. */
fun AppDataLists.validateBankData() {
    if (!hasBankData) return
    val accounts = bankAccounts.associateBy { it.id }
    val batches = bankBatches.associateBy { it.id }
    val entries = bankEntries.associateBy { it.id }
    require(accounts.size == bankAccounts.size && batches.size == bankBatches.size && entries.size == bankEntries.size)
    bankAccounts.forEach { it.validate() }
    val deliveries = hashSetOf<String>()
    bankBatches.forEach { batch ->
        batch.validate()
        require(deliveries.add(batch.digest))
        require(batch.accountId == null || batch.accountId in accounts)
    }
    val finances = financeList.associateBy { it.id }
    val categories = financeCategoryList.associateBy { it.id }
    val usedFinanceIds = hashSetOf<Int>()
    bankEntries.forEach { entry ->
        entry.validate()
        require(accounts[entry.accountId]?.currency == entry.currency)
        require(batches[entry.batchId]?.accountId == entry.accountId)
        entry.financeId?.let { id ->
            require(usedFinanceIds.add(id))
            val finance = requireNotNull(finances[id])
            val category = requireNotNull(categories[finance.financeCategoryId])
            require((category.state == FinanceCategoryState.INCOME) == entry.income)
        }
        entry.parentId?.let { id ->
            val parent = requireNotNull(entries[id])
            require(parent.parentId == null && parent.accountId == entry.accountId && parent.income == entry.income)
        }
        entry.pairId?.let { id ->
            val peer = requireNotNull(entries[id])
            require(peer.pairId == entry.id && peer.state == "transfer")
            require(peer.accountId != entry.accountId && peer.income != entry.income)
        }
    }
}
