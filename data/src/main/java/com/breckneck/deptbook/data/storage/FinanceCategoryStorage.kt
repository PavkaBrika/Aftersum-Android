package com.breckneck.deptbook.data.storage

import entity.FinanceData
import entity.FinanceCategoryData
import entity.relations.FinanceCategoryDataWithFinanceData
import entity.relations.FinanceCategoryDataWithUsage
import util.FinanceCategoryStateData

data class FinancePeriodRows(
    val categories: List<FinanceCategoryDataWithFinanceData>,
    val currencies: List<String>,
)

interface FinanceCategoryStorage {

    fun financePeriod(first: String, last: String): FinancePeriodRows

    fun getAllCategoriesWithFinances(): List<FinanceCategoryDataWithFinanceData>

    fun getAllFinanceCategories(): List<FinanceCategoryData>

    fun setFinanceCategory(category: FinanceCategoryData): Long

    fun updateActiveCategory(id: Int, name: String, color: String, image: Int): Boolean

    fun listCategoryOptions(state: FinanceCategoryStateData): List<FinanceCategoryDataWithUsage>

    fun categoryHistory(id: Int): Pair<Int, FinanceData?>

    fun mergeCategoryHistory(sourceId: Int, targetId: Int, expectedCount: Int): Boolean

    fun setCategoryArchived(id: Int, archived: Boolean): Boolean

    fun deleteEmptyCategory(id: Int): Boolean

    fun getFinanceCategoriesByState(financeCategoryStateData: FinanceCategoryStateData): List<FinanceCategoryData>

    fun replaceAllFinanceCategories(financeCategoryDataList: List<FinanceCategoryData>)
}