package com.breckneck.debtbook.finance.main

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.finance.create.FinanceEntryResult
import com.breckneck.debtbook.finance.csv.CsvImportedPeriod
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryWithFinances
import com.breckneck.deptbook.domain.usecase.Finance.DeleteFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetAllCategoriesWithFinances
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetFinanceCurrency
import com.breckneck.deptbook.domain.usecase.Settings.SetFinanceCurrency
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val LAST_FINANCE_ENTRY_DIRECTION = "last_finance_entry_direction"
internal const val FINANCE_FEED_INTERVAL = "finance_feed_interval"
private const val FINANCE_RESULT_VERSION = "finance_result_version"

internal data class CategoryTotal(val category: FinanceCategory, val amount: BigDecimal, val percent: BigDecimal = BigDecimal.ZERO)

internal data class FinanceTotals(
    val categories: List<CategoryTotal> = emptyList(),
    val total: BigDecimal = BigDecimal.ZERO,
)

internal data class FinanceRow(val entry: Finance, val category: FinanceCategory, val day: String)

private val newestFirst = compareByDescending<FinanceRow> { it.day }.thenByDescending { it.entry.id }

internal fun MutableList<FinanceRow>.groupByDay(): Map<String, List<FinanceRow>> {
    sortWith(newestFirst)
    return groupBy { it.day }
}

internal fun List<FinanceRow>.signedTotal(): BigDecimal = sumOf {
    if (it.category.state == FinanceCategoryState.EXPENSE) -it.entry.sum else it.entry.sum
}

internal data class FinanceSelection(
    val totals: Map<FinanceCategoryState, FinanceTotals> = emptyMap(),
    val days: Map<String, List<FinanceRow>> = emptyMap(),
) {
    private val filtered = FinanceCategoryState.entries.associateWith { direction ->
        days.mapValues { (_, rows) -> rows.filter { it.category.state == direction } }
            .filterValues { it.isNotEmpty() }
    }

    fun daysFor(direction: FinanceCategoryState?) = if (direction == null) days else filtered.getValue(direction)

    val analyticsDirection get() = if (totals[FinanceCategoryState.EXPENSE]?.categories.isNullOrEmpty() &&
        !totals[FinanceCategoryState.INCOME]?.categories.isNullOrEmpty()
    ) FinanceCategoryState.INCOME else FinanceCategoryState.EXPENSE
}

internal data class FinanceSummary(
    val currency: String,
    val direction: FinanceCategoryState?,
    val period: FinancePeriod,
    val selection: FinanceSelection = FinanceSelection(),
    val weeklyRecap: ClosedRange<String>? = null,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
    val failed: Boolean = false,
    val availableCurrencies: List<String> = emptyList(),
    val resultVersion: Int = 0,
) {
    fun totalsFor(direction: FinanceCategoryState): FinanceTotals = selection.totals[direction] ?: FinanceTotals()
    val hasEntries: Boolean get() = availableCurrencies.isNotEmpty()
    val hasTotals: Boolean get() = selection.totals.isNotEmpty()
    val loading: Boolean get() = !hasTotals && !failed
}

internal class FinanceSearchResults(val byCurrency: Map<String, Map<String, List<FinanceRow>>>) {
    val currencies = byCurrency.keys.toList()
    private val counts = byCurrency.mapValues { (_, days) -> days.values.sumOf { it.size } }
    private val total = counts.values.sum()

    fun count(currency: String?): Int = if (currency == null) total else counts.getValue(currency)
}

internal class FinanceEntries(val categories: List<FinanceCategoryWithFinances>) {
    suspend fun search(query: String): FinanceSearchResults {
        val term = query.trim()
        if (term.isEmpty()) return FinanceSearchResults(emptyMap())
        val context = currentCoroutineContext()
        val matches = mutableListOf<FinanceRow>()
        for (group in categories) {
            for (entry in group.financeList) {
                context.ensureActive()
                // SQLite LIKE only folds ASCII by default. Comments can contain e.g. Cyrillic.
                if (entry.info?.contains(term, ignoreCase = true) != true) continue
                val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
                matches += FinanceRow(entry, group.financeCategory, day)
            }
        }
        // Sort only matches. Order currency groups by their newest match.
        matches.sortWith(newestFirst)
        context.ensureActive()
        return FinanceSearchResults(matches.groupBy { it.entry.currency }.mapValues { (_, rows) ->
            rows.groupBy { it.day }
        })
    }
}

internal data class FinanceShortcuts(
    val categories: List<FinanceCategory>,
    val amounts: Map<Int, List<BigDecimal>>,
)

private fun Finance.inPeriod(days: ClosedRange<String>) =
    (calendarDay ?: LedgerDate.fromDate(date)) in days

internal fun frequentCategories(
    groups: List<FinanceCategoryWithFinances>,
    days: ClosedRange<String>,
): Map<Pair<String, FinanceCategoryState>, FinanceShortcuts> {
    val counts = mutableMapOf<Pair<String, FinanceCategoryState>, MutableMap<Int, Int>>()
    val categories = groups.associateBy { it.financeCategory.id }
    for ((category, _, _, entries) in groups) {
        if (category.archived) continue
        for (entry in entries) {
            // Period queries also return legacy entries with no calendarDay.
            if (!entry.inPeriod(days)) continue
            val usage = counts.getOrPut(entry.currency to category.state) { mutableMapOf() }
            usage[category.id] = (usage[category.id] ?: 0) + 1
        }
    }
    return counts.mapValues { (key, usage) ->
        val top = usage.keys.sortedWith(compareByDescending<Int> { usage[it] }.thenBy { it }).take(3)
        FinanceShortcuts(
            categories = top.map { categories.getValue(it).financeCategory },
            amounts = top.associateWith { id ->
                val entries = categories.getValue(id).financeList
                val sums = entries.asSequence()
                    .filter { it.currency == key.first && it.inPeriod(days) && it.sum.signum() > 0 }
                    .groupBy { it.sum.stripTrailingZeros() }
                sums.keys.asSequence()
                    .sortedWith(compareByDescending<BigDecimal> { sums.getValue(it).size }
                        .thenByDescending { sums.getValue(it).maxOf(Finance::id) })
                    // Never round a legacy amount to make it fit a new entry.
                    .filter { DecimalInput.parse(it.toPlainString(), key.first) != null }
                    .take(3).toList()
            },
        )
    }
}

internal fun summarizeFinances(
    data: List<FinanceCategoryWithFinances>,
    currency: String,
    period: FinancePeriod,
): FinanceSelection {
    val days = period.days()
    val rows = mutableListOf<FinanceRow>()
    val byDirection = data.mapNotNull { group ->
        var amount = BigDecimal.ZERO
        val before = rows.size
        for (entry in group.financeList) {
            if (entry.currency != currency) continue
            val day = entry.calendarDay ?: LedgerDate.fromDate(entry.date)
            if (day !in days) continue
            rows += FinanceRow(entry, group.financeCategory, day)
            amount += entry.sum
        }
        if (before == rows.size) null else CategoryTotal(group.financeCategory, amount)
    }.groupBy { it.category.state }
    val totals = FinanceCategoryState.entries.associateWith { direction ->
        summarizeCategoryAmounts(byDirection[direction].orEmpty(), decimals = 1)
    }
    return FinanceSelection(totals, rows.groupByDay())
}

internal fun summarizeCategoryAmounts(amounts: List<CategoryTotal>, decimals: Int = 0): FinanceTotals {
    val rows = amounts.sortedByDescending { it.amount }
    val total = rows.sumOf { it.amount }
    return FinanceTotals(rows.map { row ->
        val percent = if (total.signum() == 0) BigDecimal.ZERO else row.amount.movePointRight(2)
            .divide(total, decimals, RoundingMode.HALF_UP)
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
    private val deleteFinance: DeleteFinance,
    private val getEntries: GetAllCategoriesWithFinances,
) : ViewModel() {
    private val preferences = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val initialPeriod = feedPeriod(
        saved["interval"], saved["day"], saved["endDay"],
        preferences.getString(FINANCE_FEED_INTERVAL, null), LedgerDate.today(),
    )
    private val current = MutableStateFlow(FinanceSummary(
        currency = getCurrency.execute(getDefaultCurrency::execute),
        direction = saved["direction"],
        period = initialPeriod,
        resultVersion = saved[FINANCE_RESULT_VERSION] ?: 0,
    ))
    internal val summary = current.asStateFlow()
    private var requestedPeriod = current.value.period
    private var requestedCurrency = current.value.currency
    private val entries = MutableStateFlow<FinanceEntries?>(null)
    internal val ledger = entries.asStateFlow()
    private var load: Job? = null

    fun setCurrency(currency: String) {
        saveCurrency.execute(currency)
        requestedCurrency = currency
    }

    internal fun setDirection(direction: FinanceCategoryState?, resultVersion: Int) {
        // The outgoing pager can still emit a settled page while a saved entry opens.
        if (resultVersion != current.value.resultVersion || direction == current.value.direction) return
        saved["direction"] = direction
        current.value = current.value.copy(direction = direction)
    }

    init {
        rememberPeriod(initialPeriod)
    }

    internal fun choosePeriod(period: FinancePeriod) {
        if (period.interval != FinanceInterval.DATE_RANGE) {
            preferences.edit { putString(FINANCE_FEED_INTERVAL, period.interval.name) }
        }
        setPeriod(period)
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

    internal fun showReminderDirection(request: FinanceCategoryState?) {
        val direction = request ?: current.value.direction
        val day = LedgerDate.today()
        val version = current.value.resultVersion + 1
        rememberPeriod(FinancePeriod(FinanceInterval.DAY, day))
        saved["direction"] = direction
        saved[FINANCE_RESULT_VERSION] = version
        current.value = current.value.copy(
            direction = direction, resultVersion = version, period = requestedPeriod, selection = FinanceSelection(), weeklyRecap = null,
        )
        updateSummaries()
    }

    internal fun applyEntryResult(result: FinanceEntryResult) {
        saveCurrency.execute(result.currency)
        requestedCurrency = result.currency
        rememberPeriod(requestedPeriod.including(result.day))
        preferences.edit {
            putString(LAST_FINANCE_ENTRY_DIRECTION, result.direction.name)
        }

        // refresh() publishes the period, currency, rows and totals together. Keep the
        // visible feed and its scroll position unless the form switched the active filter.
        val state = current.value
        if (state.direction == null || state.direction == result.direction) return
        val version = state.resultVersion + 1
        saved["direction"] = result.direction
        saved[FINANCE_RESULT_VERSION] = version
        current.value = state.copy(direction = result.direction, resultVersion = version)
    }

    internal fun applyImportedPeriod(result: CsvImportedPeriod) {
        val period = FinancePeriod(FinanceInterval.DATE_RANGE, result.start, result.end)
        val version = current.value.resultVersion + 1
        saveCurrency.execute(result.currency)
        requestedCurrency = result.currency
        rememberPeriod(period)
        saved["direction"] = result.direction
        saved[FINANCE_RESULT_VERSION] = version
        current.value = current.value.copy(
            currency = result.currency, direction = result.direction, period = period, weeklyRecap = null,
            resultVersion = version, selection = FinanceSelection(), failed = false,
        )
    }

    internal fun stepPeriod(count: Int) {
        setPeriod(requestedPeriod.shifted(count))
    }

    internal fun clearDeleteError() {
        current.value = current.value.copy(deleteFailed = false)
    }

    internal fun delete(entry: Finance, fromSearch: Boolean = false) {
        if (current.value.deleting) return
        current.value = current.value.copy(deleting = true, deleteFailed = false)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { deleteFinance.execute(entry) }
                entries.value = null
                current.value = current.value.copy(deleting = false, selection = FinanceSelection())
                if (fromSearch) refreshSearch() else refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(deleting = false, deleteFailed = true)
            }
        }
    }

    internal fun showOverview(code: String, range: com.breckneck.debtbook.overview.OverviewRange) {
        setCurrency(code)
        rememberPeriod(FinancePeriod(FinanceInterval.DATE_RANGE, range.start, range.end))
        refresh()
    }

    private var quickLoad: Job? = null
    private val frequent = MutableStateFlow<Map<Pair<String, FinanceCategoryState>, FinanceShortcuts>>(emptyMap())
    internal val shortcuts = frequent.asStateFlow()

    private fun refreshShortcuts() {
        quickLoad?.cancel()
        quickLoad = viewModelScope.launch {
            try {
                frequent.value = withContext(Dispatchers.IO) {
                    val today = LedgerDate.today()
                    val days = FinancePeriod(FinanceInterval.DAY, today).shifted(-29).day..today
                    frequentCategories(getEntries.forPeriod(days).categories, days)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                frequent.value = emptyMap()
            }
        }
    }

    fun refresh() {
        requestedCurrency = getCurrency.execute(getDefaultCurrency::execute)
        updateSummaries()
        refreshShortcuts()
    }

    // Only cross-period search needs all comments. Never expose a partial ledger to search.
    internal fun refreshSearch() = read {
        entries.value = withContext(Dispatchers.IO) { FinanceEntries(getEntries.execute()) }
        current.value = current.value.copy(failed = false)
    }

    internal fun releaseSearch() {
        entries.value = null
    }

    private fun updateSummaries() {
        val period = requestedPeriod
        val requested = requestedCurrency
        read {
            val days = period.days()
            val lastWeek = if (period.interval == FinanceInterval.WEEK && LedgerDate.today() in days) {
                period.shifted(-1).days()
            } else null
            val data = withContext(Dispatchers.IO) {
                getEntries.forPeriod((lastWeek?.start ?: days.start)..days.endInclusive)
            }
            val currency = if (requested in data.currencies) requested else {
                val default = defaultCurrency()
                if (default in data.currencies) default else data.currencies.firstOrNull() ?: default
            }
            val (selection, recap) = withContext(Dispatchers.Default) {
                val recap = lastWeek?.takeIf { previous ->
                    data.categories.any { group ->
                        group.financeCategory.state == FinanceCategoryState.EXPENSE &&
                            group.financeList.any { it.currency == currency && it.inPeriod(previous) }
                    }
                }
                summarizeFinances(data.categories, currency, period) to recap
            }
            current.value = current.value.copy(
                period = period, currency = currency, selection = selection, weeklyRecap = recap,
                availableCurrencies = data.currencies, failed = false,
            )
        }
    }

    private fun read(block: suspend () -> Unit) {
        load?.cancel()
        load = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                current.value = current.value.copy(failed = true)
            }
        }
    }
}
