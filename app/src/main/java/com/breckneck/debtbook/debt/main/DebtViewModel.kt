package com.breckneck.debtbook.debt.main

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.debt.DebtUpgradeGuidance
import com.breckneck.debtbook.debt.DebtUpgradeTopics
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebts
import com.breckneck.deptbook.domain.usecase.Human.GetAllHumansUseCase
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.usecase.Settings.GetHumanOrder
import com.breckneck.deptbook.domain.usecase.Settings.SetHumanOrder
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.HumanOrderAttribute
import com.breckneck.deptbook.domain.util.ScreenState
import com.breckneck.deptbook.domain.util.sortHumans
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class DebtListBalance(
    val currency: String,
    val receivable: BigDecimal,
    val payable: BigDecimal,
) {
    val total: BigDecimal get() = receivable + payable
}

// Keep just the list data after a refresh, not every loan and repayment in the book.
private class DebtOverview(
    val people: List<HumanDomain>,
    rows: List<DebtDomain>,
    journalTotals: Map<Int, BigDecimal>,
    val order: Pair<HumanOrderAttribute, Boolean>,
) {
    val currencies = people.map { it.currency }.distinct()
    val recordedCurrencies = mutableSetOf<String>()
    val amounts = mutableMapOf<Int, BigDecimal>()
    val deadlines = mutableMapOf<Int, String?>()
    val settled = mutableSetOf<Int>()
    private val positive = mutableSetOf<Int>()
    private val negative = mutableSetOf<Int>()
    var hasEarlyEntries = false
        private set

    init {
        val rowsByPerson = rows.groupBy { it.idHuman }
        for (person in people) {
            val id = person.id
            val debts = rowsByPerson[id].orEmpty()
            if (debts.isNotEmpty()) recordedCurrencies += person.currency
            val history = PersonDebtHistory.from(debts)
            if (history.earlyEntries.isNotEmpty()) hasEarlyEntries = true
            if (history.openLoans.isEmpty() && history.settledLoans.isNotEmpty()) settled += id
            deadlines[id] = history.openLoans.mapNotNull { it.original.dueDay }.minOrNull()
            val journal = journalTotals[id] ?: BigDecimal.ZERO
            val roundoff = history.openingRoundoff(person.openingAdjustment, person.currency)
            val balance = person.sumDebt - roundoff + journal
            amounts[id] = balance
            // Journal movements can offset the balance without closing individual loans.
            if (journal.signum() == 0) {
                if (history.matches(Filter.POSITIVE, balance)) positive += id
                if (history.matches(Filter.NEGATIVE, balance)) negative += id
            } else {
                if (balance.signum() > 0) positive += id
                if (balance.signum() < 0) negative += id
            }
        }
    }

    val ordered = sortHumans(people, order) { amounts.getValue(it.id) }
    val balances = people.groupBy { it.currency }.mapValues { (currency, group) ->
        var receivable = BigDecimal.ZERO
        var payable = BigDecimal.ZERO
        for (person in group) {
            val amount = amounts.getValue(person.id)
            if (amount.signum() > 0) receivable += amount
            if (amount.signum() < 0) payable += amount
        }
        DebtListBalance(currency, receivable, payable)
    }

    fun matches(id: Int, filter: Filter) = when (filter) {
        Filter.ALL -> true
        Filter.POSITIVE -> id in positive
        Filter.NEGATIVE -> id in negative
    }
}

@HiltViewModel
@OptIn(FlowPreview::class)
class DebtViewModel @Inject constructor(
    private val getAllHumansUseCase: GetAllHumansUseCase,
    private val getAllDebts: GetAllDebts,
    private val transaction: DataTransaction,
    private val getDefaultCurrency: GetDefaultCurrency,
    private val saved: SavedStateHandle,
    private val getHumanOrder: GetHumanOrder,
    private val setHumanOrder: SetHumanOrder,
    private val upgradeGuidance: DebtUpgradeGuidance,
) : ViewModel() {

    private val TAG = "MainFragmentViewModel"

    private val _screenState = MutableLiveData(ScreenState.LOADING)
    val screenState: LiveData<ScreenState>
        get() = _screenState
    private var refreshJob: Job? = null

    internal var selectedCurrency = saved.get<String>("listCurrency") ?: getDefaultCurrency.execute()
        private set
    private val _balance = MutableLiveData<DebtListBalance>()
    internal val balance: LiveData<DebtListBalance> get() = _balance
    private val _isBookEmpty = MutableLiveData<Boolean>()
    internal val isBookEmpty: LiveData<Boolean> get() = _isBookEmpty
    private val _cardAmounts = MutableLiveData<Map<Int, BigDecimal>>()
    internal val cardAmounts: LiveData<Map<Int, BigDecimal>> get() = _cardAmounts
    private var overview: DebtOverview? = null
    private val _availableUpgradeTopics = MutableLiveData<DebtUpgradeTopics?>()
    internal val availableUpgradeTopics: LiveData<DebtUpgradeTopics?> = _availableUpgradeTopics
    internal val upgradeProgress = upgradeGuidance.progress
    val overviewCurrencies = MutableLiveData<List<String>>()
    val loadFailed = MutableLiveData(false)
    val deadlines = MutableLiveData<Map<Int, String?>>()
    val settled = MutableLiveData<Set<Int>>()
    fun selectCurrency(value: String) {
        saved["listCurrency"] = value.takeUnless { it == getDefaultCurrency.execute() }
        selectedCurrency = value
        publishBalance()
        publishHumans()
        if (_availableUpgradeTopics.value != null) publishUpgradeTopics()
    }

    internal fun selectCurrencyFromPicker(value: String) {
        if (value != selectedCurrency && upgradeProgress.value?.showCurrencyHint == true) {
            // A restored picker can send its result before the list has reloaded.
            val data = overview
            if (data == null) saved["pendingCurrencyHintChoice"] = value
            else if (value in data.recordedCurrencies) upgradeGuidance.completeCurrencyHint()
        }
        selectCurrency(value)
    }

    internal fun recordFirstDebtListVisit() {
        _availableUpgradeTopics.value?.let(upgradeGuidance::recordFirstVisit)
    }

    internal fun dismissUpgradeNotice() = upgradeGuidance.dismissNotice()

    internal fun dismissCurrencyHint() = upgradeGuidance.completeCurrencyHint()

    private val _resultedHumanList = MutableLiveData<List<HumanDomain>>()
    val resultedHumanList: LiveData<List<HumanDomain>>
        get() = _resultedHumanList

    private val _humanFilter = saved.getLiveData("listFilter", Filter.ALL)
    val humanFilter: LiveData<Filter>
        get() = _humanFilter
    private val _searchFilter = saved.getLiveData("searchFilter", Filter.ALL)
    internal val searchFilter: LiveData<Filter> get() = _searchFilter
    private val _humanOrder = MutableLiveData<Pair<HumanOrderAttribute, Boolean>>()
    val humanOrder: LiveData<Pair<HumanOrderAttribute, Boolean>>
        get() = _humanOrder

    private val _isSortDialogOpened = saved.getLiveData("listOrderOpen", false)
    val isSortDialogOpened: LiveData<Boolean>
        get() = _isSortDialogOpened
    private val _isSearching = saved.getLiveData("listSearching", false)
    val isSearching: LiveData<Boolean>
        get() = _isSearching
    val query get() = _searchQuery
    private val _searchQuery = saved.getStateFlow("listQuery", "")

    init {
        getHumanOrder()
        viewModelScope.launch {
            _searchQuery.debounce(500).collectLatest {
                if (_isSearching.value == true) publishHumans()
            }
        }
    }

    /** A refresh is a request, including when the previous result was empty. */
    fun setListStateLoading() {
        refreshJob?.cancel()
        if (upgradeProgress.value == null) _availableUpgradeTopics.value = null
        refreshJob = viewModelScope.launch {
            if (overview == null) {
                loadFailed.value = false
                _screenState.value = ScreenState.LOADING
            }
            try {
                val (persons, rows, journalTotals) = withContext(Dispatchers.IO) {
                    transaction.run {
                        Triple(getAllHumansUseCase.execute(), getAllDebts.execute(), getAllHumansUseCase.journalTotals())
                    }
                }
                val order = requireNotNull(humanOrder.value)
                val data = withContext(Dispatchers.Default) {
                    DebtOverview(persons, rows, journalTotals, order)
                }
                val defaultCurrency = getDefaultCurrency.execute()
                val currencies = (listOf(defaultCurrency) + data.currencies).distinct()
                overviewCurrencies.value = currencies
                val selected = saved.get<String>("listCurrency")?.takeIf { it in currencies && it != defaultCurrency }
                saved["listCurrency"] = selected
                selectedCurrency = selected ?: defaultCurrency
                loadFailed.value = false
                overview = data
                _isBookEmpty.value = persons.isEmpty()
                _cardAmounts.value = data.amounts
                if (saved.remove<String>("pendingCurrencyHintChoice") in data.recordedCurrencies) {
                    upgradeGuidance.completeCurrencyHint()
                }
                deadlines.value = data.deadlines
                settled.value = data.settled
                publishBalance()
                publishHumans()
                publishUpgradeTopics()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadFailed.value = true
                Log.e(TAG, "Could not refresh debts", e)
            }
        }
    }

    fun getHumanOrder() {
        val order = getHumanOrder.execute()
        val byAmount = saved.get<Boolean>("listOrderByAmount")
        _humanOrder.value = if (byAmount == null) order else
            (if (byAmount) HumanOrderAttribute.Sum else HumanOrderAttribute.Date) to (saved.get<Boolean>("listAscending") ?: order.second)
    }

    private fun publishBalance() {
        val data = overview ?: return
        _balance.value = data.balances[selectedCurrency]
            ?: DebtListBalance(selectedCurrency, BigDecimal.ZERO, BigDecimal.ZERO)
    }

    private fun publishHumans() {
        val data = overview ?: return
        val order = requireNotNull(humanOrder.value)
        // Use the live filter and ordering even if they changed during the read.
        val presorted = order == data.order
        val allPeople = if (presorted) data.ordered else data.people
        val searching = _isSearching.value == true
        val filter = (if (searching) _searchFilter.value else _humanFilter.value) ?: Filter.ALL
        val query = if (searching) _searchQuery.value.trim() else ""
        val visible = allPeople.filter { person ->
            (searching || person.currency == selectedCurrency) &&
                person.name.contains(query, ignoreCase = true) &&
                data.matches(person.id, filter)
        }
        _resultedHumanList.value = if (presorted) visible else {
            sortHumans(visible, order) { data.amounts.getValue(it.id) }
        }
        _screenState.value = if (visible.isEmpty()) ScreenState.EMPTY else ScreenState.SUCCESS
    }

    fun onSetHumanSort(filter: Filter, order: Pair<HumanOrderAttribute, Boolean>) {
        if (_isSearching.value == true) _searchFilter.value = filter else _humanFilter.value = filter
        _humanOrder.value = order
        saved["listOrderByAmount"] = order.first == HumanOrderAttribute.Sum
        saved["listAscending"] = order.second
        publishHumans()
    }

    private fun publishUpgradeTopics() {
        val data = overview ?: return
        _availableUpgradeTopics.value = DebtUpgradeTopics(
            otherCurrencies = data.recordedCurrencies.any { it != selectedCurrency },
            earlyEntries = data.hasEarlyEntries,
        )
    }

    fun saveHumanOrder(order: Pair<HumanOrderAttribute, Boolean>) {
        setHumanOrder.execute(order = order)
    }

    fun onHumanSortDialogOpen() {
        _isSortDialogOpened.value = true
    }

    fun onHumanSortDialogClose() {
        _isSortDialogOpened.value = false
    }

    fun setSearchQuery(query: String) {
        saved["listQuery"] = query
    }

    fun onStartSearch() {
        setIsSearching(true)
    }

    fun onStopSearch() {
        saved["listQuery"] = ""
        _searchFilter.value = Filter.ALL
        setIsSearching(false)
    }

    fun setIsSearching(isSearching: Boolean) {
        _isSearching.value = isSearching
        publishHumans()
    }

    override fun onCleared() {
        Log.e(TAG, "MainFragment VM cleared")
        super.onCleared()
    }
}
