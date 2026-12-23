package entity.relations

import androidx.room.Embedded
import entity.FinanceCategoryData

data class FinanceCategoryDataWithUsage(
    @Embedded val category: FinanceCategoryData,
    val hasTransactions: Boolean,
    val hasExpenseLimit: Boolean,
)
