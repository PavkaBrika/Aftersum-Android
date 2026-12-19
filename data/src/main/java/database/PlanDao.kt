package database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import entity.ExpenseLimitData
import entity.GoalDepositData
import entity.GoalSplitRuleData
import entity.LoanCheckData
import entity.OrderLinkData
import entity.WorkOrderData

@Dao
interface PlanDao {
    @Query("SELECT * FROM ExpenseLimitData ORDER BY categoryId, currency")
    fun limits(): List<ExpenseLimitData>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveLimits(limits: List<ExpenseLimitData>)

    @Query("UPDATE ExpenseLimitData SET selected = 0 WHERE selected = 1")
    fun clearSelection()

    @Query("UPDATE ExpenseLimitData SET selected = 1 WHERE categoryId = :id AND currency = :currency")
    fun selectLimit(id: Int, currency: String): Int

    @Query("DELETE FROM ExpenseLimitData WHERE categoryId = :id AND currency = :currency")
    fun deleteLimit(id: Int, currency: String): Int

    @Query("SELECT idHuman FROM Debt WHERE id = :debtId")
    fun loanOwner(debtId: Int): Int?

    @Query("SELECT * FROM LoanCheckData ORDER BY debtId")
    fun checks(): List<LoanCheckData>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveChecks(checks: List<LoanCheckData>)

    @Query("SELECT * FROM GoalSplitRuleData WHERE slot = 1")
    fun rule(): GoalSplitRuleData?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveRule(rule: GoalSplitRuleData)

    @Query("SELECT * FROM GoalDepositData WHERE splitId = :requestId ORDER BY id")
    fun depositsForSplit(requestId: String): List<GoalDepositData>

    @Query("SELECT * FROM WorkOrderData ORDER BY id")
    fun orders(): List<WorkOrderData>

    @Query("SELECT * FROM OrderLinkData ORDER BY financeId")
    fun links(): List<OrderLinkData>

    @Query("SELECT currency FROM FinanceData WHERE id = :id")
    fun financeCurrency(id: Int): String?

    @Insert
    fun insertOrder(order: WorkOrderData): Long

    @Query("UPDATE WorkOrderData SET name = :name WHERE id = :orderId")
    fun renameOrder(orderId: Int, name: String): Int

    @Query("DELETE FROM WorkOrderData WHERE id = :orderId")
    fun deleteOrder(orderId: Int): Int

    @Insert
    fun insertLinks(links: List<OrderLinkData>)

    @Query("DELETE FROM OrderLinkData WHERE financeId = :financeId AND orderId = :orderId")
    fun unlink(orderId: Int, financeId: Int): Int
}
