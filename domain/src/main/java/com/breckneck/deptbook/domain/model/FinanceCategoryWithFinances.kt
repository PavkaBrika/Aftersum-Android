package com.breckneck.deptbook.domain.model

import java.math.BigDecimal

data class FinanceCategoryWithFinances(
    val financeCategory: FinanceCategory,
    var categorySum: BigDecimal = BigDecimal.ZERO,
    var categoryPercentage: Int = 0,
    val financeList: MutableList<Finance>
)

/** The period can be empty even when the book contains other dates or currencies. */
data class FinancePeriodEntries(
    val categories: List<FinanceCategoryWithFinances>,
    val currencies: List<String>,
)
