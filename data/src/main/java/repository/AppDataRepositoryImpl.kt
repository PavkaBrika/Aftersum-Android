package repository


import android.content.Context
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalDeposit
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.repository.AppDataRepository
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import database.AppDataBase
import database.ReminderRestoreHook
import com.breckneck.deptbook.domain.bank.validateBankData
import entity.BankAccountData
import entity.BankBatchData
import entity.BankEntryData
import entity.Debt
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
        AppDataLists(
            humanList = dao.getAllHuman().map(Human::toDomain),
            debtList = dao.getAllDebts().map {
                it.toDomain()
            },
            financeCategoryList = dao.getAllFinanceCategories().map(FinanceCategoryData::toDomain),
            financeList = dao.backupFinances().map {
                Finance(id = it.id, sum = it.sum, date = it.date, info = it.info, financeCategoryId = it.financeCategoryId, currency = it.currency, calendarDay = it.calendarDay)
            },
            goalList = dao.getAllGoals().map {
                Goal(id = it.id, name = it.name, sum = it.sum, savedSum = it.savedSum, currency = it.currency, photoPath = it.photoPath, creationDate = it.creationDate, goalDate = it.goalDate, openingAdjustment = it.openingAdjustment, goalDay = it.goalDay)
            },
            goalDepositList = dao.getAllGoalDeposits().map(GoalDepositData::toDomain),
            journalEntryList = dao.getAllJournalEntries().map(JournalEntryData::toDomain),
            expenseLimits = dao.expenseLimits().map { it.toDomain() },
            bankAccounts = dao.backupAccounts().map { it.account },
            bankBatches = dao.backupBatches().map { it.batch },
            bankEntries = dao.backupEntries().map { it.entry },
        )
    }

    override fun replaceAllAppData(appDataLists: AppDataLists) = synchronized(ReminderRestoreHook.datasetLock) {
        appDataLists.validateJournal()
        appDataLists.validateExpenseLimits()
        appDataLists.validateBankData()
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
            goals = appDataLists.goalList.map {
                GoalData(id = it.id, name = it.name, sum = it.sum, savedSum = it.savedSum, currency = normalizeCurrencyCode(it.currency), photoPath = it.photoPath, creationDate = it.creationDate, goalDate = it.goalDate, openingAdjustment = it.openingAdjustment, goalDay = it.goalDay)
            },
            goalDeposits = appDataLists.goalDepositList.map(GoalDeposit::toEntity),
            journalEntries = appDataLists.journalEntryList.map { it.toEntity() },
            expenseLimits = appDataLists.expenseLimits.map { it.toEntity() },
            bankAccounts = appDataLists.bankAccounts.map(::BankAccountData),
            bankBatches = appDataLists.bankBatches.map(::BankBatchData),
            bankEntries = appDataLists.bankEntries.map(::BankEntryData),
        )
        ReminderRestoreHook.afterHabitRestore?.invoke()
        ReminderRestoreHook.afterRestore?.invoke()
        Unit
    }
}
