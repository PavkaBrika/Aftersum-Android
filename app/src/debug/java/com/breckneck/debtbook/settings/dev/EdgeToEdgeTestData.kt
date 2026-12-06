package com.breckneck.debtbook.settings.dev

import android.content.Context
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.model.CardMode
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
        val names = getAllHuman().map { it.name }
        val note = context.getString(R.string.dev_edge_data_note)
        var added = false
        val journal = label(0, R.string.dev_edge_data_journal)
        if (names.none { it.startsWith(labelPrefix(0)) }) {
            insertHuman(Human(0, journal, BigDecimal.ZERO, currency, cardMode = CardMode.JOURNAL.name))
            val ownerId = getLastHumanId()
            insertAllJournalEntries(days.mapIndexed { index, day ->
                val amount = if (index % 3 == 0) -250 else 450 + index * 35
                JournalEntryData(0, ownerId, amount.toBigDecimal(), day, note, UUID.randomUUID().toString())
            })
            added = true
        }
        for (number in 1..16) {
            if (names.any { it.startsWith(labelPrefix(number)) }) continue
            val history = if (number <= 2) days else days.takeLast(1)
            val sign = if (number % 2 == 0) -1 else 1
            val amounts = history.indices.map { (sign * (500 + 120 * number + 90 * it)).toBigDecimal() }
            val name = label(number, R.string.dev_edge_data_debt)
            insertHuman(Human(0, name, amounts.sumOf { it }, currency, openingAdjustment = BigDecimal.ZERO))
            val ownerId = getLastHumanId()
            insertAllDebts(history.mapIndexed { index, day ->
                Debt(0, amounts[index], ownerId, note, day, dueDay = dueDay, recordedAsLoan = true)
            })
            if (number == 1 || number >= 15) {
                val loan = getAllDebtsById(ownerId).first { it.date == history.first() }
                val repayment = if (number == 1) BigDecimal("100") else loan.sum.abs()
                saveDebt(Debt(
                    0, repayment * (-sign).toBigDecimal(), ownerId, note, days.last(),
                    repaymentOfId = loan.id, operationId = UUID.randomUUID().toString(),
                ))
            }
            added = true
        }
        return added
    }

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
                            it.financeCategoryData.name.startsWith(labelPrefix(number))
                    }
                    val categoryId = category?.financeCategoryData?.id ?: insertFinanceCategory(
                        FinanceCategoryData(0, label(number, resource), state, color, icons[(number - 1) % icons.size]),
                    ).toInt()
                    val existing = category?.financeDataList.orEmpty().filter { it.currency == currency }
                    val seedDays = when {
                        number == 1 && existing.isEmpty() -> days
                        existing.none { (it.calendarDay ?: LedgerDate.fromDate(it.date)) == today } -> listOf(today)
                        else -> emptyList()
                    }
                    seedDays.forEachIndexed { index, day ->
                        val amount = if (income) 560 + 85 * number + 25 * index else 160 + 40 * number + 15 * index
                        add(FinanceData(0, amount.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)), note,
                            categoryId, currency, day))
                    }
                }
            }
        }
        insertAllFinances(entries)
        return entries.isNotEmpty()
    }

    private fun AppDao.addGoals(currency: String, days: List<String>, dueDay: String): Boolean {
        val names = getAllGoals().map { it.name }
        val created = requireNotNull(LedgerDate.localDate(days.first()))
        val deadline = requireNotNull(LedgerDate.localDate(dueDay))
        var added = false
        for (number in 1..12) {
            if (names.any { it.startsWith(labelPrefix(number)) }) continue
            val history = if (number == 1) days else listOf(days.first(), days.last())
            val amounts = history.indices.map { index ->
                (if (index % 4 == 3) -75 else 140 + 20 * number + 10 * index).toBigDecimal()
            }
            val saved = amounts.sumOf { it }
            val target = if (number >= 10) saved else saved + BigDecimal("5000")
            val id = insertGoal(GoalData(
                0, label(number, R.string.dev_edge_data_goal), target, saved, currency,
                photoPath = null, creationDate = created, goalDate = deadline,
                openingAdjustment = BigDecimal.ZERO, goalDay = dueDay,
            )).toInt()
            insertAllGoalDeposits(history.mapIndexed { index, day ->
                GoalDepositData(0, amounts[index], requireNotNull(LedgerDate.localDate(day)), id, isInitial = index == 0)
            })
            added = true
        }
        return added
    }

    private fun label(number: Int, label: Int) = labelPrefix(number) + context.getString(label)

    private fun labelPrefix(number: Int) = "E2E · $number · "

    private companion object {
        val icons = listOf(0x1F4DA, 0x1F6D2, 0x2615, 0x1F4B0)
    }
}
