package com.breckneck.deptbook.data.storage

import entity.FinanceCategoryData
import entity.relations.FinanceCategoryDataWithFinanceData
import entity.relations.FinanceCategoryDataWithUsage
import util.FinanceCategoryStateData

interface FinanceCategoryStorage {

    fun getAllCategoriesWithFinances(): List<FinanceCategoryDataWithFinanceData>

    fun getAllFinanceCategories(): List<FinanceCategoryData>

    fun setFinanceCategory(category: FinanceCategoryData): Long

    fun updateActiveCategory(id: Int, name: String, color: String, image: Int): Boolean

    fun listCategoryOptions(state: FinanceCategoryStateData): List<FinanceCategoryDataWithUsage>

    fun setCategoryArchived(id: Int, archived: Boolean): Boolean

    fun deleteEmptyCategory(id: Int): Boolean

    fun getFinanceCategoriesByState(financeCategoryStateData: FinanceCategoryStateData): List<FinanceCategoryData>

    fun replaceAllFinanceCategories(financeCategoryDataList: List<FinanceCategoryData>)
}