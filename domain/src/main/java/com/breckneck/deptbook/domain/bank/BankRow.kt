package com.breckneck.deptbook.domain.bank

import java.math.BigDecimal

/** In-memory observation, before source references are hashed and personal fields removed. */
data class BankRow(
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
)
