package entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.GoalSplitRule
import com.breckneck.deptbook.domain.model.LoanCheck
import com.breckneck.deptbook.domain.model.OrderLink
import com.breckneck.deptbook.domain.model.WorkOrder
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
    val selected: Boolean,
) {
    fun toDomain() = ExpenseLimit(categoryId, currency, amount, selected)
}

fun ExpenseLimit.toEntity() = ExpenseLimitData(categoryId, currency, amount, selected)

@Entity(foreignKeys = [ForeignKey(
    entity = Debt::class, parentColumns = ["id"], childColumns = ["debtId"], onDelete = ForeignKey.CASCADE,
)])
data class LoanCheckData(@PrimaryKey val debtId: Int, val day: String) {
    fun toDomain() = LoanCheck(debtId, day)
}

@Entity(
    foreignKeys = [
        ForeignKey(entity = GoalData::class, parentColumns = ["id"], childColumns = ["firstId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = GoalData::class, parentColumns = ["id"], childColumns = ["secondId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("firstId"), Index("secondId")],
)
data class GoalSplitRuleData(
    val firstId: Int,
    val secondId: Int,
    val firstPercent: Int,
    @PrimaryKey val slot: Int = 1,
) {
    fun toDomain() = GoalSplitRule(firstId, secondId, firstPercent)
}

fun GoalSplitRule.toEntity() = GoalSplitRuleData(firstId, secondId, firstPercent)

@Entity
data class WorkOrderData(@PrimaryKey(autoGenerate = true) val id: Int, val name: String, val currency: String) {
    fun toDomain() = WorkOrder(id, name, currency)
}

@Entity(
    foreignKeys = [
        ForeignKey(entity = FinanceData::class, parentColumns = ["id"], childColumns = ["financeId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = WorkOrderData::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("orderId")],
)
data class OrderLinkData(@PrimaryKey val financeId: Int, val orderId: Int) {
    fun toDomain() = OrderLink(financeId, orderId)
}
