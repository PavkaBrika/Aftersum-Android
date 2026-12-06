package com.breckneck.debtbook.settings.dev

import android.content.Context
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.normalizeCurrencyCode
import dagger.hilt.android.qualifiers.ApplicationContext
import database.AppDao
import database.AppDataBase
import entity.Debt
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.JournalEntryData
import java.math.BigDecimal
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import util.FinanceCategoryStateData

internal class EdgeToEdgeTestData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val defaultCurrency: GetDefaultCurrency,
    private val financeCurrency: GetFinanceCurrency,
) {
    fun add(): Boolean {
        val currency = normalizeCurrencyCode(defaultCurrency.execute())
        val financeCode = normalizeCurrencyCode(financeCurrency.execute(defaultCurrency::execute))
        val today = LedgerDate.pickerMillis(LedgerDate.today())
        val days = (20 downTo 0).map { LedgerDate.dayFromPickerMillis(today - TimeUnit.DAYS.toMillis(it.toLong())) }
        val dueDay = LedgerDate.dayFromPickerMillis(today + TimeUnit.DAYS.toMillis(14))
        val database = AppDataBase(context)
        return database.runInTransaction<Boolean> {
            val dao = database.appDao()
            val peopleAdded = dao.addPeople(currency, days, dueDay)
            val financesAdded = dao.addFinances(financeCode, days)
            val goalsAdded = dao.addGoals(currency, days, dueDay)
            peopleAdded || financesAdded || goalsAdded
        }
    }

    private fun AppDao.addPeople(currency: String, days: List<String>, dueDay: String): Boolean {
        val people = getAllHuman()
        val note = context.getString(R.string.dev_edge_data_note)
        val journalId = people.firstOrNull { matchesLabel(it.name, 0) && it.cardMode == CardMode.JOURNAL.name }?.id
            ?: createPerson(label(0, R.string.dev_edge_data_journal), currency, CardMode.JOURNAL)
        val journalCount = getJournalEntries(journalId).size
        val journalEntries = days.drop(journalCount).mapIndexed { index, day ->
            val amount = if (index % 3 == 0) -250 else 450 + index * 35
            JournalEntryData(0, journalId, amount.toBigDecimal(), day, note, UUID.randomUUID().toString())
        }
        insertAllJournalEntries(journalEntries)

        var added = journalEntries.isNotEmpty()
        for (number in 1..16) {
            val ownerId = people.firstOrNull { matchesLabel(it.name, number) && it.cardMode == CardMode.DEBTS.name }?.id
                ?: createPerson(label(number, R.string.dev_edge_data_debt), currency, CardMode.DEBTS)
            val existing = getAllDebtsById(ownerId)
            val history = PersonDebtHistory.from(existing.map(Debt::toDomain))
            val sign = if (number % 2 == 0) -1 else 1
            val open = days.drop(history.openLoans.size).mapIndexed { index, day ->
                val amount = (sign * (500 + 120 * number + 90 * index)).toBigDecimal()
                Debt(0, amount, ownerId, note, day, dueDay = dueDay, recordedAsLoan = true)
            }
            val settled = days.take(16).drop(history.settledLoans.size).mapIndexed { index, day ->
                val amount = (sign * (200 + 45 * number + 20 * index)).toBigDecimal()
                Debt(0, amount, ownerId, note, day, recordedAsLoan = true)
            }
            if (open.isEmpty() && settled.isEmpty()) continue
            insertAllDebts(open + settled)

            val previousIds = existing.mapTo(mutableSetOf()) { it.id }
            val addedLoans = getAllDebtsById(ownerId).filter { it.id !in previousIds }
            val repayments = addedLoans.filter { it.dueDay == null }.map { loan ->
                repayment(loan, loan.sum.negate(), note, days.last())
            }.toMutableList()
            addedLoans.firstOrNull { it.dueDay != null }?.let { loan ->
                repayments.add(repayment(loan, (-sign * 100).toBigDecimal(), note, days.last()))
            }
            insertAllDebts(repayments)
            addSum(ownerId, BigDecimal.ZERO)
            added = true
        }
        return added
    }

    private fun AppDao.createPerson(name: String, currency: String, mode: CardMode): Int {
        insertHuman(Human(0, name, BigDecimal.ZERO, currency, cardMode = mode.name))
        return getLastHumanId()
    }

    private fun repayment(loan: Debt, amount: BigDecimal, note: String, day: String) = Debt(
        0, amount, loan.idHuman, note, day, repaymentOfId = loan.id, operationId = UUID.randomUUID().toString(),
    )

    private fun AppDao.addFinances(currency: String, days: List<String>): Boolean {
        val categories = getAllFinanceCategoriesWithFinances()
        val today = days.last()
        val note = context.getString(R.string.dev_edge_data_note)
        val entries = buildList {
            for (state in FinanceCategoryStateData.entries) {
                val income = state == FinanceCategoryStateData.INCOME
                val resource = if (income) R.string.dev_edge_data_income else R.string.dev_edge_data_expense
                val color = if (income) "#C5E1A5" else "#FFCCBC"
                for (number in 1..12) {
                    val category = categories.firstOrNull {
                        it.financeCategoryData.state == state &&
                            matchesLabel(it.financeCategoryData.name, number)
                    }
                    val categoryId = category?.financeCategoryData?.id ?: insertFinanceCategory(
                        FinanceCategoryData(0, label(number, resource), state, color, icons[(number - 1) % icons.size]),
                    ).toInt()
                    val entryDays = category?.financeDataList.orEmpty().filter { it.currency == currency }
                        .groupingBy { it.calendarDay ?: LedgerDate.fromDate(it.date) }.eachCount()
                    val pastDays = days.dropLast(1).filter { it !in entryDays }
                    val todayCount = entryDays[today] ?: 0
                    val seedDays = pastDays + List((12 - todayCount).coerceAtLeast(0)) { today }
                    seedDays.forEachIndexed { index, day ->
                        val amount = if (income) 560 + 85 * number + 25 * index else 160 + 40 * number + 15 * index
                        val date = requireNotNull(LedgerDate.localDate(day)).apply {
                            time += TimeUnit.MINUTES.toMillis(index.toLong())
                        }
                        add(FinanceData(0, amount.toBigDecimal(), date, note,
                            categoryId, currency, day))
                    }
                }
            }
        }
        insertAllFinances(entries)
        return entries.isNotEmpty()
    }

    private fun AppDao.addGoals(currency: String, days: List<String>, dueDay: String): Boolean {
        val goals = getAllGoals()
        val created = requireNotNull(LedgerDate.localDate(days.first()))
        val deadline = requireNotNull(LedgerDate.localDate(dueDay))
        var added = false
        for (number in 1..12) {
            val goal = goals.firstOrNull { matchesLabel(it.name, number) }
            val goalId = goal?.id ?: createGoal(number, currency, created, deadline, dueDay)
            val recordedDays = getGoalDepositsByGoalId(goalId).mapTo(mutableSetOf()) { LedgerDate.fromDate(it.date) }
            val firstDay = LedgerDate.fromDate(goal?.creationDate ?: created)
            val missingDays = days.filter { it >= firstDay && it !in recordedDays }
            if (missingDays.isEmpty()) continue
            val amount = (140 + 20 * number).toBigDecimal()
            insertAllGoalDeposits(missingDays.flatMap { day ->
                val date = requireNotNull(LedgerDate.localDate(day))
                val later = Date(date.time + TimeUnit.HOURS.toMillis(3))
                listOf(GoalDepositData(0, amount, date, goalId), GoalDepositData(0, amount.negate(), later, goalId))
            })
            added = true
        }
        return added
    }

    private fun AppDao.createGoal(number: Int, currency: String, created: Date, deadline: Date, dueDay: String): Int {
        val saved = (450 + 90 * number).toBigDecimal()
        val target = if (number >= 10) saved else saved + BigDecimal("5000")
        val id = insertGoal(GoalData(
            0, label(number, R.string.dev_edge_data_goal), target, saved, currency,
            photoPath = null, creationDate = created, goalDate = deadline,
            openingAdjustment = BigDecimal.ZERO, goalDay = dueDay,
        )).toInt()
        insertGoalDeposit(GoalDepositData(0, saved, created, id, isInitial = true))
        return id
    }

    private fun label(number: Int, label: Int) = labelPrefix(number) + context.getString(label)

    private fun labelPrefix(number: Int) = "EDGE · $number · "

    private fun matchesLabel(name: String, number: Int) =
        name.startsWith(labelPrefix(number)) || name.startsWith("E2E · $number · ")

    private companion object {
        val icons = listOf(0x1F4DA, 0x1F6D2, 0x2615, 0x1F4B0)
    }
}
