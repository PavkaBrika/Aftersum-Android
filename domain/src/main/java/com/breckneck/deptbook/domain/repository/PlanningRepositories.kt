package com.breckneck.deptbook.domain.repository

import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.GoalDeposit
import com.breckneck.deptbook.domain.model.GoalSplit
import com.breckneck.deptbook.domain.model.GoalSplitRule
import com.breckneck.deptbook.domain.model.LoanCheck
import com.breckneck.deptbook.domain.model.OrderLink
import com.breckneck.deptbook.domain.model.WorkOrder

interface ExpenseLimitRepository {
    fun limits(): List<ExpenseLimit>
    fun saveLimit(limit: ExpenseLimit)
    fun selectLimit(limit: ExpenseLimit)
    fun removeLimit(limit: ExpenseLimit)
}

interface GoalPlanRepository {
    fun setArchived(goalId: Int, archived: Boolean)
    fun splitRule(): GoalSplitRule?
    fun splitDeposits(requestId: String): List<GoalDeposit>
    fun confirmSplit(preview: GoalSplit, requestId: String)
}

interface LoanCheckRepository {
    fun checks(): List<LoanCheck>
    fun scheduleCheck(debtId: Int, day: String?)
}

interface WorkOrderRepository {
    fun orders(): List<WorkOrder>
    fun links(): List<OrderLink>
    fun createOrder(name: String, currency: String): Int
    fun renameOrder(orderId: Int, name: String)
    fun deleteOrder(orderId: Int)
    fun linkEntry(orderId: Int, financeId: Int)
    fun unlinkEntry(orderId: Int, financeId: Int)
}
