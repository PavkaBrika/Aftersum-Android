package repository

import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.GoalSplit
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.model.WorkOrder
import com.breckneck.deptbook.domain.model.activeLimits
import com.breckneck.deptbook.domain.model.splitRequestId
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.repository.GoalPlanRepository
import com.breckneck.deptbook.domain.repository.LoanCheckRepository
import com.breckneck.deptbook.domain.repository.WorkOrderRepository
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.GoalDepositData
import entity.LoanCheckData
import entity.OrderLinkData
import entity.WorkOrderData
import entity.toEntity
import util.FinanceCategoryStateData
import java.util.Date

/** Check access and the source rows again under the write lock, including after a restore. */
class PlanningStore(
    private val db: AppDataBase,
    private val unrestricted: () -> Boolean,
) : ExpenseLimitRepository, GoalPlanRepository, LoanCheckRepository, WorkOrderRepository {
    private val dao = db.appDao()
    private val plans = db.planDao()

    override fun limits() = plans.limits().map { it.toDomain() }

    override fun saveLimit(limit: ExpenseLimit) {
        db.runInTransaction {
            val all = limits()
            val fullAccess = unrestricted()
            val existing = all.firstOrNull(limit::sameLimit)
            check(fullAccess || all.isEmpty() || existing in all.activeLimits(false))
            val category = dao.getAllFinanceCategories().single { it.id == limit.categoryId }
            check(category.state == FinanceCategoryStateData.EXPENSE && (!category.archived || existing != null))
            if (fullAccess) plans.clearSelection()
            plans.saveLimits(listOf(limit.copy(selected = !fullAccess).toEntity()))
        }
    }

    override fun selectLimit(limit: ExpenseLimit) {
        db.runInTransaction {
            plans.clearSelection()
            check(plans.selectLimit(limit.categoryId, limit.currency) == 1)
        }
    }

    override fun removeLimit(limit: ExpenseLimit) {
        db.runInTransaction {
            check(plans.deleteLimit(limit.categoryId, limit.currency) == 1)
        }
    }

    override fun setArchived(goalId: Int, archived: Boolean) {
        db.runInTransaction {
            val goal = requireNotNull(dao.getGoal(goalId))
            check(goal.savedSum.signum() == 0)
            if (archived != (goal.archivedDay != null)) {
                dao.updateGoal(goal.copy(archivedDay = if (archived) LedgerDate.today() else null))
            }
        }
    }

    override fun splitRule() = plans.rule()?.toDomain()
    override fun splitDeposits(requestId: String) = plans.depositsForSplit(requestId).map { it.toDomain() }

    override fun confirmSplit(preview: GoalSplit, requestId: String) {
        db.runInTransaction {
            check(unrestricted())
            require(splitRequestId.matches(requestId))
            val rule = preview.rule
            val shares = mapOf(
                rule.firstId to preview.firstAmount,
                rule.secondId to preview.secondAmount,
            ).filterValues { it.signum() > 0 }
            require(shares.size == 2) { "Both goals must receive a contribution" }
            val saved = plans.depositsForSplit(requestId)
            if (saved.isNotEmpty()) {
                check(saved.size == shares.size && saved.all { it.sum.compareTo(shares[it.goalId] ?: error("Reused ID")) == 0 })
                return@runInTransaction
            }
            val first = requireNotNull(dao.getGoal(rule.firstId)).toDomain()
            val second = requireNotNull(dao.getGoal(rule.secondId)).toDomain()
            check(rule.preview(first, second, preview.amount) == preview)
            val now = Date()
            for ((id, amount) in shares) {
                dao.addGoalDeposit(GoalDepositData(0, amount, now, id, splitId = requestId))
            }
            plans.saveRule(rule.toEntity())
        }
    }

    override fun checks() = plans.checks().map { it.toDomain() }

    override fun scheduleCheck(debtId: Int, day: String?) {
        db.runInTransaction {
            check(unrestricted())
            val today = LedgerDate.today()
            val owner = requireNotNull(plans.loanOwner(debtId))
            val entries = dao.getAllDebtsById(owner).map { it.toDomain() }
            val loan = PersonDebtHistory.from(entries).openLoans.single { it.original.id == debtId }
            check(loan.original.sum.signum() > 0 && requireNotNull(loan.original.dueDay) <= today)
            if (day == null) {
                dao.deleteLoanCheck(debtId)
            } else {
                require(day > today && LedgerDate.canonical(day) == day)
                plans.saveChecks(listOf(LoanCheckData(debtId, day)))
            }
        }
    }

    override fun orders() = plans.orders().map { it.toDomain() }
    override fun links() = plans.links().map { it.toDomain() }

    override fun createOrder(name: String, currency: String): Int = db.runInTransaction<Int> {
        check(unrestricted() || plans.orders().isEmpty())
        val order = WorkOrder(0, name.trim(), currency)
        plans.insertOrder(WorkOrderData(0, order.name, order.currency)).toInt()
    }

    private fun editableOrder(orderId: Int): WorkOrderData {
        val orders = plans.orders()
        check(unrestricted() || orders.firstOrNull()?.id == orderId)
        return orders.single { it.id == orderId }
    }

    override fun renameOrder(orderId: Int, name: String) {
        db.runInTransaction {
            val renamed = editableOrder(orderId).toDomain().copy(name = name.trim())
            check(plans.renameOrder(orderId, renamed.name) == 1)
        }
    }

    override fun deleteOrder(orderId: Int) {
        // Users can always remove their own saved data. Only the links cascade.
        check(plans.deleteOrder(orderId) == 1)
    }

    override fun linkEntry(orderId: Int, financeId: Int) {
        db.runInTransaction {
            check(editableOrder(orderId).currency == plans.financeCurrency(financeId))
            plans.insertLinks(listOf(OrderLinkData(financeId, orderId)))
        }
    }

    override fun unlinkEntry(orderId: Int, financeId: Int) {
        db.runInTransaction {
            editableOrder(orderId)
            check(plans.unlink(orderId, financeId) == 1)
        }
    }
}
