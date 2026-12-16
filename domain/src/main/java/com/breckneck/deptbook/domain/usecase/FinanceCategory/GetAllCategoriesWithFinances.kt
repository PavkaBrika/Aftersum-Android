package com.breckneck.deptbook.domain.usecase.FinanceCategory

import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.model.FinancePeriodEntries
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository

class GetAllCategoriesWithFinances(private val financeCategoryRepository: FinanceCategoryRepository) {

    fun forPeriod(days: ClosedRange<String>): FinancePeriodEntries =
        financeCategoryRepository.financePeriod(days.start, days.endInclusive)

    fun execute(): MutableList<FinanceCategoryWithFinances> {
        return financeCategoryRepository.getAllCategoriesWithFinances().toMutableList()
    }
}