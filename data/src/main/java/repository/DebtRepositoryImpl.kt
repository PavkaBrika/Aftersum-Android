package repository


import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import com.breckneck.deptbook.data.storage.DebtStorage
import com.breckneck.deptbook.domain.model.DebtDueChange
import entity.Debt
import entity.toEntity
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.repository.DebtRepository
import java.math.BigDecimal

class DebtRepositoryImpl(val debtStorage: DebtStorage): DebtRepository {

    override fun getAllDebtsById(id: Int): List<DebtDomain> {
        val debtList = debtStorage.getAllDebtsById(id = id)
        val humanDomainList = debtList.map {
            it.toDomain()
        }
        return humanDomainList
    }

    override fun getAllDebts(): List<DebtDomain> {
        val debtList = debtStorage.getAllDebts()
        val humanDomainList = debtList.map {
            it.toDomain()
        }
        return humanDomainList
    }

    override fun replaceAllDebts(debtList: List<DebtDomain>) {
        val debtDataList = debtList.map {
            it.toEntity()
        }
        debtStorage.replaceAllDebts(debtList = debtDataList)
    }

    override fun allocateRepayments(allocation: RepaymentAllocation): AllocationResult =
        debtStorage.allocateRepayments(allocation)

    override fun setDebt(debtDomain: DebtDomain): Int = debtStorage.setDebt(debtDomain.toEntity())

    override fun deleteDebt(debtDomain: DebtDomain) {
        val debt = debtDomain.toEntity()
        debtStorage.deleteDebt(debt)
    }

    override fun updateRepaymentAmount(id: Int, humanId: Int, amount: BigDecimal): Boolean =
        debtStorage.updateRepaymentAmount(id, humanId, amount)

    override fun restoreRepayment(id: Int, humanId: Int): Boolean = debtStorage.restoreRepayment(id, humanId)

    override fun editDebt(debtDomain: DebtDomain, due: DebtDueChange?) {
        val debt = debtDomain.toEntity()
        debtStorage.editDebt(debt, due)
    }

    override fun deleteDebtsByHumanId(id: Int) {
        debtStorage.deleteDebtsByHumanId(id = id)
    }

    override fun getDebtQuantity(): Int {
        return debtStorage.getDebtQuantity()
    }
}
