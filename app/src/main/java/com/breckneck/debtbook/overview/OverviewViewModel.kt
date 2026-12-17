package com.breckneck.debtbook.overview

import android.content.Context
import com.breckneck.debtbook.core.subscription.SubscriptionAccess
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.repository.LoanCheckRepository
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebtsByIdUseCase
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.scopes.ActivityRetainedScoped
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class DayPart { MORNING, DAY, EVENING, NIGHT }

internal fun dayPart(hour: Int) = when (hour) {
    in 5..11 -> DayPart.MORNING
    in 12..17 -> DayPart.DAY
    in 18..22 -> DayPart.EVENING
    else -> DayPart.NIGHT
}

internal fun nextGreeting(previous: String): String {
    val round = previous.takeIf { it.length < 4 }.orEmpty()
    return round + ('0'..'3').filter { it !in round && it != previous.lastOrNull() }.random()
}

internal data class Greeting(val part: DayPart, val index: Int)

// The activity spans tab destinations and their saved stacks. A configuration change keeps this visit.
@ActivityRetainedScoped
internal class OverviewGreetings @Inject constructor(@param:ApplicationContext private val context: Context) {
    private var current: Greeting? = null

    fun forVisit(): Greeting {
        current?.let { return it }
        val part = dayPart(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        val preferences = context.getSharedPreferences("overview_greetings", Context.MODE_PRIVATE)
        val history = nextGreeting(preferences.getString(part.name, null).orEmpty())
        preferences.edit { putString(part.name, history) }
        return Greeting(part, history.last().digitToInt()).also { current = it }
    }

    fun endVisit() {
        current = null
    }
}

internal data class OverviewState(
    val data: OverviewData? = null,
    val failed: Boolean = false,
    val greeting: Greeting? = null,
)

@HiltViewModel
internal class OverviewViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val transaction: DataTransaction,
    private val people: GetAllHumansUseCase,
    private val debts: GetAllDebts,
    private val personDebts: GetAllDebtsByIdUseCase,
    private val goals: GetAllGoals,
    private val categories: GetAllCategoriesWithFinances,
    private val defaultCurrency: GetDefaultCurrency,
    private val greetings: OverviewGreetings,
    private val access: SubscriptionAccess,
    private val limits: ExpenseLimitRepository,
    private val checks: LoanCheckRepository,
) : ViewModel() {
    val subscribed = access.isActive
    private val current = MutableStateFlow(OverviewState())
    val state = current.asStateFlow()
    private var load: Job? = null
    private var checking: Job? = null

    fun enter(book: String, fromFeed: OverviewRange?) {
        current.value = current.value.copy(greeting = greetings.forVisit())
        refresh(book, fromFeed)
    }

    fun selectCurrency(code: String) {
        saved["currency"] = code
        refresh()
    }

    fun selectRange(range: OverviewRange) {
        if (range.valid(LedgerDate.today())) saved["range"] = range
        refresh()
    }

    fun refresh(book: String? = null, fromFeed: OverviewRange? = null) {
        load?.cancel()
        if (current.value.failed) current.value = current.value.copy(failed = false)
        if (book != null && book != saved.get<String>("book")) {
            saved["book"] = book
            saved.remove<String>("currency")
            saved.remove<OverviewRange>("range")
            current.value = current.value.copy(data = null)
        }
        if (fromFeed != null && fromFeed.valid(LedgerDate.today())) saved["range"] = fromFeed
        val range = saved.get<OverviewRange>("range")
        val currency = saved.get<String>("currency")
        load = viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val snapshot = transaction.run {
                        OverviewSnapshot(people.execute(), debts.execute(), people.journalTotals(),
                            goals.execute(), categories.execute(), limits.limits(), checks.checks(), subscribed.value)
                    }
                    OverviewData(snapshot, LedgerDate.today(), defaultCurrency.execute(), range, currency)
                }
                current.value = current.value.copy(data = data, failed = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.value = current.value.copy(data = null, failed = true)
            }
        }
    }

    fun openIfPresent(loan: DatedLoan?, goalId: Int?, open: () -> Unit) {
        if (checking?.isActive == true) return
        checking = viewModelScope.launch {
            val present = try {
                withContext(Dispatchers.IO) {
                    if (loan != null) {
                        PersonDebtHistory.from(personDebts.execute(loan.personId)).openLoans.any { it.original.id == loan.id }
                    } else goals.execute().any { it.id == goalId && it.archivedDay == null }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (present) open() else refresh()
        }
    }
}
