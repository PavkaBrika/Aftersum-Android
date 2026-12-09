package database

import android.content.Context
import com.breckneck.deptbook.data.storage.FinanceCategoryStorage
import entity.FinanceCategoryData
import entity.relations.FinanceCategoryDataWithFinanceData
import entity.relations.FinanceCategoryDataWithUsage
import util.FinanceCategoryStateData

class DataBaseFinanceCategoryStorageImpl(context: Context) : FinanceCategoryStorage {

    private val db = AppDataBase(context = context)

    override fun getAllFinanceCategories(): List<FinanceCategoryData> {
        return db.appDao().getAllFinanceCategories()
    }

    override fun getAllCategoriesWithFinances(): List<FinanceCategoryDataWithFinanceData> {
        return db.appDao().getAllFinanceCategoriesWithFinances()
    }

    override fun setFinanceCategory(category: FinanceCategoryData): Long {
        return db.appDao().insertFinanceCategory(financeCategoryData = category)
    }

    override fun updateActiveCategory(id: Int, name: String, color: String, image: Int): Boolean =
        db.appDao().updateActiveFinanceCategory(id, name, color, image) == 1

    override fun listCategoryOptions(state: FinanceCategoryStateData): List<FinanceCategoryDataWithUsage> =
        db.appDao().listFinanceCategoryOptions(state)

    override fun setCategoryArchived(id: Int, archived: Boolean): Boolean =
        db.appDao().setFinanceCategoryArchived(id, archived) == 1

    override fun deleteEmptyCategory(id: Int): Boolean =
        db.appDao().deleteEmptyFinanceCategory(id) == 1

    override fun getFinanceCategoriesByState(financeCategoryStateData: FinanceCategoryStateData): List<FinanceCategoryData> {
        return db.appDao().getFinanceCategoriesByState(financeCategoryStateData = financeCategoryStateData)
    }

    override fun replaceAllFinanceCategories(financeCategoryDataList: List<FinanceCategoryData>) {
        db.appDao().deleteAllFinanceCategories()
        db.appDao().insertAllFinanceCategories(financeCategoryDataList = financeCategoryDataList)
    }
}