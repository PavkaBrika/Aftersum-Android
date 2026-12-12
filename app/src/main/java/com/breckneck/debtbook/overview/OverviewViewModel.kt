package com.breckneck.debtbook.overview

import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.planning.LedgerViewModel
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.model.*
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject

@HiltViewModel
internal class OverviewViewModel @Inject constructor(
    access: SubscriptionAccess,
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val people: GetAllHumansUseCase,
    private val debts: GetAllDebts,
    private val goals: GetAllGoals,
    private val categories: GetAllCategoriesWithFinances,
    private val limits: ExpenseLimitRepository,
    private val defaultCurrency: GetDefaultCurrency,
) : LedgerViewModel<BookOverview>(access) {
    private val currency = saved.getStateFlow<String?>("overviewCurrency", null)

    fun selectCurrency(code: String) {
        saved["overviewCurrency"] = code
        refresh()
    }

    override fun read(subscribed: Boolean): BookOverview {
        val snapshot = transaction.run {
            Snapshot(people.execute(), debts.execute(), people.journalTotals(), goals.execute(), categories.execute(), limits.limits())
        }
        return BookOverview(
            LedgerDate.today(), defaultCurrency.execute(), currency.value,
            DebtBook(snapshot.people, snapshot.debts, snapshot.totals), snapshot.goals,
            FinanceBook(snapshot.categories), snapshot.limits, subscribed,
        )
    }

    private class Snapshot(
        val people: List<HumanDomain>,
        val debts: List<DebtDomain>,
        val totals: Map<Int, BigDecimal>,
        val goals: List<Goal>,
        val categories: List<FinanceCategoryWithFinances>,
        val limits: List<ExpenseLimit>,
    )
}
