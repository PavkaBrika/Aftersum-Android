package repository

import com.breckneck.deptbook.data.storage.FinanceCategoryStorage
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryHistory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.model.FinancePeriodEntries
import com.breckneck.deptbook.domain.repository.FinanceCategoryRepository
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import entity.FinanceCategoryData
import entity.FinanceData
import entity.relations.FinanceCategoryDataWithFinanceData
import util.FinanceCategoryStateData

class FinanceCategoryRepositoryImpl(private val financeCategoryStorage: FinanceCategoryStorage) :
    FinanceCategoryRepository {

    override fun financePeriod(first: String, last: String): FinancePeriodEntries {
        val period = financeCategoryStorage.financePeriod(first, last)
        return FinancePeriodEntries(period.categories.map { it.toDomain() }, period.currencies)
    }

    override fun getAllCategoriesWithFinances(): List<FinanceCategoryWithFinances> =
        financeCategoryStorage.getAllCategoriesWithFinances().map { it.toDomain() }

    private fun FinanceCategoryDataWithFinanceData.toDomain() = FinanceCategoryWithFinances(
        financeCategory = financeCategoryData.toDomain(),
        financeList = financeDataList.mapTo(ArrayList(financeDataList.size)) { it.toDomain() },
    )

    override fun getAllFinanceCategories(): List<FinanceCategory> =
        financeCategoryStorage.getAllFinanceCategories().map(FinanceCategoryData::toDomain)

    override fun setFinanceCategory(category: FinanceCategory): Long =
        financeCategoryStorage.setFinanceCategory(category.toEntity())

    override fun deleteFinanceCategory(category: FinanceCategory) {
        deleteEmptyCategory(category.id)
    }

    override fun updateActiveCategory(id: Int, name: String, color: String, image: Int): Boolean =
        financeCategoryStorage.updateActiveCategory(id, name, color, image)

    override fun listCategoryOptions(state: FinanceCategoryState): List<FinanceCategoryOption> =
        financeCategoryStorage.listCategoryOptions(state.toEntity()).map {
            FinanceCategoryOption(it.category.toDomain(), it.hasTransactions, hasExpenseLimit = it.hasExpenseLimit)
        }

    override fun categoryHistory(id: Int): FinanceCategoryHistory {
        val (count, latest) = financeCategoryStorage.categoryHistory(id)
        return FinanceCategoryHistory(count, latest?.toDomain())
    }

    override fun mergeCategoryHistory(sourceId: Int, targetId: Int, expectedCount: Int): Boolean =
        financeCategoryStorage.mergeCategoryHistory(sourceId, targetId, expectedCount)

    override fun setCategoryArchived(id: Int, archived: Boolean): Boolean =
        financeCategoryStorage.setCategoryArchived(id, archived)

    override fun deleteEmptyCategory(id: Int): Boolean = financeCategoryStorage.deleteEmptyCategory(id)

    override fun getFinanceCategoriesByState(financeCategoryState: FinanceCategoryState): List<FinanceCategory> =
        financeCategoryStorage.getFinanceCategoriesByState(financeCategoryState.toEntity())
            .map(FinanceCategoryData::toDomain)

    override fun replaceAllFinanceCategories(financeCategoriesList: List<FinanceCategory>) {
        financeCategoryStorage.replaceAllFinanceCategories(financeCategoriesList.map(FinanceCategory::toEntity))
    }
}

internal fun FinanceCategoryData.toDomain() = FinanceCategory(
    id = id,
    name = name,
    state = when (state) {
        FinanceCategoryStateData.INCOME -> FinanceCategoryState.INCOME
        FinanceCategoryStateData.EXPENSE -> FinanceCategoryState.EXPENSE
    },
    color = color,
    image = image,
    archived = archived,
    preset = preset,
)

internal fun FinanceCategory.toEntity() = FinanceCategoryData(
    id = id,
    name = name,
    state = state.toEntity(),
    color = color,
    image = image,
    archived = archived,
    preset = preset,
)

private fun FinanceCategoryState.toEntity() = when (this) {
    FinanceCategoryState.INCOME -> FinanceCategoryStateData.INCOME
    FinanceCategoryState.EXPENSE -> FinanceCategoryStateData.EXPENSE
}

internal fun FinanceData.toDomain() = Finance(
    id = id, sum = sum, info = info, financeCategoryId = financeCategoryId,
    date = date, currency = currency, calendarDay = calendarDay,
)
