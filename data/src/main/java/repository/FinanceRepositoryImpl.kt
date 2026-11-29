package repository


import com.breckneck.deptbook.data.storage.FinanceStorage
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.repository.FinanceRepository
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import entity.FinanceData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FinanceRepositoryImpl(private val financeStorage: FinanceStorage) : FinanceRepository {

    override fun setFinance(finance: Finance) {
        financeStorage.setFinance(
            finance = FinanceData(
                id = finance.id,
                sum = finance.sum,
                info = finance.info,
                financeCategoryId = finance.financeCategoryId,
                date = finance.date, currency = normalizeCurrencyCode(finance.currency), calendarDay = finance.calendarDay
            )
        )
    }

    override fun getAllFinance(): List<Finance> {
        return financeStorage.getAllFinance().map { financeData ->
            Finance(
                id = financeData.id,
                sum = financeData.sum,
                info = financeData.info,
                financeCategoryId = financeData.financeCategoryId,
                date = financeData.date, currency = financeData.currency, calendarDay = financeData.calendarDay
            )
        }
    }

    override suspend fun getFinanceByCategoryId(
        categoryId: Int
    ): List<Finance> = withContext(Dispatchers.IO) {
        financeStorage.getFinanceByCategoryId(categoryId = categoryId).map { financeData ->
            Finance(
                id = financeData.id,
                sum = financeData.sum,
                info = financeData.info,
                financeCategoryId = financeData.financeCategoryId,
                date = financeData.date, currency = financeData.currency, calendarDay = financeData.calendarDay
            )
        }.sortedWith(compareByDescending<Finance> { it.calendarDay ?: com.breckneck.deptbook.domain.util.LedgerDate.fromDate(it.date) }.thenByDescending { it.id })
    }

    override suspend fun deleteFinance(finance: Finance) = withContext(Dispatchers.IO) {
        financeStorage.deleteFinance(
            financeData = FinanceData(
                id = finance.id,
                sum = finance.sum,
                date = finance.date, currency = finance.currency, calendarDay = finance.calendarDay,
                info = finance.info,
                financeCategoryId = finance.financeCategoryId
            )
        )
    }

    override fun updateFinance(finance: Finance) {
        financeStorage.updateFinance(
            financeData = FinanceData(
                id = finance.id,
                sum = finance.sum,
                date = finance.date, currency = normalizeCurrencyCode(finance.currency), calendarDay = finance.calendarDay,
                info = finance.info,
                financeCategoryId = finance.financeCategoryId
            )
        )
    }

    override fun deleteFinanceByCategoryId(financeCategoryId: Int) {
        financeStorage.deleteAllFinancesByCategoryId(financeCategoryId = financeCategoryId)
    }

    override fun replaceAllFinances(financeList: List<Finance>) {
        financeStorage.replaceAllFinances(
            financeDataList = financeList.map { finance ->
                FinanceData(
                    id = finance.id,
                    sum = finance.sum,
                    date = finance.date, currency = normalizeCurrencyCode(finance.currency), calendarDay = finance.calendarDay,
                    info = finance.info,
                    financeCategoryId = finance.financeCategoryId
                )
            }
        )
    }
}