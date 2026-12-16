package com.breckneck.debtbook.overview

import android.content.Context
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

internal data class Greeting(val part: DayPart, val index: Int) : java.io.Serializable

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
    @ApplicationContext context: Context,
) : ViewModel() {
    private val greetings = context.getSharedPreferences("overview_greetings", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(OverviewState(greeting = saved["greeting"]))
    val state = current.asStateFlow()
    private var load: Job? = null
    private var checking: Job? = null

    fun greet(visit: Int, again: Boolean = false) {
        val part = dayPart(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        if (!again && saved.get<Int>("visit") == visit && current.value.greeting?.part == part) return
        val history = nextGreeting(greetings.getString(part.name, null).orEmpty())
        greetings.edit { putString(part.name, history) }
        val greeting = Greeting(part, history.last().digitToInt())
        saved["visit"] = visit
        saved["greeting"] = greeting
        current.value = current.value.copy(greeting = greeting)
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
                            goals.execute(), categories.execute())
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
                    } else goals.execute().any { it.id == goalId }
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
