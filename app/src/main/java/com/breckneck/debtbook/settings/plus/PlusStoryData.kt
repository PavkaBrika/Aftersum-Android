package com.breckneck.debtbook.settings.plus

import android.content.Context
import com.breckneck.debtbook.R
import com.breckneck.debtbook.finance.comparison.compareExpenses
import com.breckneck.debtbook.finance.comparison.expenseRanges
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.overview.OverviewData
import com.breckneck.debtbook.overview.OverviewSnapshot
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import java.math.BigDecimal
import java.util.Date
import util.DeviceCurrency

/** Fixed illustrative dates and isolated records. Nothing here can reach a user's ledger or billing. */
internal class PlusStoryData(context: Context) {
    val currency = DeviceCurrency.get(context)
    val today = "2026-12-18"
    private val lunch = context.getString(R.string.plus_name_lunch)
    private val dinner = context.getString(R.string.plus_name_dinner)
    private val cafe = FinanceCategory(1, context.getString(R.string.plus_name_cafe),
        FinanceCategoryState.EXPENSE, "#C6E4AC", "☕".codePointAt(0))
    private val food = FinanceCategory(2, context.getString(R.string.plus_name_groceries),
        FinanceCategoryState.EXPENSE, "#FFD08B", "🛒".codePointAt(0))

    fun money(n: Int) = n.toBigDecimal().financeMoney(currency).replace(' ', '\u00a0')

    private fun FinanceCategory.entry(n: Int, day: String = today, note: String? = null) =
        Finance(sum = n.toBigDecimal(), date = Date(0), info = note, financeCategoryId = id,
            currency = currency, calendarDay = day)

    private fun FinanceCategory.group(vararg entries: Finance) =
        FinanceCategoryWithFinances(this, financeList = entries.toMutableList())

    val monthly by lazy {
        compareExpenses(listOf(
            cafe.group(cafe.entry(960, today, lunch), cafe.entry(780, "2026-12-11", lunch),
                cafe.entry(590, "2026-11-18", lunch)),
            food.group(food.entry(4300), food.entry(3200, "2026-11-18")),
        ), currency, expenseRanges(today, weekly = false), subscribed = true)
    }

    val weekly by lazy {
        compareExpenses(listOf(
            cafe.group(cafe.entry(1600, "2026-12-13", dinner), cafe.entry(800, "2026-12-07", lunch),
                cafe.entry(800, "2026-12-06", lunch)),
            food.group(food.entry(6000, "2026-12-07"), food.entry(6400, "2026-12-02")),
        ), currency, expenseRanges(today, weekly = true), subscribed = true)
    }

    val coffee = BookEntry(cafe, cafe.entry(960, note = lunch))
    val groceries = BookEntry(food, food.entry(3650))
    val cafeLimit = LimitProgress(ExpenseLimit(1, currency, 800.toBigDecimal()), cafe, listOf(coffee))
    val foodLimit = LimitProgress(ExpenseLimit(2, currency, 5000.toBigDecimal()), food, listOf(groceries))

    private val payment = cafe.copy(id = 3, state = FinanceCategoryState.INCOME)
    val studio = OrderReport(WorkOrder(1, context.getString(R.string.plus_name_studio), currency), listOf(groceries))
    val installation = OrderReport(WorkOrder(2, context.getString(R.string.order_hint), currency),
        listOf(BookEntry(payment, payment.entry(25000))))
    val net = installation.copy(entries = installation.entries + coffee)

    private fun loan(id: Int, amount: Int, name: String, paid: Int = 0): DatedLoan {
        val person = HumanDomain(id, name, (amount - paid).toBigDecimal(), currency)
        val debt = DebtDomain(id, amount.toBigDecimal(), id, null, "2026-12-11", dueDay = today)
        val repayment = DebtDomain(3, (-paid).toBigDecimal(), id, null, today, repaymentOfId = id)
        return DatedLoan(person, LoanHistory(debt, listOfNotNull(repayment.takeIf { paid > 0 }),
            person.sumDebt.abs(), paid > 0), today)
    }

    val original = loan(1, 12400, context.getString(R.string.plus_name_customer))
    val repaid = loan(1, 12400, original.person.name, 2400)
    val supplier = loan(2, -4200, context.getString(R.string.plus_name_supplies))
    val purchase by lazy {
        UntilIncome(listOf(supplier), currency, today, "2026-12-19",
            18000.toBigDecimal(), 8000.toBigDecimal(), 1000.toBigDecimal())
    }

    private fun goal(id: Int, name: String) = Goal(id, name, 18000.toBigDecimal(), BigDecimal.ZERO,
        currency, photoPath = null, creationDate = Date(0), goalDate = null)
    val trip = goal(1, context.getString(R.string.plus_name_trip))
    val headphones = goal(2, context.getString(R.string.plus_name_headphones))
    val split by lazy { GoalSplitRule(trip.id, headphones.id, 70).preview(trip, headphones, 10000.toBigDecimal()) }

    val overview by lazy {
        OverviewData(OverviewSnapshot(emptyList(), emptyList(), emptyMap(), emptyList(),
            listOf(cafe.group(coffee.finance), food.group(groceries.finance))), today, currency)
    }
}
