package com.breckneck.deptbook.domain.repository

import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryHistory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.model.FinancePeriodEntries
import com.breckneck.deptbook.domain.util.FinanceCategoryState

interface FinanceCategoryRepository {

    fun financePeriod(first: String, last: String): FinancePeriodEntries

    fun getAllCategoriesWithFinances(): List<FinanceCategoryWithFinances>

    fun getAllFinanceCategories(): List<FinanceCategory>

    fun setFinanceCategory(category: FinanceCategory): Long

    fun deleteFinanceCategory(category: FinanceCategory)

    fun updateActiveCategory(id: Int, name: String, color: String, image: Int): Boolean

    fun listCategoryOptions(state: FinanceCategoryState): List<FinanceCategoryOption>

    fun categoryHistory(id: Int): FinanceCategoryHistory

    fun mergeCategoryHistory(sourceId: Int, targetId: Int, expectedCount: Int): Boolean

    fun setCategoryArchived(id: Int, archived: Boolean): Boolean

    fun deleteEmptyCategory(id: Int): Boolean

    fun getFinanceCategoriesByState(financeCategoryState: FinanceCategoryState): List<FinanceCategory>

    fun replaceAllFinanceCategories(financeCategoriesList: List<FinanceCategory>)
}