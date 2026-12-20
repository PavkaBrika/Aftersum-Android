package repository

import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.model.monthlyLimitProgress
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import database.AppDataBase
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import entity.toEntity
import util.FinanceCategoryStateData

class ExpenseLimitRepositoryImpl(private val db: AppDataBase) : ExpenseLimitRepository {
    private val dao = db.appDao()

    override fun limits() = dao.expenseLimits().map(ExpenseLimitData::toDomain)

    override fun saveLimit(limit: ExpenseLimit) {
        db.runInTransaction {
            val category = dao.getAllFinanceCategories().single { it.id == limit.categoryId }
            check(category.state == FinanceCategoryStateData.EXPENSE)
            check(!category.archived || dao.expenseLimit(limit.categoryId, limit.currency) != null)
            dao.saveExpenseLimit(limit.toEntity())
        }
    }

    override fun removeLimit(limit: ExpenseLimit) {
        check(dao.deleteExpenseLimit(limit.categoryId, limit.currency) == 1)
    }

    override fun progress(day: String) = db.runInTransaction<List<LimitProgress>> {
        val rules = limits()
        if (rules.isEmpty()) emptyList() else readMonth(day, rules)
    }

    override fun progress(categoryId: Int, currency: String, day: String, excludeFinanceId: Int?) =
        db.runInTransaction<LimitProgress?> {
            val rule = dao.expenseLimit(categoryId, normalizeCurrencyCode(currency))?.toDomain()
                ?: return@runInTransaction null
            readMonth(day, listOf(rule), excludeFinanceId).singleOrNull()
        }

    private fun readMonth(day: String, rules: List<ExpenseLimit>, excludeFinanceId: Int? = null): List<LimitProgress> {
        val only = rules.singleOrNull()
        val entries = dao.monthlyLimitEntries(day.take(7), only?.categoryId, only?.currency)
        return monthlyLimitProgress(
            rules,
            dao.getFinanceCategoriesByState(FinanceCategoryStateData.EXPENSE).map(FinanceCategoryData::toDomain),
            entries.map(FinanceData::toDomain),
            day,
            excludeFinanceId,
        )
    }
}
