package com.breckneck.deptbook.domain.bank

import java.math.BigDecimal

data class BankAccount(
    val id: String,
    val bank: String,
    val alias: String,
    val currency: String,
    val mask: String = "",
    val hidden: Boolean = false,
)

/** Account-scoped fingerprint of a delivery. No file name, URI or notification text. */
data class BankBatch(
    val id: String,
    val accountId: String?,
    val digest: String,
    val source: String,
    val created: Long,
)

/**
 * A primary observation or additional evidence (parentId) for that operation.
 * A linked budget row keeps its ID while excluded as a transfer. On deletion its
 * ID is cleared, leaving the observation and delivery history in place.
 */
data class BankEntry(
    val id: String,
    val batchId: String,
    val accountId: String,
    val day: String,
    val amount: BigDecimal,
    val currency: String,
    val income: Boolean,
    val merchant: String = "",
    val externalId: String? = null,
    val kind: String = "posted",
    val transferRef: String? = null,
    val originalAmount: BigDecimal? = null,
    val originalCurrency: String? = null,
    val state: String = "review",
    val financeId: Int? = null,
    val createdFinance: Boolean = false,
    val snapshot: String? = null,
    val parentId: String? = null,
    val pairId: String? = null,
)
