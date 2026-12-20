package entity

import androidx.room.Entity
import androidx.room.ForeignKey
import com.breckneck.deptbook.domain.model.ExpenseLimit
import java.math.BigDecimal

@Entity(
    primaryKeys = ["categoryId", "currency"],
    foreignKeys = [ForeignKey(
        entity = FinanceCategoryData::class, parentColumns = ["id"], childColumns = ["categoryId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class ExpenseLimitData(
    val categoryId: Int,
    val currency: String,
    val amount: BigDecimal,
) {
    fun toDomain() = ExpenseLimit(categoryId, currency, amount)
}

fun ExpenseLimit.toEntity() = ExpenseLimitData(categoryId, currency, amount)
