package com.breckneck.debtbook.overview

import com.breckneck.debtbook.debt.main.DebtListBalance
import com.breckneck.debtbook.debt.main.DebtOverview
import com.breckneck.debtbook.goal.main.mapper.toUi
import com.breckneck.debtbook.goal.main.model.GoalUi
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.model.ExpenseLimit
import com.breckneck.deptbook.domain.model.FinanceBook
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.LimitProgress
import com.breckneck.deptbook.domain.model.LoanCheck
import com.breckneck.deptbook.domain.model.activeLimits
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import java.io.Serializable
import java.math.BigDecimal
import java.util.TreeMap

internal fun String.shiftDays(count: Int) =
    LedgerDate.dayFromPickerMillis(LedgerDate.pickerMillis(this) + count * 86_400_000L)

internal fun daysUntil(today: String, day: String) =
    ((LedgerDate.pickerMillis(day) - LedgerDate.pickerMillis(today)) / 86_400_000L).toInt()

internal enum class PeriodChoice { MONTH, WEEK, THIRTY_DAYS, CUSTOM }

internal data class OverviewRange(val start: String, val end: String, val choice: PeriodChoice) : Serializable {
    fun valid(today: String) = start < end && end <= today &&
        LedgerDate.canonical(start) == start && LedgerDate.canonical(end) == end

    companion object {
        fun resolve(today: String, saved: OverviewRange? = null): OverviewRange {
            if (saved?.choice == PeriodChoice.CUSTOM && saved.valid(today)) return saved
            val first = today.dropLast(2) + "01"
            return when {
                saved?.choice == PeriodChoice.THIRTY_DAYS -> OverviewRange(today.shiftDays(-29), today, PeriodChoice.THIRTY_DAYS)
                saved?.choice == PeriodChoice.WEEK || today == first -> OverviewRange(today.shiftDays(-6), today, PeriodChoice.WEEK)
                else -> OverviewRange(first, today, PeriodChoice.MONTH)
            }
        }
    }
}

internal data class DatedLoan(
    val id: Int, val personId: Int, val name: String, val purpose: String?,
    val currency: String, val day: String, val amount: BigDecimal, val payable: Boolean,
)

internal data class CurrencyTotals(
    val code: String,
    val expenses: BigDecimal = BigDecimal.ZERO,
    val income: BigDecimal = BigDecimal.ZERO,
)

internal data class Spending(val daily: BigDecimal, val cumulative: BigDecimal)

// Store only days with expenses. Even a range spanning decades needs no dense calendar.
internal class SpendingSeries(val range: OverviewRange, amounts: Map<String, BigDecimal>) {
    val lastIndex = daysUntil(range.start, range.end)
    private val points = TreeMap<Int, Spending>()
    val total: BigDecimal
    init {
        var sum = BigDecimal.ZERO
        for ((day, amount) in amounts.toSortedMap()) {
            sum += amount
            points[daysUntil(range.start, day)] = Spending(amount, sum)
        }
        total = sum
    }

    operator fun get(index: Int): Spending {
        val point = points.floorEntry(index)
        return if (point?.key == index) point.value
        else Spending(BigDecimal.ZERO, point?.value?.cumulative ?: BigDecimal.ZERO)
    }
}

internal class OverviewSnapshot(
    val people: List<HumanDomain>,
    val rows: List<DebtDomain>,
    val journal: Map<Int, BigDecimal>,
    val goals: List<Goal>,
    val finances: List<FinanceCategoryWithFinances>,
    val limits: List<ExpenseLimit> = emptyList(),
    val checks: List<LoanCheck> = emptyList(),
    val unrestricted: Boolean = false,
)

private class ActivityRank {
    var count = 0
    var first: String? = null
    fun record(day: String?) {
        count++
        if (day != null && (first == null || day < first!!)) first = day
    }
}

private fun Map<String, ActivityRank>.ranked() = keys.sortedWith(
    compareByDescending<String> { getValue(it).count }.thenBy { getValue(it).first ?: "Z" }.thenBy { it },
)

internal class OverviewData(
    snapshot: OverviewSnapshot,
    val today: String,
    val defaultCurrency: String,
    savedRange: OverviewRange? = null,
    selectedCurrency: String? = null,
) {
    val range = OverviewRange.resolve(today, savedRange)
    val urgentLoans: List<DatedLoan>
    val debtTotals: List<DebtListBalance>
    val hasOpenLoans: Boolean
    val urgentGoals: List<GoalUi>
    val featured: GoalUi?
    val goalsFirst: Boolean
    val currency: String
    val hasFinances = snapshot.finances.any { it.financeList.isNotEmpty() }
    val financeTotals: List<CurrencyTotals>
    val financePreview: List<CurrencyTotals>
    val spending: SpendingSeries
    val priorityLimit: LimitProgress?
    val chooseLimit: Boolean
    val checkCurrency: String?
    val checkCount: Int

    init {
        val limit = today.shiftDays(7)
        val dated = mutableListOf<DatedLoan>()
        val ranks = mutableMapOf<String, ActivityRank>()
        val debts = DebtOverview(snapshot.people, snapshot.rows, snapshot.journal) { person, history ->
            val rank = ranks.getOrPut(person.currency) { ActivityRank() }
            for (loan in history.openLoans) {
                val row = loan.original
                rank.record(row.dueDay)
                val day = row.dueDay ?: continue
                if (day > limit) continue
                dated += DatedLoan(row.id, person.id, person.name, row.info, person.currency,
                    day, loan.remaining.abs(), row.sum.signum() < 0)
            }
        }
        hasOpenLoans = ranks.values.any { it.count > 0 }
        debtTotals = ranks.ranked().map(debts.balances::getValue)
        urgentLoans = dated.sortedWith(compareBy<DatedLoan> { it.day }.thenByDescending { it.payable }.thenBy { it.id })

        // The due date is independent of the follow-up date. A postponed check
        // leaves its original loan in the normal deadlines list.
        val postponed = snapshot.checks.filter { it.day > today }.mapTo(hashSetOf()) { it.debtId }
        val due = urgentLoans.filter { !it.payable && it.day <= today && it.id !in postponed }
        checkCurrency = due.firstOrNull()?.currency
        checkCount = due.count { it.currency == checkCurrency }

        val goals = snapshot.goals.filter { it.archivedDay == null }.map { it.toUi() }
        val active = goals.filterNot { it.isReached }.sortedBy { it.deadline ?: "Z" }
        urgentGoals = active.takeWhile { (it.deadline ?: "Z") <= limit }
        featured = if (active.isEmpty()) goals.firstOrNull() else active.getOrNull(urgentGoals.size)
        goalsFirst = (urgentGoals.firstOrNull()?.deadline ?: "Z") < (urgentLoans.firstOrNull()?.day ?: "Z")

        val activity = mutableMapOf<String, ActivityRank>()
        val totals = mutableMapOf<String, CurrencyTotals>()
        val expenses = mutableMapOf<String, MutableMap<String, BigDecimal>>()
        for (category in snapshot.finances) {
            val expense = category.financeCategory.state == FinanceCategoryState.EXPENSE
            for (entry in category.financeList) {
                val code = entry.currency
                val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
                if (day < range.start || day > range.end) continue
                if (entry.sum.signum() == 0) continue
                activity.getOrPut(code) { ActivityRank() }.record(day)
                val previous = totals[code] ?: CurrencyTotals(code)
                totals[code] = if (expense) {
                    val daily = expenses.getOrPut(code) { mutableMapOf() }
                    daily[day] = (daily[day] ?: BigDecimal.ZERO) + entry.sum
                    previous.copy(expenses = previous.expenses + entry.sum)
                } else previous.copy(income = previous.income + entry.sum)
            }
        }
        val activeCurrencies = activity.ranked().map(totals::getValue).filter {
            it.income.signum() != 0 || it.expenses.signum() != 0
        }
        // Keep a manual choice while it has activity. Never strand the chart on an idle currency.
        currency = activeCurrencies.firstOrNull { it.code == selectedCurrency }?.code
            ?: activeCurrencies.firstOrNull { it.code == defaultCurrency }?.code
            ?: activeCurrencies.firstOrNull()?.code ?: defaultCurrency
        financeTotals = activeCurrencies.sortedBy { it.code != currency }
        financePreview = financeTotals.take(2)
        spending = SpendingSeries(range, expenses[currency].orEmpty())
        // Limits are always month-to-date, independent of the chart interval.
        val activeLimits = snapshot.limits.activeLimits(snapshot.unrestricted)
        chooseLimit = snapshot.limits.isNotEmpty() && activeLimits.isEmpty()
        val limitCode = activeLimits.firstOrNull { it.currency == currency }?.currency
            ?: activeLimits.firstOrNull()?.currency
        priorityLimit = if (limitCode == null) null else FinanceBook(snapshot.finances)
            .progress(activeLimits.filter { it.currency == limitCode }, true, today).firstOrNull()
    }
}
