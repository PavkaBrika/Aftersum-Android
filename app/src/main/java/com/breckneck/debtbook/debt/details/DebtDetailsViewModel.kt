package com.breckneck.debtbook.debt.details

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.reminders.*
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.repository.DataTransaction
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.asFlow
import com.breckneck.debtbook.core.navigation.DebtPerson
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.app.DebtUsageAnalytics
import com.breckneck.debtbook.app.SavedOperationAnalytics
import com.breckneck.debtbook.debt.DebtUpgradeGuidance
import com.breckneck.deptbook.domain.model.CardJournal
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.JournalEntry
import com.breckneck.deptbook.domain.model.JournalKind
import com.breckneck.deptbook.domain.model.JournalMovement
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.DebtDueChange
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.usecase.Debt.DeleteDebtUseCase
import com.breckneck.deptbook.domain.usecase.Debt.DeleteDebtsByHumanIdUseCase
import com.breckneck.deptbook.domain.usecase.Debt.GetAllDebtsByIdUseCase
import com.breckneck.deptbook.domain.usecase.Human.AddSumUseCase
import com.breckneck.deptbook.domain.usecase.Human.DeleteHumanUseCase
import com.breckneck.deptbook.domain.usecase.Human.GetLastHumanIdUseCase
import com.breckneck.deptbook.domain.usecase.Settings.GetDebtOrder
import com.breckneck.deptbook.domain.usecase.Settings.SetDebtOrder
import com.breckneck.deptbook.domain.util.DebtOrderAttribute
import com.breckneck.deptbook.domain.util.Filter
import com.breckneck.deptbook.domain.util.sortDebts
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.usecase.Debt.RecordRepaymentUseCase
import com.breckneck.deptbook.domain.usecase.Debt.RepaymentExceedsRemaining
import com.breckneck.deptbook.domain.util.LedgerDate
import java.io.Serializable
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

// EARLY is the saved-state value for the Journal tab.
enum class DebtSection { OPEN, SETTLED, EARLY }
enum class DebtDetailsState { LOADING, SUCCESS, EMPTY, ERROR }
enum class RepaymentFeedback { SETTLED, OVER_LIMIT }

enum class RepaymentError { INVALID_AMOUNT, EXCEEDS_REMAINING, SAVE_FAILED }

internal data class JournalDraft(
    val kind: JournalKind,
    val id: Int,
    val requestId: String,
    val positive: Boolean,
    val amount: String,
    val comment: String,
    val day: String,
    val originalAmount: String = amount,
    val originalPositive: Boolean = positive,
    val originalDay: String = day,
) : Serializable

internal enum class JournalSaveError { AMOUNT, FAILED }
internal enum class DebtSave { JOURNAL_ENTRY, PARTIAL_REPAYMENT, FINAL_REPAYMENT }

@HiltViewModel(assistedFactory = DebtDetailsViewModel.Factory::class)
class DebtDetailsViewModel @AssistedInject internal constructor(
    private val getAllDebtsByIdUseCase: GetAllDebtsByIdUseCase,
    private val getLastHumanIdUseCase: GetLastHumanIdUseCase,
    private val people: com.breckneck.deptbook.domain.repository.HumanRepository,
    private val deleteHumanUseCase: DeleteHumanUseCase,
    private val deleteDebtsByHumanIdUseCase: DeleteDebtsByHumanIdUseCase,
    private val deleteDebtUseCase: DeleteDebtUseCase,
    private val addSumUseCase: AddSumUseCase,
    private val getDebtOrder: GetDebtOrder,
    private val setDebtOrder: SetDebtOrder,
    private val transaction: DataTransaction,
    private val savedStateHandle: SavedStateHandle,
    private val editDebt: com.breckneck.deptbook.domain.usecase.Debt.EditDebtUseCase,
    private val recordRepayment: RecordRepaymentUseCase,
    private val upgradeGuidance: DebtUpgradeGuidance,
    private val debtUsageAnalytics: DebtUsageAnalytics,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val savedOperationAnalytics: SavedOperationAnalytics,
    @Assisted private val route: DebtPerson,
    @Assisted createdDebtId: Int = -1,
) : ViewModel() {
    @AssistedFactory
    internal interface Factory {
        fun create(route: DebtPerson, createdDebtId: Int): DebtDetailsViewModel
    }


    private val _screenState = MutableLiveData(DebtDetailsState.LOADING)
    val screenState: LiveData<DebtDetailsState>
        get() = _screenState
    private var loadJob: Job? = null
    private var hasResumed = false
    private val _refreshFailed = MutableLiveData(false)
    val refreshFailed: LiveData<Boolean> = _refreshFailed

    private val _initialDebtList = MutableLiveData<List<DebtDomain>>()
    val history: LiveData<List<DebtDomain>> get() = _initialDebtList
    private val _loans = MutableLiveData<PersonDebtHistory>()
    val loans: LiveData<PersonDebtHistory> get() = _loans
    internal val upgradeProgress = upgradeGuidance.progress
    private val _section = MutableLiveData<DebtSection>()
    val section: LiveData<DebtSection> get() = _section
    private val _visibleDebtRows = MutableLiveData<List<DebtDomain>>()
    val visibleDebtRows: LiveData<List<DebtDomain>> get() = _visibleDebtRows
    private val _visibleJournalRows = MutableLiveData<List<JournalMovement>>()
    internal val visibleJournalRows: LiveData<List<JournalMovement>> get() = _visibleJournalRows

    // Sharing and export continue to use the person's complete, sorted history.
    private val _resultedDebtList = MutableLiveData<List<DebtDomain>>()
    val resultedDebtList: LiveData<List<DebtDomain>>
        get() = _resultedDebtList

    private var _humanId = savedStateHandle.get<Int>("idHuman")?.takeIf { it > 0 }
        ?: route.idHuman.takeIf { it > 0 }
    val humanId: Int?
        get() = _humanId
    private val _humanName = savedStateHandle.getLiveData<String>("name")
    val humanName: LiveData<String>
        get() = _humanName
    private val _humanPhoto = MutableLiveData<String?>()
    internal val humanPhoto: LiveData<String?> get() = _humanPhoto
    private var _humanCurrency = route.currency
    val humanCurrency: String?
        get() = _humanCurrency

    private val _overallSum = MutableLiveData<BigDecimal>()
    val overallSum: LiveData<BigDecimal>
        get() = _overallSum

    private val _openingAdjustment = MutableLiveData<BigDecimal>()
    val openingAdjustment: LiveData<BigDecimal> get() = _openingAdjustment

    private val _journal = MutableLiveData<CardJournal>()
    internal val journal: LiveData<CardJournal> get() = _journal
    private val _cardMode = MutableLiveData(CardMode.DEBTS)
    internal val cardMode: LiveData<CardMode> get() = _cardMode
    private var storedMode = CardMode.DEBTS
    private var showTargetDebt = savedStateHandle.get<Boolean>("showTargetDebt")
        ?: (route.showSettledDebts || route.openDebtId > 0 || createdDebtId > 0)
    private var preferredDebtId = savedStateHandle.get<Int>("preferredDebtId") ?: createdDebtId

    private val _journalDraft = savedStateHandle.getLiveData<JournalDraft?>("journalDraft", null)
    internal val journalDraft: LiveData<JournalDraft?> get() = _journalDraft
    private val _journalError = MutableLiveData<JournalSaveError?>()
    internal val journalError: LiveData<JournalSaveError?> get() = _journalError

    internal fun changeCardMode(mode: CardMode) {
        val id = humanId ?: return
        if (_isDeleting.value == true) return
        _isDeleting.value = true
        _operationFailed.value = false
        viewModelScope.launch {
            try {
                if (mode != storedMode) withContext(Dispatchers.IO) { people.setCardMode(id, mode) }
                storedMode = mode
                showTargetDebt = false
                savedStateHandle["showTargetDebt"] = false
                if (mode == CardMode.JOURNAL) completeEarlyEntriesHint()
                _cardMode.value = mode
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _operationFailed.value = true
                return@launch
            } finally {
                _isDeleting.value = false
            }
            retry()
        }
    }

    internal fun showSettledDebts() {
        showTargetDebt = true
        savedStateHandle["showTargetDebt"] = true
        selectDebtSection(DebtSection.SETTLED)
        _cardMode.value = CardMode.DEBTS
    }

    internal fun openJournalDraft(movement: JournalMovement? = null) {
        if (_isDeleting.value == true || _journalDraft.value != null) return
        val kind = movement?.kind ?: JournalKind.ENTRY
        require(kind == JournalKind.ENTRY || kind == JournalKind.EARLY)
        val amount = movement?.amount
        _journalError.value = null
        _journalDraft.value = JournalDraft(
            kind = kind,
            id = movement?.id ?: 0,
            requestId = (movement as? JournalMovement.Entry)?.row?.requestId ?: UUID.randomUUID().toString(),
            positive = amount == null || amount.signum() >= 0,
            amount = amount?.let { DecimalInput.format(it.abs(), locale = MoneyRegion.locale) }.orEmpty(),
            comment = movement?.comment.orEmpty(),
            day = movement?.day ?: LedgerDate.today(),
        )
    }

    internal fun updateJournalDraft(edit: (JournalDraft) -> JournalDraft) {
        if (_isDeleting.value == true) return
        _journalDraft.value = _journalDraft.value?.let(edit)
        _journalError.value = null
    }

    internal fun closeJournalDraft() {
        if (_isDeleting.value != true) _journalDraft.value = null
    }

    internal fun saveJournalDraft(
        amountText: String? = null,
        commentText: String? = null,
        doubleTapTimeoutMillis: Long = 0,
    ) {
        val id = humanId ?: return
        val current = _journalDraft.value ?: return
        val draft = current.copy(amount = amountText ?: current.amount, comment = commentText ?: current.comment)
        if (_isDeleting.value == true || _journal.value == null) return
        _journalDraft.value = draft
        val early = draft.kind == JournalKind.EARLY
        val unchangedAmount = draft.positive == draft.originalPositive && draft.amount == draft.originalAmount
        val magnitude = DecimalInput.parse(draft.amount, humanCurrency, locale = MoneyRegion.locale)?.takeIf { it.signum() > 0 }
        if (magnitude == null && !(early && unchangedAmount)) {
            _journalError.value = JournalSaveError.AMOUNT
            return
        }
        val amount = magnitude?.let { if (draft.positive) it else -it }
        val comment = draft.comment.trim().takeIf { it.isNotEmpty() }
        mutateJournal(isSave = true, doubleTapTimeoutMillis = doubleTapTimeoutMillis) {
            val changed = if (early) transaction.run {
                val history = PersonDebtHistory.from(getAllDebtsByIdUseCase.execute(id))
                val original = history.earlyEntries.first { it.id == draft.id && it.idHuman == id }
                val day = if (draft.day == draft.originalDay) original.date else draft.day
                val sum = if (unchangedAmount) original.sum else requireNotNull(amount)
                editDebt.execute(original.id, sum, id, comment, day)
                original.sum.compareTo(sum) != 0 || original.info.orEmpty() != comment.orEmpty() ||
                    original.date != day
            } else {
                people.saveJournalEntry(JournalEntry(draft.id, id, requireNotNull(amount), draft.day, comment, draft.requestId))
            }
            if (changed) {
                interstitialActions.recordAction()
                ratingPrompt.recordSave()
            }
        }
    }

    internal fun deleteJournalEntry() {
        val id = humanId ?: return
        val draft = _journalDraft.value ?: return
        if (draft.id == 0 || _isDeleting.value == true || _journal.value == null) return
        mutateJournal(isSave = false) {
            when (draft.kind) {
                JournalKind.ENTRY -> check(people.deleteJournalEntry(id, draft.id, draft.requestId))
                JournalKind.EARLY -> transaction.run {
                    val history = PersonDebtHistory.from(getAllDebtsByIdUseCase.execute(id))
                    val original = history.earlyEntries.first { it.id == draft.id && it.idHuman == id }
                    deleteDebtUseCase.execute(original)
                }
                else -> error("Only journal entries can be deleted here")
            }
        }
    }

    private fun mutateJournal(isSave: Boolean, doubleTapTimeoutMillis: Long = 0, change: () -> Unit) {
        val started = TimeSource.Monotonic.markNow()
        _isDeleting.value = true
        _journalError.value = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    change()
                }
                // Keep the disabled dialog over the journal until a second tap can no longer
                // hit Add entry or a row underneath. Time spent writing counts towards the timeout.
                delay(doubleTapTimeoutMillis - started.elapsedNow().inWholeMilliseconds)
                _journalDraft.value = null
                if (isSave) usefulAction.tryEmit(DebtSave.JOURNAL_ENTRY)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.e("DebtDetails", "Could not change journal entry", failure)
                _journalError.value = JournalSaveError.FAILED
                return@launch
            } finally {
                _isDeleting.value = false
            }
            retry()
        }
    }

    private val _debtDeleted = MutableLiveData<Unit>()
    val debtDeleted: LiveData<Unit>
        get() = _debtDeleted

    val debtActionId = savedStateHandle.getLiveData<Int?>("debtActionId", null)

    fun selectDebtAction(id: Int?) {
        debtActionId.value = id
    }

    private val _debtOrder = MutableLiveData<Pair<DebtOrderAttribute, Boolean>>()
    val debtOrder: LiveData<Pair<DebtOrderAttribute, Boolean>> = _debtOrder
    private val _debtFilter = MutableLiveData(
        savedStateHandle.get<String>("historyFilter")?.let { value ->
            Filter.entries.firstOrNull { it.name == value }
        } ?: Filter.ALL
    )
    val debtFilter: LiveData<Filter> = _debtFilter
    private val _isDeleting = MutableLiveData(false)
    val isDeleting: LiveData<Boolean> = _isDeleting
    private val _humanDeleted = MutableLiveData(false)
    val humanDeleted: LiveData<Boolean> = _humanDeleted
    private val _operationFailed = MutableLiveData(false)
    val operationFailed: LiveData<Boolean> = _operationFailed

    private val _settledRepaymentRequest = MutableLiveData<String?>()
    internal val settledRepaymentRequest: LiveData<String?> get() = _settledRepaymentRequest
    private val _repaymentToReveal = MutableLiveData<Int?>()
    internal val repaymentToReveal: LiveData<Int?> get() = _repaymentToReveal

    internal fun finishSettledRepayment(repayment: DebtDomain, reveal: Boolean) {
        if (_settledRepaymentRequest.value != repayment.operationId) return
        _settledRepaymentRequest.value = null
        if (!reveal) return

        val history = _loans.value ?: return
        val loan = repayment.repaymentOfId?.let(history::loan)?.takeIf { it.remaining.signum() == 0 } ?: return
        val filter = _debtFilter.value ?: Filter.ALL
        if (!history.includesEntry(loan.original, filter)) {
            _debtFilter.value = Filter.ALL
            savedStateHandle["historyFilter"] = Filter.ALL.name
            applySort()
        }
        showSettledDebts()
        _repaymentToReveal.value = repayment.id
    }

    internal fun onRepaymentRevealed(id: Int) {
        if (_repaymentToReveal.value == id) _repaymentToReveal.value = null
    }

    private val _repaymentToRestore = MutableLiveData<Int?>(null)
    internal val repaymentToRestore: LiveData<Int?> = _repaymentToRestore

    val repaymentDebtId = savedStateHandle.getLiveData<Int?>("repaymentDebtId", null)
    val repaymentAmount = savedStateHandle.getLiveData("repaymentAmount", "")
    val repaymentError = MutableLiveData<RepaymentError?>(null)
    private val _repaymentSaved = MutableLiveData(false)
    val repaymentSaved: LiveData<Boolean> = _repaymentSaved
    private val feedback = MutableSharedFlow<RepaymentFeedback>(extraBufferCapacity = 1)
    val repaymentFeedback = feedback.asSharedFlow()
    private val usefulAction = MutableSharedFlow<DebtSave>(extraBufferCapacity = 1)
    internal val usefulActionSaved = usefulAction.asSharedFlow()
    val repaymentRemaining = MutableLiveData<BigDecimal>()

    fun originalDebt(id: Int): DebtDomain? = _loans.value?.loan(id)?.original
    fun hasRepayments(id: Int): Boolean = _loans.value?.loan(id)?.hasRepaymentHistory == true
    fun remaining(debt: DebtDomain): BigDecimal = _loans.value?.loan(debt.id)?.remaining ?: BigDecimal.ZERO

    fun selectDebtSection(section: DebtSection) {
        if (section == _section.value) return
        savedStateHandle["debtSection"] = section
        _section.value = section
        if (_screenState.value == DebtDetailsState.SUCCESS || _screenState.value == DebtDetailsState.EMPTY) updateVisibleRows()
    }

    internal fun onDebtSectionClick(section: DebtSection) {
        if (section != _section.value) {
            _settledRepaymentRequest.value = null
            _repaymentToReveal.value = null
            clearPreferredDebt()
        }
        if (section == DebtSection.EARLY && _section.value != DebtSection.EARLY) {
            completeEarlyEntriesHint()
        }
        selectDebtSection(section)
    }

    internal fun completeEarlyEntriesHint() {
        if (_loans.value?.earlyEntries?.isNotEmpty() == true) {
            upgradeGuidance.completeEarlyEntriesHint()
        }
    }

    internal fun showAddedDebt(positive: Boolean) {
        savedStateHandle["addedDebtDirection"] = if (positive) Filter.POSITIVE.name else Filter.NEGATIVE.name
    }

    fun openRepayment(debt: DebtDomain) {
        if (_isDeleting.value == true || debt.repaymentOfId != null || remaining(debt).signum() <= 0) return
        _settledRepaymentRequest.value = null
        savedStateHandle["repaymentRequestId"] = UUID.randomUUID().toString()
        savedStateHandle["repaymentDay"] = LedgerDate.today()
        repaymentAmount.value = ""
        repaymentError.value = null
        repaymentRemaining.value = remaining(debt)
        repaymentDebtId.value = debt.id
    }

    internal fun editRepayment(debt: DebtDomain) {
        if (_isDeleting.value == true || debt.repaymentOfId == null || debt.cancelled) return
        val available = repaymentLimit(debt) ?: return
        repaymentAmount.value = DecimalInput.format(debt.sum.abs(), locale = MoneyRegion.locale)
        repaymentError.value = null
        repaymentRemaining.value = available
        repaymentDebtId.value = debt.id
    }

    private fun repaymentLimit(debt: DebtDomain): BigDecimal? {
        val loan = _loans.value?.loan(debt.repaymentOfId ?: debt.id) ?: return null
        return if (debt.repaymentOfId != null) loan.remaining + debt.sum.abs() else loan.remaining
    }

    fun changeRepaymentAmount(text: String) {
        repaymentAmount.value = text
        repaymentError.value = null
    }

    fun closeRepayment() {
        if (_isDeleting.value == true) return
        repaymentDebtId.value = null
        _repaymentSaved.value = false
        savedStateHandle.remove<String>("repaymentRequestId")
        savedStateHandle.remove<String>("repaymentDay")
    }

    fun saveRepayment() {
        if (_isDeleting.value == true || _repaymentSaved.value == true || _screenState.value == DebtDetailsState.LOADING) return
        val debt = _initialDebtList.value?.firstOrNull { it.id == repaymentDebtId.value } ?: return
        val rest = repaymentLimit(debt) ?: return
        val editing = debt.repaymentOfId != null
        repaymentRemaining.value = rest
        val text = repaymentAmount.value.orEmpty()
        val amount = DecimalInput.parse(text, humanCurrency, previous = rest, locale = MoneyRegion.locale)
            ?: debt.sum.abs().takeIf { editing }?.let { DecimalInput.parse(text, humanCurrency, previous = it, locale = MoneyRegion.locale) }
        val error = repaymentValidationError(amount, rest)
        if (error != null) {
            if (error == RepaymentError.EXCEEDS_REMAINING) feedback.tryEmit(RepaymentFeedback.OVER_LIMIT)
            repaymentError.value = error
            return
        }
        checkNotNull(amount)
        _isDeleting.value = true
        repaymentError.value = null
        viewModelScope.launch {
            try {
                if (editing) {
                    val settled = withContext(Dispatchers.IO) { recordRepayment.updateAmount(debt.id, debt.idHuman, amount) }
                    if (settled) feedback.tryEmit(RepaymentFeedback.SETTLED)
                } else {
                    val request = savedStateHandle.get<String>("repaymentRequestId") ?: return@launch
                    val day = savedStateHandle.get<String>("repaymentDay") ?: return@launch
                    val repayment = withContext(Dispatchers.IO) {
                        val result = recordRepayment.execute(debt.id, debt.idHuman, amount, day, request)
                        if (result != RecordRepaymentUseCase.Result.ALREADY_RECORDED) {
                            reminderAnalytics.saved(ReminderSection.DEBTS, debt.id)
                            savedOperationAnalytics.debtRepaymentSaved()
                            interstitialActions.recordAction()
                            ratingPrompt.recordSave()
                            debtUsageAnalytics.existingDebtActionSaved()
                        }
                        result
                    }
                    if (repayment == RecordRepaymentUseCase.Result.SETTLED) {
                        _settledRepaymentRequest.value = request
                        feedback.tryEmit(RepaymentFeedback.SETTLED)
                        usefulAction.tryEmit(DebtSave.FINAL_REPAYMENT)
                    } else if (repayment == RecordRepaymentUseCase.Result.RECORDED) {
                        usefulAction.tryEmit(DebtSave.PARTIAL_REPAYMENT)
                    }
                }
                _repaymentSaved.value = true
                _debtDeleted.value = Unit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exceeded: RepaymentExceedsRemaining) {
                feedback.tryEmit(RepaymentFeedback.OVER_LIMIT)
                repaymentRemaining.value = exceeded.remaining
                repaymentError.value = RepaymentError.EXCEEDS_REMAINING
            } catch (_: Exception) {
                repaymentError.value = RepaymentError.SAVE_FAILED
            } finally {
                _isDeleting.value = false
            }
            retry()
        }
    }

    init {
        retry()
    }

    internal fun onResume() {
        if (hasResumed && loadJob?.isActive != true) retry()
        hasResumed = true
    }

    fun retry() {
        if (_isDeleting.value == true) return
        loadJob?.cancel()
        if (_initialDebtList.value == null) _screenState.value = DebtDetailsState.LOADING
        loadJob = viewModelScope.launch {
            try {
                if (_debtOrder.value == null) {
                    val preference = withContext(Dispatchers.IO) { getDebtOrder.execute() }
                    val attribute = when (savedStateHandle.get<String>("historyOrder")) {
                        "creation" -> DebtOrderAttribute.CreationDate
                        "date" -> DebtOrderAttribute.Date
                        "sum" -> DebtOrderAttribute.Sum
                        else -> preference.first
                    }
                    _debtOrder.value = attribute to
                        (savedStateHandle.get<Boolean>("historyAscending") ?: preference.second)
                }
                val id = humanId?.takeIf { it > 0 } ?: if (route.newHuman && savedStateHandle.get<Boolean>("newHuman") != false) {
                    withContext(Dispatchers.IO) { getLastHumanIdUseCase.exectute() }
                } else null
                require(id != null && id > 0) { "Missing history ID" }
                _humanId = id
                savedStateHandle["idHuman"] = id
                savedStateHandle["newHuman"] = false
                val (allDebts, person, entries) = withContext(Dispatchers.IO) {
                    transaction.run {
                        Triple(getAllDebtsByIdUseCase.execute(id), requireNotNull(people.getHuman(id)), people.getJournalEntries(id))
                    }
                }
                val order = requireNotNull(_debtOrder.value)
                val debts = allDebts.filterNot { it.cancelled }
                val (personLoans, sortedDebts, cardJournal) = withContext(Dispatchers.Default) {
                    // If a legacy row fails to sort, keep the snapshot and try the active filter below.
                    val sorted = try {
                        sortDebts(debts, order)
                    } catch (_: Exception) {
                        null
                    }
                    val history = PersonDebtHistory.from(allDebts)
                    Triple(history, sorted, CardJournal(person, debts, entries, history))
                }
                _humanCurrency = person.currency
                _loans.value = personLoans
                storedMode = person.cardMode
                _cardMode.value = if (showTargetDebt) CardMode.DEBTS else storedMode
                _journal.value = cardJournal
                _journalDraft.value?.takeIf { it.id == 0 }?.let { draft ->
                    if (entries.any { it.requestId == draft.requestId }) closeJournalDraft()
                }
                savedStateHandle.remove<String>("addedDebtDirection")?.let { direction ->
                    savedStateHandle["debtSection"] = DebtSection.OPEN
                    if (_debtFilter.value?.name != direction) {
                        _debtFilter.value = Filter.ALL
                        savedStateHandle["historyFilter"] = Filter.ALL.name
                    }
                }
                val requested = savedStateHandle.get<DebtSection>("debtSection")
                    ?: DebtSection.SETTLED.takeIf { route.showSettledDebts }
                _section.value = when {
                    requested == DebtSection.EARLY && cardJournal.journalEntries.isEmpty() -> DebtSection.OPEN
                    requested != null -> requested
                    personLoans.openLoans.isEmpty() && cardJournal.journalEntries.isNotEmpty() -> DebtSection.EARLY
                    else -> DebtSection.OPEN
                }
                _initialDebtList.value = debts
                _overallSum.value = person.sumDebt
                _openingAdjustment.value = person.openingAdjustment
                _humanName.value = person.name
                _humanPhoto.value = person.photo
                val request = savedStateHandle.get<String>("repaymentRequestId")
                if (_repaymentSaved.value != true && request != null && allDebts.any { it.operationId == request }) {
                    closeRepayment()
                }
                repaymentDebtId.value?.let { selected ->
                    val selectedDebt = _initialDebtList.value?.firstOrNull { it.id == selected }
                    val available = selectedDebt?.let(::repaymentLimit)
                    if (available == null) closeRepayment() else repaymentRemaining.value = available
                }
                if (route.openDebtId > 0 && savedStateHandle.get<Boolean>("reminderOpened") != true) {
                    savedStateHandle["reminderOpened"] = true
                    personLoans.loan(route.openDebtId)?.let { loan ->
                        selectDebtSection(if (loan.remaining.signum() == 0) DebtSection.SETTLED else DebtSection.OPEN)
                        selectDebtAction(route.openDebtId)
                    }
                }
                applySort(sortedDebts?.takeIf { order == _debtOrder.value })
                _refreshFailed.value = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (_initialDebtList.value == null) _screenState.value = DebtDetailsState.ERROR
                else _refreshFailed.value = true
            }
        }
    }

    private fun applySort(presorted: List<DebtDomain>? = null) {
        try {
            val history = _loans.value ?: return
            val filter = _debtFilter.value ?: Filter.ALL
            val source = presorted ?: _initialDebtList.value.orEmpty()
            val filtered = if (filter == Filter.ALL) source else source.filter { history.includesEntry(it, filter) }
            _resultedDebtList.value = if (presorted != null) filtered else sortDebts(filtered, requireNotNull(_debtOrder.value))
            updateVisibleRows()
        } catch (_: Exception) {
            // Legacy locale-dependent dates can fail to sort. Keep the records unchanged;
            // the screen offers retry and lets the user select creation order instead.
            _screenState.value = DebtDetailsState.ERROR
        }
    }

    private fun updateVisibleRows() {
        if (_section.value == DebtSection.EARLY) {
            val rows = _journal.value?.sortedJournalEntries(
                _debtFilter.value ?: Filter.ALL, requireNotNull(_debtOrder.value),
            ).orEmpty()
            _visibleJournalRows.value = rows
            _visibleDebtRows.value = emptyList()
            _screenState.value = if (rows.isEmpty()) DebtDetailsState.EMPTY else DebtDetailsState.SUCCESS
            return
        }
        val history = _loans.value ?: return
        val sorted = _resultedDebtList.value.orEmpty()
        val loans = if (_section.value == DebtSection.SETTLED) history.settledLoans else history.openLoans
        val sectionById = loans.associateBy { it.original.id }
        val rows = buildList {
            val preferred = sectionById[preferredDebtId]?.takeIf { loan -> sorted.any { it.id == loan.original.id } }
            if (preferred != null) {
                add(preferred.original)
                addAll(preferred.repayments)
            }
            for (row in sorted) {
                if (row.id == preferred?.original?.id) continue
                val loan = sectionById[row.id] ?: continue
                add(loan.original)
                addAll(loan.repayments)
            }
        }
        _visibleJournalRows.value = emptyList()
        _visibleDebtRows.value = rows
        _screenState.value = if (rows.isEmpty()) DebtDetailsState.EMPTY else DebtDetailsState.SUCCESS
    }

    fun saveDebtOrder(order: Pair<DebtOrderAttribute, Boolean>) {
        setDebtOrder.execute(order)
    }

    suspend fun saveDue(id: Int, day: String?, minute: Int?) {
        val owner = requireNotNull(humanId)
        withContext(Dispatchers.IO) {
            val (changed, reminderChanged) = transaction.run {
                val current = getAllDebtsByIdUseCase.execute(owner).first { it.id == id }
                val due = DebtDueChange(day, minute)
                editDebt.execute(id, current.sum, owner, current.info, current.date, due)
                (day != current.dueDay || minute != current.reminderMinute) to
                    due.schedulesReminderComparedTo(current)
            }
            if (changed) ratingPrompt.recordSave()
            if (reminderChanged) debtUsageAnalytics.existingDebtActionSaved()
        }
        retry()
    }

    fun deleteHuman() {
        val id = humanId ?: return
        if (_isDeleting.value == true) return
        _isDeleting.value = true
        _operationFailed.value = false
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { transaction.run {
                    deleteHumanUseCase.execute(id)
                    deleteDebtsByHumanIdUseCase.execute(id)
                } }
                _humanDeleted.value = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _operationFailed.value = true
            } finally {
                _isDeleting.value = false
            }
        }
    }

    fun deleteDebt(debtDomain: DebtDomain) {
        val id = humanId ?: return
        if (_isDeleting.value == true) return
        _isDeleting.value = true
        _operationFailed.value = false
        viewModelScope.launch {
            try {
                val removed = withContext(Dispatchers.IO) { transaction.run {
                    val current = getAllDebtsByIdUseCase.execute(id).firstOrNull { it.id == debtDomain.id && !it.cancelled }
                    if (current != null) {
                        deleteDebtUseCase.execute(current)
                        addSumUseCase.execute(humanId = id, sum = -current.sum)
                    }
                    current
                } }
                if (removed?.repaymentOfId != null) _repaymentToRestore.value = removed.id
                _debtDeleted.value = Unit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _operationFailed.value = true
            } finally {
                _isDeleting.value = false
            }
            retry()
        }
    }

    fun dismissOperationError() {
        _operationFailed.value = false
    }

    internal fun finishRepaymentUndo(debtId: Int, restore: Boolean) {
        if (_repaymentToRestore.value != debtId) return
        _repaymentToRestore.value = null
        if (!restore) return
        val owner = humanId ?: return
        viewModelScope.launch {
            _isDeleting.asFlow().first { it == false && _isDeleting.value == false }
            _isDeleting.value = true
            _operationFailed.value = false
            try {
                val settled = withContext(Dispatchers.IO) { recordRepayment.restore(debtId, owner) }
                if (settled) feedback.tryEmit(RepaymentFeedback.SETTLED)
                _debtDeleted.value = Unit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (failure is RepaymentExceedsRemaining) feedback.tryEmit(RepaymentFeedback.OVER_LIMIT)
                _operationFailed.value = true
            } finally {
                _isDeleting.value = false
            }
            retry()
        }
    }

    fun onSetDebtSort(filter: Filter, order: Pair<DebtOrderAttribute, Boolean>) {
        clearPreferredDebt()
        _debtFilter.value = filter
        _debtOrder.value = order
        savedStateHandle["historyFilter"] = filter.name
        savedStateHandle["historyOrder"] = when (order.first) {
            DebtOrderAttribute.CreationDate -> "creation"
            DebtOrderAttribute.Date -> "date"
            DebtOrderAttribute.Sum -> "sum"
        }
        savedStateHandle["historyAscending"] = order.second
        if (_initialDebtList.value != null) applySort() else retry()
    }

    private fun clearPreferredDebt() {
        preferredDebtId = -1
        savedStateHandle["preferredDebtId"] = preferredDebtId
    }
}
