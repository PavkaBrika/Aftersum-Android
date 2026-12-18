package com.breckneck.debtbook.core.subscription

import android.content.Context
import androidx.core.content.edit
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.model.ExpensePreset
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.ExpenseLimitData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.OrderLinkData
import entity.WorkOrderData
import java.math.BigDecimal
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sharedprefs.SharedPrefsSettingsStorageImpl

/** Seed the separate demo once, before first-run routing. Never overwrite an existing book. */
internal suspend fun Context.preparePlusDemo(): Boolean {
    if (!BuildConfig.PLUS_DEMO) return false
    check(packageName.endsWith(".plusdemo") && BuildConfig.PAYMENTS_URL.isEmpty())
    val preferences = getSharedPreferences("plus_demo", Context.MODE_PRIVATE)
    if (preferences.getBoolean("examples_added", false)) return false
    return withContext(Dispatchers.IO) {
        val currency = "RUB"
        val db = AppDataBase(applicationContext)
        val dao = db.appDao()
        val plans = db.planDao()
        val added = db.runInTransaction<Boolean> {
            if (dao.hasFinanceEntries() || dao.hasDebtPeople() || dao.hasGoalEntries() ||
                plans.orders().isNotEmpty() || plans.limits().isNotEmpty()
            ) return@runInTransaction false
            val categories = dao.getAllFinanceCategories().filterNot { it.archived }
            val cafe = categories.firstOrNull { it.name == ExpensePreset.DINING.english }?.id
                ?: return@runInTransaction false
            val food = categories.firstOrNull { it.name == "Food" }?.id ?: return@runInTransaction false
            val income = categories.firstOrNull { it.name == "Salary" }?.id ?: return@runInTransaction false
            val today = LedgerDate.today()
            val now = LedgerDate.pickerMillis(today)
            fun day(delta: Int) = LedgerDate.dayFromPickerMillis(now + delta * DAY_MS)
            fun date(day: String) = requireNotNull(LedgerDate.localDate(day))
            val previousMonth = LedgerDate.fromDate(Calendar.getInstance().apply {
                time = date(today)
                add(Calendar.MONTH, -1)
            }.time)
            fun entry(day: String, categoryId: Int, amount: Int, label: Int) = FinanceData(
                0, amount.toBigDecimal(), date(day), getString(label), categoryId, currency, day,
            )
            dao.insertAllFinances(listOf(
                entry(previousMonth, cafe, 590, R.string.demo_lunch),
                entry(previousMonth, food, 3200, R.string.demo_groceries),
                entry(day(-14), food, 2450, R.string.demo_groceries),
                entry(day(-7), cafe, 780, R.string.demo_lunch),
                entry(today, income, 25000, R.string.dev_demo_order),
                entry(today, cafe, 960, R.string.demo_lunch),
                entry(today, food, 1850, R.string.demo_groceries),
            ))
            plans.saveLimits(listOf(ExpenseLimitData(cafe, currency, 1500.toBigDecimal(), true)))
            val orderId = plans.insertOrder(WorkOrderData(0, getString(R.string.demo_order), currency)).toInt()
            plans.insertLinks(dao.getAllFinances().filter { it.calendarDay == today && it.financeCategoryId != food }
                .map { OrderLinkData(it.id, orderId) })

            dao.insertHuman(Human(0, getString(R.string.demo_customer), 12400.toBigDecimal(), currency, BigDecimal.ZERO))
            val customer = dao.getLastHumanId()
            dao.insertAllDebts(listOf(
                Debt(0, 7900.toBigDecimal(), customer, getString(R.string.demo_order), day(-12),
                    dueDay = day(-2), recordedAsLoan = true),
                Debt(0, 4500.toBigDecimal(), customer, getString(R.string.demo_delivery), day(-5),
                    dueDay = today, recordedAsLoan = true),
            ))
            dao.insertHuman(Human(0, getString(R.string.dev_demo_supplier), (-4200).toBigDecimal(), currency, BigDecimal.ZERO))
            dao.insertDebt(Debt(0, (-4200).toBigDecimal(), dao.getLastHumanId(), getString(R.string.dev_demo_supplies),
                day(-8), dueDay = day(3), recordedAsLoan = true))
            fun goal(label: Int, target: Int, saved: Int, due: Int) {
                val opened = date(day(-21))
                val id = dao.insertGoal(GoalData(0, getString(label), target.toBigDecimal(), saved.toBigDecimal(),
                    currency, null, opened, date(day(due)), openingAdjustment = BigDecimal.ZERO, goalDay = day(due)))
                dao.insertGoalDeposit(GoalDepositData(0, saved.toBigDecimal(), opened, id.toInt(), isInitial = true))
            }
            goal(R.string.demo_headphones, 18000, 12000, 6)
            goal(R.string.demo_trip, 90000, 24000, 60)
            true
        }
        if (added) {
            SharedPrefsSettingsStorageImpl(applicationContext).apply {
                setDefaultCurrency(currency)
                setFinanceCurrency(currency)
            }
        }
        preferences.edit(commit = true) { putBoolean("examples_added", true) }
        added
    }
}
