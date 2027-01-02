package database

import com.breckneck.deptbook.domain.model.DepositRemoval
import java.math.BigDecimal
import com.breckneck.deptbook.domain.util.compareTo
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.model.DebtDueChange
import com.breckneck.deptbook.domain.usecase.Debt.RepaymentExceedsRemaining
import com.breckneck.deptbook.domain.usecase.Goal.GoalCurrencyPrecisionMismatch
import java.util.UUID
import androidx.room.*
import entity.BankAccountData
import entity.BankBatchData
import entity.BankEntryData
import entity.Debt
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.JournalEntryData
import entity.relations.FinanceCategoryDataWithFinanceData
import entity.relations.FinanceCategoryDataWithUsage
import util.FinanceCategoryStateData


@Dao
interface AppDao {

    //Human
    @Query("SELECT * FROM human")
    fun getAllHuman(): List<Human>

    @Query("SELECT EXISTS(SELECT 1 FROM human)")
    fun hasDebtPeople(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM BudgetFinance)")
    fun hasFinanceEntries(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM GoalData)")
    fun hasGoalEntries(): Boolean

    @Query("DELETE FROM human")
    fun deleteAllHumans()

    @Query("SELECT * FROM human WHERE CAST(sumDebt AS NUMERIC) >= 0")
    fun getPositiveHumans(): List<Human>

    @Query("SELECT * FROM human WHERE CAST(sumDebt AS NUMERIC) <= 0")
    fun getNegativeHumans(): List<Human>

    @Query("SELECT id FROM human ORDER BY id DESC LIMIT 1")
    fun getLastHumanId() : Int

    @Query("SELECT * FROM human WHERE id = :humanId")
    fun getHuman(humanId: Int): Human?

    @Transaction
    fun addSum(humanId: Int, sum: BigDecimal) {
        val human = requireNotNull(getHuman(humanId))
        human.sumDebt = getAllDebtsById(humanId).fold(human.openingAdjustment) { total, debt -> total + debt.toDomain().effectiveSum }
        updateHuman(human)
    }

    @Query("SELECT sumDebt from human WHERE currency = :currency")
    fun getAllDebtsSum(currency: String): List<BigDecimal>

    @Query("SELECT sumDebt from human WHERE id = :humanId")
    fun getHumanSumDebt(humanId: Int): BigDecimal

    @Query("DELETE FROM human WHERE id = :id")
    fun deleteHumanById(id: Int)

    @Insert
    fun insertHuman(human: Human)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllHumans(humanList: List<Human>)

    @Delete
    fun deleteHuman(human: Human)

    @Update
    fun updateHuman(human: Human)

    @Query("UPDATE Human SET name = :name, photo = :photo WHERE id = :id")
    fun updateHumanDetails(id: Int, name: String, photo: String?): Int

    @Query("UPDATE Human SET cardMode = :mode WHERE id = :id")
    fun updateCardMode(id: Int, mode: String): Int

    @Transaction
    fun replaceAllHumans(humans: List<Human>) {
        deleteAllHumans()
        insertAllHumans(humans)
    }

    @Query("SELECT * FROM JournalEntry WHERE humanId = :humanId")
    fun getJournalEntries(humanId: Int): List<JournalEntryData>

    @Query("SELECT * FROM JournalEntry")
    fun getAllJournalEntries(): List<JournalEntryData>

    @Query("SELECT * FROM JournalEntry WHERE requestId = :requestId")
    fun getJournalEntryByRequest(requestId: String): JournalEntryData?

    @Insert
    fun insertJournalEntry(entry: JournalEntryData)

    @Insert
    fun insertAllJournalEntries(entries: List<JournalEntryData>)

    @Query("""
        UPDATE JournalEntry SET amount = :amount, day = :day, comment = :comment
        WHERE humanId = :humanId AND id = :id AND requestId = :requestId
    """)
    fun updateJournalEntry(humanId: Int, id: Int, requestId: String, amount: BigDecimal, day: String, comment: String?): Int

    @Query("DELETE FROM JournalEntry WHERE humanId = :humanId AND id = :id AND requestId = :requestId")
    fun deleteJournalEntry(humanId: Int, id: Int, requestId: String): Int

    @Transaction
    fun saveJournalEntry(entry: JournalEntryData): Boolean {
        val owner = requireNotNull(getHuman(entry.humanId))
        entry.toDomain().validate(owner.currency)
        if (entry.id == 0) {
            val previous = getJournalEntryByRequest(entry.requestId)
            if (previous != null) {
                require(previous.humanId == entry.humanId)
                return false
            }
            insertJournalEntry(entry)
        } else {
            val previous = requireNotNull(getJournalEntryByRequest(entry.requestId))
            require(previous.humanId == entry.humanId && previous.id == entry.id)
            if (previous.amount.compareTo(entry.amount) == 0 && previous.day == entry.day &&
                previous.comment.orEmpty() == entry.comment.orEmpty()
            ) return false
            require(updateJournalEntry(entry.humanId, entry.id, entry.requestId, entry.amount, entry.day, entry.comment) == 1)
        }
        return true
    }

    @Transaction
    fun saveDebt(debt: Debt): Int {
        DebtReminderPolicy.validate(debt.toDomain())
        val history = getAllDebts()
        val repaidLoan = debt.repaymentOfId?.let { originalId ->
            val previous = history.firstOrNull { it.operationId == debt.operationId }
            if (previous != null) {
                require(previous.repaymentOfId == debt.repaymentOfId && previous.idHuman == debt.idHuman && previous.sum.compareTo(debt.sum) == 0) { "Repayment request reused" }
                return previous.id // Includes cancelled requests: retry must never resurrect a repayment.
            }
            require(!debt.cancelled && debt.id == 0) { "Invalid new repayment" }
            val original = requireNotNull(history.firstOrNull { it.id == originalId }) { "Missing original debt" }
            val remaining = RepaymentPolicy.remaining(original.toDomain(), history.map { it.toDomain() })
            val currency = requireNotNull(getHuman(original.idHuman)).currency
            require(debt.sum.abs().compareTo(remaining) == 0 || MoneyPolicy.parse(debt.sum.abs().toPlainString(), currency) != null) { "Invalid repayment precision" }
            original to (remaining - debt.sum.abs())
        }
        // A synthetic unused ID allows validation before Room assigns the real primary key.
        val candidate = debt.toDomain().copy(id = if (debt.id == 0) Int.MIN_VALUE else debt.id)
        RepaymentPolicy.validate(history.map { it.toDomain() } + candidate)
        val id = insertDebt(debt).toInt()
        repaidLoan?.let { (original, remaining) -> clearReminderIfSettled(original, remaining) }
        addSum(debt.idHuman, BigDecimal.ZERO)
        return id
    }

    @Transaction
    fun reviseDebt(debt: Debt, due: DebtDueChange? = null) {
        val history = getAllDebts()
        val previous = history.firstOrNull { it.id == debt.id } ?: error("Missing debt")
        require(previous.repaymentOfId == null && debt.repaymentOfId == null && debt.operationId == null && !debt.cancelled) {
            "Expected an original debt"
        }
        if (history.any { it.repaymentOfId == previous.id }) {
            require(previous.idHuman == debt.idHuman && previous.sum.compareTo(debt.sum) == 0 && previous.date == debt.date) {
                "Debt has repayment history"
            }
        }
        val updated = debt.copy(recordedAsLoan = previous.recordedAsLoan, legacyDate = previous.legacyDate, dueDay = previous.dueDay,
            reminderMinute = previous.reminderMinute, reminderToken = previous.reminderToken,
            reminderDelivered = previous.reminderDelivered)
        val next = if (due != null) {
            withDueSettings(updated, history, due.day, due.minute,
                due.minute?.let { UUID.randomUUID().toString() }, System.currentTimeMillis())
        } else {
            if (debt.date != previous.date) {
                previous.dueDay?.let { require(DebtReminderPolicy.canSetDueDay(debt.date, it)) { "Due day precedes the debt" } }
            }
            updated
        }
        updateDebt(next)
        addSum(previous.idHuman, BigDecimal.ZERO)
        if (previous.idHuman != debt.idHuman) addSum(debt.idHuman, BigDecimal.ZERO)
    }

    @Transaction
    fun removeDebt(debt: Debt) {
        val previous = getAllDebts().firstOrNull { it.id == debt.id } ?: return
        if (previous.repaymentOfId != null) {
            if (previous.cancelled) return
            updateDebt(previous.copy(cancelled = true))
        } else {
            deleteLoanRepayments(previous.id, previous.idHuman)
            deleteDebt(previous)
        }
        addSum(previous.idHuman, BigDecimal.ZERO)
    }

    @Query("DELETE FROM debt WHERE repaymentOfId = :loanId AND idHuman = :humanId")
    fun deleteLoanRepayments(loanId: Int, humanId: Int)

    @Transaction
    fun updateRepaymentAmount(id: Int, humanId: Int, amount: BigDecimal): Boolean {
        require(amount.signum() > 0) { "Invalid repayment amount" }
        val history = getAllDebtsById(humanId)
        val repayment = requireNotNull(history.firstOrNull { it.id == id && it.repaymentOfId != null && !it.cancelled })
        if (repayment.sum.abs().compareTo(amount) == 0) return false
        val original = requireNotNull(history.firstOrNull { it.id == repayment.repaymentOfId && it.repaymentOfId == null })
        val available = RepaymentPolicy.remaining(original.toDomain(), history.map { it.toDomain() }) + repayment.sum.abs()
        if (amount > available) throw RepaymentExceedsRemaining(available)
        val currency = requireNotNull(getHuman(humanId)).currency
        require(amount.compareTo(available) == 0 || MoneyPolicy.parse(amount.toPlainString(), currency) != null) {
            "Invalid repayment precision"
        }
        updateDebt(repayment.copy(sum = if (repayment.sum.signum() < 0) amount.negate() else amount))
        val remaining = available - amount
        clearReminderIfSettled(original, remaining)
        addSum(humanId, BigDecimal.ZERO)
        return remaining.signum() == 0
    }

    @Transaction
    fun restoreRepayment(id: Int, humanId: Int): Boolean {
        val history = getAllDebtsById(humanId)
        val repayment = requireNotNull(history.firstOrNull { it.id == id && it.repaymentOfId != null })
        if (!repayment.cancelled) return false
        val original = requireNotNull(history.firstOrNull { it.id == repayment.repaymentOfId && it.repaymentOfId == null })
        val remaining = RepaymentPolicy.remaining(original.toDomain(), history.map { it.toDomain() })
        val amount = repayment.sum.abs()
        if (amount > remaining) throw RepaymentExceedsRemaining(remaining)
        updateDebt(repayment.copy(cancelled = false))
        val newRemaining = remaining - amount
        clearReminderIfSettled(original, newRemaining)
        addSum(humanId, BigDecimal.ZERO)
        return newRemaining.signum() == 0
    }

    private fun clearReminderIfSettled(original: Debt, remaining: BigDecimal) {
        if (remaining.signum() == 0 && (original.reminderToken != null || original.reminderMinute != null || original.reminderDelivered)) {
            updateDebt(original.copy(reminderMinute = null, reminderToken = null, reminderDelivered = false))
        }
    }

    @Transaction
    fun setDebtDueDate(id: Int, day: String?, minute: Int?, token: String?, now: Long) {
        val history = getAllDebts()
        val previous = requireNotNull(history.firstOrNull { it.id == id })
        updateDebt(withDueSettings(previous, history, day, minute, token, now))
    }

    private fun withDueSettings(debt: Debt, history: List<Debt>, day: String?, minute: Int?, token: String?, now: Long): Debt {
        require(debt.repaymentOfId == null && debt.sum.signum() != 0)
        val next = debt.copy(dueDay = day, reminderMinute = minute, reminderToken = token, reminderDelivered = false)
        val original = next.toDomain()
        require(RepaymentPolicy.remaining(original, history.map { it.toDomain() }).signum() > 0) { "Debt is settled" }
        DebtReminderPolicy.validate(original)
        day?.let { require(DebtReminderPolicy.canSetDueDay(debt.date, it)) { "Due day precedes the debt" } }
        if (minute != null) {
            require(DebtReminderPolicy.canSchedule(requireNotNull(day), now)) { "Reminder day has passed" }
        }
        val unchanged = debt.dueDay == day && debt.reminderMinute == minute && debt.reminderToken != null && !debt.reminderDelivered
        return if (unchanged) next.copy(reminderToken = debt.reminderToken) else next
    }

    //Debt
    @Query("SELECT * FROM debt")
    fun getAllDebts(): List<Debt>

    @Query("DELETE FROM debt")
    fun deleteAllDebts()

    @Query("SELECT * FROM debt WHERE idHuman = :id")
    fun getAllDebtsById(id: Int): List<Debt>

    @Query("DELETE FROM debt WHERE idHuman = :id")
    fun deleteDebtsByHumanId(id: Int)

    @Query("SELECT count(*) FROM debt")
    fun getDebtQuantity(): Int

    @Insert
    fun insertDebt(debt: Debt): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllDebts(debtList: List<Debt>)

    @Delete
    fun deleteDebt(debt: Debt)

    @Update
    fun updateDebt(debt: Debt)

    @Query("""SELECT DISTINCT category.state FROM FinanceCategoryData category
        JOIN BudgetFinance entry ON entry.financeCategoryId = category.id""")
    fun reminderFinanceKinds(): List<FinanceCategoryStateData>

    @Query("""SELECT DISTINCT category.state FROM FinanceCategoryData category
        JOIN BudgetFinance entry ON entry.financeCategoryId = category.id
        WHERE entry.calendarDay = :day OR (entry.calendarDay IS NULL AND entry.date >= :start AND entry.date < :end)""")
    fun reminderFinanceKindsOn(day: String, start: Long, end: Long): List<FinanceCategoryStateData>

    @Query("""SELECT goalId, MAX(date) AS date FROM GoalDepositData
        WHERE isInitial = 0 AND CAST(sum AS NUMERIC) > 0 AND date <= :now GROUP BY goalId""")
    fun reminderLatestTopUps(now: Long): List<LatestGoalTopUp>

    //Finance
    @Query("SELECT * from BudgetFinance")
    fun getAllFinances(): List<FinanceData>

    @Query("SELECT DISTINCT currency FROM BudgetFinance ORDER BY currency")
    fun financeCurrencies(): List<String>

    // Legacy rows have no calendar day. Resolve them in the same local time zone as the feed.
    @Query("""SELECT * FROM BudgetFinance WHERE calendarDay BETWEEN :first AND :last OR calendarDay IS NULL""")
    fun financePeriodRows(first: String, last: String): List<FinanceData>

    @Query("SELECT * from BudgetFinance WHERE financeCategoryId = :categoryId ORDER BY date DESC")
    suspend fun getFinanceByCategoryId(categoryId: Int): List<FinanceData>

    @Query("DELETE FROM financeData WHERE financeCategoryId = :financeCategoryId")
    fun deleteAllFinancesByCategoryId(financeCategoryId: Int)

    @Query("DELETE FROM financedata")
    fun deleteAllFinances()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllFinances(financeDataList: List<FinanceData>)

    @Insert
    fun insertFinance(financeData: FinanceData)

    // Historical rows may reference an archived category without making it active again.
    @Insert
    fun appendHistoricalFinances(finances: List<FinanceData>)

    @Query("SELECT EXISTS(SELECT 1 FROM FinanceCategoryData WHERE id = :id AND archived = 0)")
    fun isFinanceCategoryActive(id: Int): Boolean

    @Transaction
    fun insertFinanceForActiveCategory(financeData: FinanceData) {
        check(isFinanceCategoryActive(financeData.financeCategoryId)) { "Finance category is no longer active" }
        insertFinance(financeData)
    }

    @Delete
    suspend fun deleteFinance(financeData: FinanceData)

    @Update
    fun updateFinance(financeData: FinanceData): Int

    @Query(
        """
        SELECT category.* FROM FinanceCategoryData AS category
        INNER JOIN FinanceData AS entry ON entry.financeCategoryId = category.id
        WHERE entry.id = :entryId
        """,
    )
    fun getFinanceEntryCategory(entryId: Int): FinanceCategoryData?

    @Query("SELECT state FROM FinanceCategoryData WHERE id = :id AND archived = 0")
    fun getActiveFinanceCategoryState(id: Int): FinanceCategoryStateData?

    @Transaction
    fun updateFinanceEntry(finance: FinanceData) {
        val source = checkNotNull(getFinanceEntryCategory(finance.id)) { "Finance entry no longer exists" }
        if (source.id != finance.financeCategoryId) {
            check(getActiveFinanceCategoryState(finance.financeCategoryId) == source.state) {
                "Destination must be an active category of the same type"
            }
        }
        check(updateFinance(finance) == 1) { "Finance entry no longer exists" }
    }

    @Query("SELECT * FROM ExpenseLimitData ORDER BY categoryId, currency")
    fun expenseLimits(): List<ExpenseLimitData>

    @Query("SELECT * FROM ExpenseLimitData WHERE categoryId = :categoryId AND currency = :currency")
    fun expenseLimit(categoryId: Int, currency: String): ExpenseLimitData?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveExpenseLimit(limit: ExpenseLimitData)

    @Insert
    fun insertExpenseLimits(limits: List<ExpenseLimitData>)

    @Query("DELETE FROM ExpenseLimitData WHERE categoryId = :categoryId AND currency = :currency")
    fun deleteExpenseLimit(categoryId: Int, currency: String): Int

    // Legacy timestamps have no calendarDay and are resolved in local time, as on the finance feed.
    @Query("""
        SELECT entry.* FROM ExpenseLimitData AS rule
        JOIN BudgetFinance AS entry ON entry.financeCategoryId = rule.categoryId AND entry.currency = rule.currency
        WHERE (:categoryId IS NULL OR rule.categoryId = :categoryId)
            AND (:currency IS NULL OR rule.currency = :currency)
            AND (entry.calendarDay BETWEEN :month || '-01' AND :month || '-31' OR entry.calendarDay IS NULL)
    """)
    fun monthlyLimitEntries(month: String, categoryId: Int?, currency: String?): List<FinanceData>

    //Finance category
    @Query("SELECT * FROM financecategorydata")
    fun getAllFinanceCategories(): List<FinanceCategoryData>

    @Query("SELECT * FROM financecategorydata WHERE state = :financeCategoryStateData")
    fun getFinanceCategoriesByState(financeCategoryStateData: FinanceCategoryStateData): List<FinanceCategoryData>

    @Query(
        """
        SELECT category.*, COUNT(entry.id) > 0 AS hasTransactions,
            EXISTS(SELECT 1 FROM ExpenseLimitData WHERE categoryId = category.id) AS hasExpenseLimit
        FROM FinanceCategoryData AS category
        LEFT JOIN FinanceData AS entry ON entry.financeCategoryId = category.id
        WHERE category.state = :state
        GROUP BY category.id
        ORDER BY category.archived,
            CASE WHEN category.archived = 0 THEN COUNT(entry.id) ELSE 0 END DESC,
            CASE WHEN category.archived = 0 AND category.state = 1 AND category.name = 'Food' THEN 0 ELSE 1 END,
            category.id
        """,
    )
    fun listFinanceCategoryOptions(state: FinanceCategoryStateData): List<FinanceCategoryDataWithUsage>

    @Query("SELECT COUNT(*) FROM FinanceData WHERE financeCategoryId = :id")
    fun countFinanceCategoryEntries(id: Int): Int

    @Query("""
        SELECT * FROM FinanceData WHERE financeCategoryId = :id
        ORDER BY COALESCE(calendarDay, strftime('%Y-%m-%d', date / 1000, 'unixepoch', 'localtime')) DESC, id DESC
        LIMIT 1
    """)
    fun latestFinanceCategoryEntry(id: Int): FinanceData?

    @Query("SELECT state FROM FinanceCategoryData WHERE id = :id")
    fun getFinanceCategoryState(id: Int): FinanceCategoryStateData?

    @Query("UPDATE FinanceData SET financeCategoryId = :targetId WHERE financeCategoryId = :sourceId")
    fun moveFinanceCategoryEntries(sourceId: Int, targetId: Int): Int

    @Query("""
        DELETE FROM FinanceCategoryData WHERE id = :id
        AND NOT EXISTS(SELECT 1 FROM FinanceData WHERE financeCategoryId = :id)
    """)
    fun deleteMergedFinanceCategory(id: Int): Int

    @Transaction
    fun mergeFinanceCategoryHistory(sourceId: Int, targetId: Int, expectedCount: Int): Boolean {
        if (sourceId == targetId) return false
        val sourceState = getFinanceCategoryState(sourceId) ?: return false
        if (sourceState != getFinanceCategoryState(targetId)) return false
        if (countFinanceCategoryEntries(sourceId) != expectedCount) return false
        check(moveFinanceCategoryEntries(sourceId, targetId) == expectedCount)
        check(deleteMergedFinanceCategory(sourceId) == 1)
        return true
    }

    @Query("""
        UPDATE FinanceCategoryData
        SET preset = CASE WHEN name = :name THEN preset ELSE 0 END,
            name = :name, color = :color, image = :image
        WHERE id = :id AND archived = 0
    """)
    fun updateActiveFinanceCategory(id: Int, name: String, color: String, image: Int): Int

    @Query("UPDATE FinanceCategoryData SET archived = :archived WHERE id = :id AND archived != :archived")
    fun setFinanceCategoryArchived(id: Int, archived: Boolean): Int

    @Query(
        """
        DELETE FROM FinanceCategoryData
        WHERE id = :id AND archived = 0 AND NOT EXISTS(
            SELECT 1 FROM FinanceData WHERE financeCategoryId = :id
        )
        """,
    )
    fun deleteEmptyFinanceCategory(id: Int): Int

    @Transaction
    @Query("SELECT * FROM financecategorydata WHERE state = :financeCategoryStateData")
    fun getFinanceCategoriesWithFinancesByState(financeCategoryStateData: FinanceCategoryStateData): List<FinanceCategoryDataWithFinanceData>

    @Transaction
    @Query("SELECT * FROM financecategorydata")
    fun getAllFinanceCategoriesWithFinances(): List<FinanceCategoryDataWithFinanceData>

    @Query("DELETE FROM financecategorydata")
    fun deleteAllFinanceCategories()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllFinanceCategories(financeCategoryDataList: List<FinanceCategoryData>)

    @Insert
    fun insertFinanceCategory(financeCategoryData: FinanceCategoryData): Long

    @Delete
    fun deleteFinanceCategory(financeCategoryData: FinanceCategoryData)

    @Update
    fun updateFinanceCategory(financeCategoryData: FinanceCategoryData)

    //GOAL

    @Transaction
    fun createGoal(goal: GoalData): Int {
        require(goal.savedSum.signum() >= 0) { "Initial savings cannot be negative" }
        val goalId = insertGoal(goal.copy(openingAdjustment = BigDecimal.ZERO)).toInt()
        if (goal.savedSum.signum() > 0) {
            insertGoalDeposit(
                GoalDepositData(id = 0, sum = goal.savedSum, date = goal.creationDate, goalId = goalId, isInitial = true)
            )
        }
        return goalId
    }

    @Transaction
    fun updateGoalDetails(goal: GoalData): Boolean {
        val current = requireNotNull(getGoal(goal.id))
        if (current.currency != goal.currency) {
            val scale = MoneyPolicy.scale(goal.currency)
            fun exceedsPrecision(amount: BigDecimal) = amount.stripTrailingZeros().scale() > scale

            if (exceedsPrecision(goal.sum) || exceedsPrecision(current.savedSum) ||
                exceedsPrecision(current.openingAdjustment) ||
                getGoalDepositsByGoalId(goal.id).any { exceedsPrecision(it.sum) }
            ) {
                throw GoalCurrencyPrecisionMismatch()
            }
        }
        updateGoal(goal.copy(
            savedSum = current.savedSum,
            openingAdjustment = current.openingAdjustment,
            creationDate = current.creationDate,
        ))
        return current.savedSum >= goal.sum
    }

    @Query("SELECT * FROM GoalData WHERE id = :id")
    fun getGoal(id: Int): GoalData?

    @Transaction
    fun addGoalDeposit(deposit: GoalDepositData): Boolean {
        val goal = requireNotNull(getGoal(deposit.goalId))
        val balance = getGoalDepositsByGoalId(goal.id).fold(goal.openingAdjustment) { total, row -> total + row.sum }
        val updatedBalance = balance + deposit.sum
        require(deposit.sum.signum() >= 0 || updatedBalance.signum() >= 0) { "Withdrawal exceeds goal balance" }
        insertGoalDeposit(deposit)
        goal.savedSum = updatedBalance
        updateGoal(goal)
        return updatedBalance >= goal.sum
    }

    @Transaction
    fun removeGoalDeposit(removal: DepositRemoval): Boolean {
        val goal = requireNotNull(getGoal(removal.goalId))
        val rows = getGoalDepositsByGoalId(goal.id)
        val current = DepositRemoval.preview(
            goal.id, removal.deposit?.id, goal.currency, goal.openingAdjustment, rows.map(GoalDepositData::toDomain),
        )
        require(current == removal) { "Deposit or savings changed since confirmation" }
        removal.deposit?.let { deposit -> deleteGoalDeposit(rows.single { it.id == deposit.id }) }
        updateGoal(goal.copy(savedSum = removal.balanceAfter, openingAdjustment = removal.openingAfter))
        return goal.savedSum < goal.sum && removal.balanceAfter >= goal.sum
    }

    @Query("SELECT * FROM GoalData")
    fun getAllGoals(): List<GoalData>

    @Query("DELETE FROM GoalData")
    fun deleteAllGoals()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllGoals(goalList: List<GoalData>)

    @Insert
    fun insertGoal(goalData: GoalData): Long

    @Delete
    fun deleteGoal(goalData: GoalData)

    @Update
    fun updateGoal(goalData: GoalData)

    //GOAL DEPOSIT

    @Query("SELECT * FROM GoalDepositData")
    fun getAllGoalDeposits(): List<GoalDepositData>

    @Query("SELECT * FROM GoalDepositData WHERE goalId = :goalId")
    fun getGoalDepositsByGoalId(goalId: Int): List<GoalDepositData>

    @Query("DELETE FROM GoalDepositData WHERE goalId = :goalId")
    fun deleteGoalDepositsByGoalId(goalId: Int)

    @Query("DELETE FROM GoalDepositData")
    fun deleteAllGoalDeposits()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllGoalDeposits(goalDepositDataList: List<GoalDepositData>)

    @Insert
    fun insertGoalDeposit(goalDepositData: GoalDepositData)

    @Delete
    fun deleteGoalDeposit(goalDepositData: GoalDepositData)

    @Update
    fun updateGoalDeposit(goalDepositData: GoalDepositData)

    // Only backup and reconciliation read the original budget rows, including transfers.
    @Query("SELECT * FROM FinanceData")
    fun backupFinances(): List<FinanceData>

    @Query("SELECT * FROM BankAccount")
    fun backupAccounts(): List<BankAccountData>

    @Query("SELECT * FROM BankBatch")
    fun backupBatches(): List<BankBatchData>

    @Query("SELECT * FROM BankEntry")
    fun backupEntries(): List<BankEntryData>

    @Query("DELETE FROM BankEntry")
    fun clearBankEntries()

    @Query("DELETE FROM BankBatch")
    fun clearBankBatches()

    @Query("DELETE FROM BankAccount")
    fun clearBankAccounts()

    @Query("DELETE FROM BankEpoch")
    fun invalidateBankApprovals()

    @Insert
    fun restoreAccounts(accounts: List<BankAccountData>)

    @Insert
    fun restoreBatches(batches: List<BankBatchData>)

    @Insert
    fun restoreEntries(entries: List<BankEntryData>)

    // Atomic full-DB restore used by synchronization
    @Transaction
    fun replaceAllAppData(
        humans: List<Human>,
        debts: List<Debt>,
        financeCategories: List<FinanceCategoryData>,
        finances: List<FinanceData>,
        goals: List<GoalData>,
        goalDeposits: List<GoalDepositData>,
        journalEntries: List<JournalEntryData> = emptyList(),
        expenseLimits: List<ExpenseLimitData> = emptyList(),
        bankAccounts: List<BankAccountData> = emptyList(),
        bankBatches: List<BankBatchData> = emptyList(),
        bankEntries: List<BankEntryData> = emptyList(),
    ) {
        RepaymentPolicy.validate(debts.map { it.toDomain() })
        // Delete children before parents to respect FK constraints
        invalidateBankApprovals()
        clearBankEntries()
        clearBankBatches()
        clearBankAccounts()
        deleteAllFinances()
        deleteAllGoalDeposits()
        deleteAllDebts()
        deleteAllHumans()
        deleteAllFinanceCategories()
        deleteAllGoals()
        // Insert parents before children
        insertAllHumans(humans)
        insertAllJournalEntries(journalEntries)
        insertAllFinanceCategories(financeCategories)
        insertAllGoals(goals)
        insertAllDebts(debts)
        insertAllFinances(finances)
        insertAllGoalDeposits(goalDeposits)
        insertExpenseLimits(expenseLimits)
        restoreAccounts(bankAccounts)
        restoreBatches(bankBatches)
        restoreEntries(bankEntries)
    }
}

data class LatestGoalTopUp(val goalId: Int, val date: Long)
