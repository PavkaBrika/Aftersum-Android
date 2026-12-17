package com.breckneck.deptbook.data.storage

import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import com.breckneck.deptbook.domain.model.DebtDueChange
import entity.Debt
import java.math.BigDecimal

interface DebtStorage {

    fun getAllDebtsById(id: Int) : List<Debt>

    fun getAllDebts(): List<Debt>

    fun replaceAllDebts(debtList: List<Debt>)

    fun allocateRepayments(allocation: RepaymentAllocation): AllocationResult

    fun setDebt(debt: Debt): Int

    fun deleteDebt(debt: Debt)

    fun updateRepaymentAmount(id: Int, humanId: Int, amount: BigDecimal): Boolean

    fun restoreRepayment(id: Int, humanId: Int): Boolean

    fun editDebt(debt: Debt, due: DebtDueChange?)

    fun deleteDebtsByHumanId(id: Int)

    fun getDebtQuantity(): Int
}
