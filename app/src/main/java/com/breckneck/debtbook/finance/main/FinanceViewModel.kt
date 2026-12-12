package com.breckneck.debtbook.finance.main

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.navigation.OverviewPeriod
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.finance.create.FinanceEntryResult
import com.breckneck.debtbook.finance.csv.CsvImportedPeriod
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
import com.breckneck.deptbook.domain.usecase.Settings.SetFinanceCurrency
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

internal const val LAST_FINANCE_ENTRY_DIRECTION = "last_finance_entry_direction"
internal const val LAST_FINANCE_ENTRY_DAY = "last_finance_entry_day"
private const val FINANCE_RESULT_VERSION = "finance_result_version"

internal data class CategoryTotal(val category: FinanceCategory, val amount: BigDecimal, val percent: Int = 0)

internal data class FinanceTotals(
    val categories: List<CategoryTotal> = emptyList(),
    val total: BigDecimal = BigDecimal.ZERO,
)

internal data class FinanceSummary(
    val currency: String,
    val direction: FinanceCategoryState,
    val period: FinancePeriod,
    private val totals: Map<FinanceCategoryState, FinanceTotals> = emptyMap(),
    val failed: Boolean = false,
    val availableCurrencies: List<String> = emptyList(),
    val resultVersion: Int = 0,
) {
    fun totalsFor(direction: FinanceCategoryState): FinanceTotals = totals[direction] ?: FinanceTotals()
    val hasEntries: Boolean get() = availableCurrencies.isNotEmpty()
    val hasTotals: Boolean get() = totals.isNotEmpty()
    val loading: Boolean get() = !hasTotals && !failed
}

private class FinanceEntries(val categories: List<FinanceCategoryWithFinances>) {
    val currencies = categories.asSequence()
        .flatMap { it.financeList.asSequence() }
        .map { it.currency }
        .distinct()
        .sorted()
        .toList()
}

internal fun summarizeFinances(
    data: List<FinanceCategoryWithFinances>,
    currency: String,
    period: FinancePeriod,
): Map<FinanceCategoryState, FinanceTotals> {
    val days = period.days()
    val byDirection = data.mapNotNull { group ->
        val entries = group.financeList.filter {
            it.currency == currency && (it.calendarDay ?: LedgerDate.fromDate(it.date)) in days
        }
        entries.takeIf { it.isNotEmpty() }?.let { CategoryTotal(group.financeCategory, it.sumOf { entry -> entry.sum }) }
    }.groupBy { it.category.state }
    return FinanceCategoryState.entries.associateWith { direction ->
        summarizeCategoryAmounts(byDirection[direction].orEmpty())
    }
}

internal fun summarizeCategoryAmounts(amounts: List<CategoryTotal>): FinanceTotals {
    val rows = amounts.sortedByDescending { it.amount }
    val total = rows.sumOf { it.amount }
    return FinanceTotals(rows.map { row ->
        val percent = if (total.signum() == 0) 0 else row.amount.movePointRight(2)
            .divide(total, 0, RoundingMode.HALF_UP).toInt()
        row.copy(percent = percent)
    }, total)
}

@HiltViewModel
class FinanceViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    @ApplicationContext context: Context,
    private val getCurrency: GetFinanceCurrency,
    private val getDefaultCurrency: GetDefaultCurrency,
    private val saveCurrency: SetFinanceCurrency,
    private val getEntries: GetAllCategoriesWithFinances,
) : ViewModel() {
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val savedDay = saved.get<String>("day")
        ?: preferences.getString(LAST_FINANCE_ENTRY_DAY, null)
        ?: LedgerDate.today()
    private val savedDirection = saved.get<FinanceCategoryState>("direction")
        ?: FinanceCategoryState.entries.firstOrNull {
            it.name == preferences.getString(LAST_FINANCE_ENTRY_DIRECTION, null)
        } ?: FinanceCategoryState.EXPENSE
    private val current = MutableStateFlow(FinanceSummary(
        currency = saved["overviewCurrency"] ?: getCurrency.execute(getDefaultCurrency::execute),
        direction = savedDirection,
        period = FinancePeriod(
            interval = saved["interval"] ?: FinanceInterval.DAY,
            day = savedDay,
            endDay = saved.get<String>("endDay") ?: savedDay,
        ),
        resultVersion = saved[FINANCE_RESULT_VERSION] ?: 0,
    ))
    internal val summary = current.asStateFlow()
    private var requestedPeriod = current.value.period
    private var requestedCurrency = current.value.currency
    private var entries: FinanceEntries? = null
    private var load: Job? = null
    private var calculation: Job? = null

    internal fun showOverviewPeriod(range: OverviewPeriod) {
        saved["overviewCurrency"] = range.currency
        requestedCurrency = range.currency
        val period = FinancePeriod(FinanceInterval.DATE_RANGE, range.start, range.end)
        rememberPeriod(period)
        val version = current.value.resultVersion + 1
        saved["direction"] = FinanceCategoryState.EXPENSE
        saved[FINANCE_RESULT_VERSION] = version
        current.value = current.value.copy(
            currency = range.currency, direction = FinanceCategoryState.EXPENSE, period = period,
            resultVersion = version, totals = emptyMap(),
        )
    }

    private fun persistCurrency(currency: String) {
        if (saved.contains("overviewCurrency")) saved["overviewCurrency"] = currency
        else saveCurrency.execute(currency)
    }

    fun setCurrency(currency: String) {
        persistCurrency(currency)
        requestedCurrency = currency
        updateSummaries()
    }

    internal fun setDirection(direction: FinanceCategoryState, resultVersion: Int) {
        // The outgoing pager can still emit a settled page while a saved entry opens.
        if (resultVersion != current.value.resultVersion || direction == current.value.direction) return
        saved["direction"] = direction
        current.value = current.value.copy(direction = direction)
    }

    internal fun setPeriod(period: FinancePeriod) {
        rememberPeriod(period)
        updateSummaries()
    }

    private fun rememberPeriod(period: FinancePeriod) {
        saved["interval"] = period.interval
        saved["day"] = period.day
        saved["endDay"] = period.endDay
        requestedPeriod = period
    }

    internal fun defaultCurrency(): String = getDefaultCurrency.execute()

    internal fun applyEntryResult(result: FinanceEntryResult) {
        val period = requestedPeriod.including(result.day)
        val version = current.value.resultVersion + 1
        persistCurrency(result.currency)
        requestedCurrency = result.currency
        rememberPeriod(period)
        saved["direction"] = result.direction
        saved[FINANCE_RESULT_VERSION] = version
        preferences.edit {
            putString(LAST_FINANCE_ENTRY_DAY, result.day)
            putString(LAST_FINANCE_ENTRY_DIRECTION, result.direction.name)
        }
        calculation?.cancel()
        current.value = current.value.copy(
            direction = result.direction,
            period = period,
            currency = result.currency,
            resultVersion = version,
            totals = emptyMap(),
            failed = false,
        )
    }

    internal fun applyImportedPeriod(result: CsvImportedPeriod) {
        val period = FinancePeriod(FinanceInterval.DATE_RANGE, result.start, result.end)
        val version = current.value.resultVersion + 1
        persistCurrency(result.currency)
        requestedCurrency = result.currency
        rememberPeriod(period)
        saved["direction"] = result.direction
        saved[FINANCE_RESULT_VERSION] = version
        calculation?.cancel()
        current.value = current.value.copy(
            currency = result.currency, direction = result.direction, period = period,
            resultVersion = version, totals = emptyMap(), failed = false,
        )
    }

    internal fun stepPeriod(count: Int) {
        setPeriod(requestedPeriod.shifted(count))
    }

    fun refresh() {
        val currency = saved.get<String>("overviewCurrency") ?: getCurrency.execute(getDefaultCurrency::execute)
        if (currency != requestedCurrency) {
            requestedCurrency = currency
            updateSummaries()
        }
        load?.cancel()
        load = viewModelScope.launch {
            try {
                entries = withContext(Dispatchers.IO) { FinanceEntries(getEntries.execute()) }
                current.value = current.value.copy(failed = false)
                updateSummaries()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(failed = true)
            }
        }
    }

    private fun updateSummaries() {
        calculation?.cancel()
        val period = requestedPeriod
        val data = entries
        if (data == null) {
            current.value = current.value.copy(period = period, currency = requestedCurrency)
            return
        }
        val currency = if (requestedCurrency in data.currencies) requestedCurrency else {
            val default = defaultCurrency()
            if (default in data.currencies) default else data.currencies.firstOrNull() ?: default
        }
        calculation = viewModelScope.launch {
            val totals = withContext(Dispatchers.Default) { summarizeFinances(data.categories, currency, period) }
            current.value = current.value.copy(
                period = period, currency = currency, totals = totals, availableCurrencies = data.currencies,
            )
        }
    }
}
