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

internal class ReportTestData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val defaultCurrency: GetDefaultCurrency,
    private val financeCurrency: GetFinanceCurrency,
) {
    fun add(): Boolean {
        val currency = normalizeCurrencyCode(defaultCurrency.execute())
        val financeCode = normalizeCurrencyCode(financeCurrency.execute(defaultCurrency::execute))
        val today = LedgerDate.pickerMillis(LedgerDate.today())
        val days = List(1_000) { LedgerDate.dayFromPickerMillis(today - TimeUnit.DAYS.toMillis(it.toLong())) }
        val dates = days.map { requireNotNull(LedgerDate.localDate(it)) }
        val dueDay = LedgerDate.dayFromPickerMillis(today + TimeUnit.DAYS.toMillis(14))
        val database = AppDataBase(context)
        return database.runInTransaction<Boolean> {
            val dao = database.appDao()
            val peopleAdded = dao.addPeople(currency, days, dueDay)
            val financesAdded = dao.addFinances(financeCode, days, dates)
            val goalsAdded = dao.addGoals(currency, dates, dueDay)
            peopleAdded || financesAdded || goalsAdded
        }
    }

    private fun AppDao.addPeople(currency: String, days: List<String>, dueDay: String): Boolean {
        val people = getAllHuman()
        val note = context.getString(R.string.dev_report_data_note)
        var added = false
        // Keep the first journal and the 16 long loan histories from older dev builds.
        for (number in listOf(0) + (121..131)) {
            val journalId = people.firstOrNull { matchesLabel(it.name, number) && it.cardMode == CardMode.JOURNAL.name }?.id
                ?: createPerson(label(number, R.string.dev_report_data_journal), currency, CardMode.JOURNAL)
            val count = getJournalEntries(journalId).size
            if (count >= 80) continue
            insertAllJournalEntries((count until 80).map { index ->
                val amount = if (index % 3 == 0) -250 else 450 + index * 35
                JournalEntryData(0, journalId, amount.toBigDecimal(), days[index], note, UUID.randomUUID().toString())
            })
            added = true
        }

        for (number in 1..120) {
            val ownerId = people.firstOrNull { matchesLabel(it.name, number) && it.cardMode == CardMode.DEBTS.name }?.id
                ?: createPerson(label(number, R.string.dev_report_data_debt), currency, CardMode.DEBTS)
            val existing = getAllDebtsById(ownerId)
            val history = PersonDebtHistory.from(existing.map(Debt::toDomain))
            val sign = if (number % 2 == 0) -1 else 1
            // Including repayments, 16 long histories of 56 rows and 104 of 26 total 3,600 rows.
            val longHistory = number <= 16
            val open = days.take(if (longHistory) 23 else 15).drop(history.openLoans.size).mapIndexed { index, day ->
                val amount = (sign * (500 + 120 * number + 90 * index)).toBigDecimal()
                Debt(0, amount, ownerId, note, day, dueDay = dueDay, recordedAsLoan = true)
            }
            val settled = days.take(if (longHistory) 16 else 5).drop(history.settledLoans.size).mapIndexed { index, day ->
                val amount = (sign * (200 + 45 * number + 20 * index)).toBigDecimal()
                Debt(0, amount, ownerId, note, day, recordedAsLoan = true)
            }
            if (open.isEmpty() && settled.isEmpty()) continue
            insertAllDebts(open + settled)

            val previousIds = existing.mapTo(mutableSetOf()) { it.id }
            val addedLoans = getAllDebtsById(ownerId).filter { it.id !in previousIds }
            val repayments = addedLoans.filter { it.dueDay == null }.map { loan ->
                repayment(loan, loan.sum.negate(), note, days.first())
            }.toMutableList()
            if (history.openLoans.none { it.repayments.isNotEmpty() }) {
                addedLoans.firstOrNull { it.dueDay != null }?.let { loan ->
                    repayments.add(repayment(loan, (-sign * 100).toBigDecimal(), note, days.first()))
                }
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

    private fun AppDao.addFinances(currency: String, days: List<String>, dates: List<Date>): Boolean {
        val categories = getAllFinanceCategoriesWithFinances()
        val otherCurrencies = listOf("USD", "EUR", "RUB").filterNot { it == currency }
        val note = context.getString(R.string.dev_report_data_note)
        var added = false
        for (state in FinanceCategoryStateData.entries) {
            val income = state == FinanceCategoryStateData.INCOME
            val names = context.resources.getStringArray(
                if (income) R.array.dev_report_income_categories else R.array.dev_report_expense_categories,
            )
            val entriesPerCategory = if (income) 40 else 80
            for (number in 1..100) {
                val category = categories.firstOrNull {
                    val row = it.financeCategoryData
                    row.state == state && !row.archived && matchesLabel(row.name, number)
                }
                val name = names[(number - 1) % names.size]
                val categoryId = category?.financeCategoryData?.id ?: insertFinanceCategory(
                    FinanceCategoryData(0, labelPrefix(number) + name, state,
                        colors[(number - 1) % colors.size], icons[(number - 1) % icons.size]),
                ).toInt()
                val existing = category?.financeDataList.orEmpty()
                // The original 12 categories need a scrollable history even on day one of a month.
                val todayTarget = if (number <= 12) 12 else 1
                val todayCount = existing.count {
                    it.currency == currency && (it.calendarDay ?: LedgerDate.fromDate(it.date)) == days.first()
                }
                val missingToday = (todayTarget - todayCount).coerceAtLeast(0)
                val count = maxOf(entriesPerCategory - existing.size, missingToday)
                if (count == 0) continue
                insertAllFinances(List(count) { offset ->
                    val index = existing.size + offset
                    val ago = when {
                        offset < missingToday -> 0
                        index < 32 -> (index - todayTarget + 1).coerceAtLeast(1)
                        // Spread the remaining rows over the full 1,000-day range.
                        else -> 21 + ((index - 32) * 100 + number - 1) % (days.size - 21)
                    }
                    val code = when {
                        ago <= 20 -> currency
                        index % 8 == 4 -> otherCurrencies[0]
                        index % 8 == 6 -> otherCurrencies[1]
                        else -> currency
                    }
                    val amount = if (income) 560 + 85 * number + 25 * index else 160 + 40 * number + 15 * index
                    val date = Date(dates[ago].time + TimeUnit.MINUTES.toMillis((number + index).toLong()))
                    FinanceData(0, amount.toBigDecimal(), date, if (ago == 0) note else name, categoryId, code, days[ago])
                })
                added = true
            }
        }
        return added
    }

    private fun AppDao.addGoals(currency: String, dates: List<Date>, dueDay: String): Boolean {
        val goals = getAllGoals()
        val deadline = requireNotNull(LedgerDate.localDate(dueDay))
        var added = false
        for (number in 1..40) {
            val goal = goals.firstOrNull { matchesLabel(it.name, number) }
            val amount = (90 + 10 * number).toBigDecimal()
            if (goal == null) {
                val deposits = List(80) { index -> if (index % 5 == 4) -amount else amount }
                val saved = deposits.sumOf { it }
                val target = if (number % 5 == 0) saved else saved * 2.toBigDecimal()
                val id = insertGoal(GoalData(
                    0, label(number, R.string.dev_report_data_goal), target, saved, currency,
                    photoPath = null, creationDate = dates[790], goalDate = deadline,
                    openingAdjustment = BigDecimal.ZERO, goalDay = dueDay,
                )).toInt()
                insertAllGoalDeposits(deposits.mapIndexed { index, sum ->
                    GoalDepositData(0, sum, dates[790 - index * 10], id, isInitial = index == 0)
                })
            } else {
                // Top up old sample histories in pairs without changing the saved balance.
                val existing = getGoalDepositsByGoalId(goal.id).size
                if (existing >= 80) continue
                val pairs = (80 - existing + 1) / 2
                val availableDays = dates.take(pairs).filter { it >= goal.creationDate }
                insertAllGoalDeposits((0 until pairs).flatMap { index ->
                    val date = availableDays.getOrNull(index) ?: goal.creationDate
                    listOf(
                        GoalDepositData(0, amount, date, goal.id),
                        GoalDepositData(0, -amount, Date(date.time + TimeUnit.HOURS.toMillis(3)), goal.id),
                    )
                })
            }
            added = true
        }
        return added
    }

    private fun label(number: Int, label: Int) = labelPrefix(number) + context.getString(label)

    private fun labelPrefix(number: Int) = "REPORT · $number · "

    private fun matchesLabel(name: String, number: Int) =
        name.startsWith(labelPrefix(number)) || name.startsWith("EDGE · $number · ") || name.startsWith("E2E · $number · ")

    private companion object {
        val colors = listOf("#C5E1A5", "#FFCCBC", "#B3E5FC", "#FFE082", "#CE93D8", "#80CBC4", "#F48FB1")
        val icons = listOf(0x1F4DA, 0x1F6D2, 0x2615, 0x1F4B0, 0x1F3E0, 0x1F381, 0x1F697, 0x1F455)
    }
}
