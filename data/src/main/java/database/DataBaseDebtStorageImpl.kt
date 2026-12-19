package database

import com.breckneck.deptbook.domain.model.AllocationResult
import com.breckneck.deptbook.domain.model.RepaymentAllocation
import android.content.Context
import androidx.room.Room
import com.breckneck.deptbook.data.storage.DebtStorage
import com.breckneck.deptbook.domain.model.DebtDueChange
import entity.Debt
import util.DATA_BASE_NAME
import java.math.BigDecimal

class DataBaseDebtStorageImpl(context: Context): DebtStorage {

    private val db = AppDataBase(context = context)

    override fun getAllDebtsById(id: Int): List<Debt> {
        return db.appDao().getAllDebtsById(id = id)
    }

    override fun getAllDebts(): List<Debt> {
        return db.appDao().getAllDebts()
    }

    override fun replaceAllDebts(debtList: List<Debt>) {
        db.appDao().deleteAllDebts()
        db.appDao().insertAllDebts(debtList = debtList)
    }

    override fun allocateRepayments(allocation: RepaymentAllocation): AllocationResult =
        db.appDao().allocateRepayments(allocation)

    override fun setDebt(debt: Debt): Int = db.appDao().saveDebt(debt)

    override fun deleteDebt(debt: Debt) {
        db.appDao().removeDebt(debt)
    }

    override fun updateRepaymentAmount(id: Int, humanId: Int, amount: BigDecimal): Boolean =
        db.appDao().updateRepaymentAmount(id, humanId, amount)

    override fun restoreRepayment(id: Int, humanId: Int): Boolean = db.appDao().restoreRepayment(id, humanId)

    override fun editDebt(debt: Debt, due: DebtDueChange?) {
        db.appDao().reviseDebt(debt, due)
    }

    override fun deleteDebtsByHumanId(id: Int) {
        db.appDao().deleteDebtsByHumanId(id = id)
    }

    override fun getDebtQuantity(): Int {
        return db.appDao().getDebtQuantity()
    }
}
