package repository


import android.content.Context
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalDeposit
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.validatePlans
import com.breckneck.deptbook.domain.repository.AppDataRepository
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import database.AppDataBase
import entity.LoanCheckData
import entity.WorkOrderData
import entity.OrderLinkData
import database.ReminderRestoreHook
import entity.toEntity
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.JournalEntryData

class AppDataRepositoryImpl(context: Context) : AppDataRepository {

    private val db = AppDataBase(context = context)

    override fun getAllAppData(): AppDataLists = db.runInTransaction<AppDataLists> {
        val dao = db.appDao()
        val plans = db.planDao()
        AppDataLists(
            humanList = dao.getAllHuman().map(Human::toDomain),
            debtList = dao.getAllDebts().map {
                it.toDomain()
            },
            financeCategoryList = dao.getAllFinanceCategories().map(FinanceCategoryData::toDomain),
            financeList = dao.getAllFinances().map {
                Finance(id = it.id, sum = it.sum, date = it.date, info = it.info, financeCategoryId = it.financeCategoryId, currency = it.currency, calendarDay = it.calendarDay)
            },
            goalList = dao.getAllGoals().map(GoalData::toDomain),
            goalDepositList = dao.getAllGoalDeposits().map(GoalDepositData::toDomain),
            journalEntryList = dao.getAllJournalEntries().map(JournalEntryData::toDomain),
            expenseLimits = plans.limits().map { it.toDomain() },
            loanChecks = plans.checks().map { it.toDomain() },
            goalSplitRule = plans.rule()?.toDomain(),
            workOrders = plans.orders().map { it.toDomain() },
            orderLinks = plans.links().map { it.toDomain() },
        )
    }

    override fun replaceAllAppData(appDataLists: AppDataLists) = synchronized(ReminderRestoreHook.datasetLock) {
        appDataLists.validateJournal()
        appDataLists.validatePlans()
        db.runInTransaction {
            replaceLedgers(appDataLists)
            val plans = db.planDao()
            plans.saveLimits(appDataLists.expenseLimits.map(ExpenseLimit::toEntity))
            plans.saveChecks(appDataLists.loanChecks.map { LoanCheckData(it.debtId, it.day) })
            appDataLists.goalSplitRule?.let { plans.saveRule(it.toEntity()) }
            appDataLists.workOrders.forEach { plans.insertOrder(WorkOrderData(it.id, it.name, it.currency)) }
            plans.insertLinks(appDataLists.orderLinks.map { OrderLinkData(it.financeId, it.orderId) })
        }
        ReminderRestoreHook.afterHabitRestore?.invoke()
        ReminderRestoreHook.afterRestore?.invoke()
        Unit
    }

    private fun replaceLedgers(appDataLists: AppDataLists) {
        db.appDao().replaceAllAppData(
            humans = appDataLists.humanList.map { it.toEntity() },
            debts = appDataLists.debtList.map { debt ->
                com.breckneck.deptbook.domain.util.DebtReminderPolicy.validate(debt)
                val expired = debt.reminderMinute?.let { minute ->
                    com.breckneck.deptbook.domain.util.DebtReminderPolicy.trigger(requireNotNull(debt.dueDay), minute) <= System.currentTimeMillis()
                } ?: false
                val closed = debt.repaymentOfId == null && com.breckneck.deptbook.domain.util.RepaymentPolicy.remaining(debt, appDataLists.debtList).signum() <= 0
                (if (expired || closed) debt.copy(reminderMinute = null, reminderToken = null, reminderDelivered = false) else debt).toEntity()
            },
            financeCategories = appDataLists.financeCategoryList.map(FinanceCategory::toEntity),
            finances = appDataLists.financeList.map {
                FinanceData(id = it.id, sum = it.sum, date = it.date, info = it.info, financeCategoryId = it.financeCategoryId, currency = normalizeCurrencyCode(it.currency), calendarDay = it.calendarDay)
            },
            goals = appDataLists.goalList.map(Goal::toEntity),
            goalDeposits = appDataLists.goalDepositList.map(GoalDeposit::toEntity),
            journalEntries = appDataLists.journalEntryList.map { it.toEntity() },
        )
    }
}
