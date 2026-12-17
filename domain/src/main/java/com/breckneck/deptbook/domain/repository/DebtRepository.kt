package com.breckneck.deptbook.domain.repository

import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.DebtDueChange
import java.math.BigDecimal

interface DebtRepository {

    fun getAllDebts(): List<DebtDomain>

    fun getAllDebtsById(id: Int): List<DebtDomain>

    fun replaceAllDebts(debtList: List<DebtDomain>)

    fun allocateRepayments(allocation: RepaymentAllocation): AllocationResult

    fun setDebt(debtDomain: DebtDomain): Int

    fun deleteDebt(debtDomain: DebtDomain)

    fun updateRepaymentAmount(id: Int, humanId: Int, amount: BigDecimal): Boolean

    fun restoreRepayment(id: Int, humanId: Int): Boolean

    fun editDebt(debtDomain: DebtDomain, due: DebtDueChange? = null)

    fun deleteDebtsByHumanId(id: Int)

    fun getDebtQuantity(): Int
}
