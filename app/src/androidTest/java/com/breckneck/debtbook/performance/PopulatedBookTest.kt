package com.breckneck.debtbook.performance

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDao
import database.AppDataBase
import entity.Debt
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.JournalEntryData
import java.math.BigDecimal
import java.util.Date
import java.util.concurrent.TimeUnit
import org.junit.Assume.assumeTrue
import org.junit.Test
import util.FinanceCategoryStateData

/** Run explicitly on a new, isolated load-test installation. No deletion or replacement of existing books. */
class PopulatedBookTest {
    private val today = LedgerDate.pickerMillis(LedgerDate.today())
    private fun day(ago: Int) = LedgerDate.dayFromPickerMillis(today - TimeUnit.DAYS.toMillis(ago.toLong()))
    private val days = List(1000, ::day)
    private val localNoon = days.map { requireNotNull(LedgerDate.localDate(it)).time }
    private fun currency(i: Int) = when (i % 13) { 4 -> "USD"; 8 -> "EUR"; else -> "RUB" }

    @Test fun populate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName == "com.breckneck.debtbook.loadtest")
        val db = AppDataBase(context)
        val dao = db.appDao()
        db.runInTransaction {
            check(!dao.hasFinanceEntries() && !dao.hasDebtPeople() && !dao.hasGoalEntries())
            dao.finances()
            dao.people()
            dao.goals()
        }
        val onboarding = (context.applicationContext as App).onboarding
        FirstEntrySection.entries.forEach {
            onboarding.recordCreated(it)
            onboarding.claimAddTip(it)
        }
        check(context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putString("finance_currency", "RUB")
            .putString("default_currency", "RUB")
            .putString("finance_feed_interval", "MONTH")
            .putBoolean("ads_disabled", true)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE)
            .commit())
    }

    private fun AppDao.finances() {
        val categories = getAllFinanceCategories().groupBy { it.state }
        val notes = listOf("Продукты", "Такси", "Coffee", "Метро", "Ужин", "Для дома", "Аптека", "Подписка")
        insertAllFinances(List(12_000) { i ->
            val ago = (11_999 - i) / 12
            val income = i % 17 == 0
            val options = categories.getValue(if (income) FinanceCategoryStateData.INCOME else FinanceCategoryStateData.EXPENSE)
            val amount = if (income) 5300 + i % 2000 else 90 + i * 19 % 900
            FinanceData(0, amount.toBigDecimal(), Date(localNoon[ago] + i % 12 * 3_600_000L),
                if (income) "Оплата работы" else notes[i % notes.size], options[i % options.size].id,
                currency(i), days[ago])
        })
    }

    private fun AppDao.people() {
        val names = listOf("Анна", "Максим", "Ирина", "Кирилл", "Алексей", "Вера", "Наталья", "Игорь")
        repeat(132) { i ->
            val journal = i >= 120
            insertHuman(Human(0, "${names[i % names.size]} №${i + 1}", BigDecimal.ZERO, currency(i),
                cardMode = if (journal) "JOURNAL" else "DEBTS"))
            val id = getLastHumanId()
            if (journal) {
                insertAllJournalEntries(List(80) { n ->
                    JournalEntryData(0, id, (if (n % 3 == 0) -200 else 300).toBigDecimal(),
                        days[79 - n], "Общий счёт", "journal-$id-$n")
                })
            } else {
                insertAllDebts(List(20) { n ->
                    val sign = if ((i + n) % 3 == 0) -1 else 1
                    Debt(0, (sign * (350 + 7 * i + 20 * n)).toBigDecimal(), id, "В долг",
                        days[(19 - n) * 12], dueDay = day(i % 30 - 15), recordedAsLoan = true)
                })
                insertAllDebts(getAllDebtsById(id).sortedBy { it.id }.take(10).map { loan ->
                    Debt(0, -loan.sum, id, "Возврат", days[0], repaymentOfId = loan.id, operationId = "repay-${loan.id}")
                })
                addSum(id, BigDecimal.ZERO)
            }
        }
    }

    private fun AppDao.goals() {
        val goals = listOf("Отпуск", "Ноутбук", "Ремонт", "Автомобиль", "Велосипед", "Курс английского")
        repeat(40) { i ->
            val amount = (90 + i * 10).toBigDecimal()
            val saved = amount * 80.toBigDecimal()
            val due = day(-60 - i)
            val id = insertGoal(GoalData(0, "${goals[i % goals.size]} №${i + 1}",
                if (i >= 32) saved else saved * 2.toBigDecimal(), saved, currency(i), null,
                Date(localNoon[790]), LedgerDate.localDate(due), BigDecimal.ZERO, due)).toInt()
            insertAllGoalDeposits(List(80) { n -> GoalDepositData(0, amount, Date(localNoon[790 - n * 10]), id) })
        }
    }
}
