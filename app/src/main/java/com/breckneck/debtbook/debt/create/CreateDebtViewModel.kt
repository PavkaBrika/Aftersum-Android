package com.breckneck.debtbook.debt.create

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.core.navigation.DebtForm
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.app.DebtUsageAnalytics
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.CardMode
import com.breckneck.deptbook.domain.model.DebtDueChange
import com.breckneck.deptbook.domain.model.HumanDomain
import com.breckneck.deptbook.domain.model.JournalEntry
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.repository.DataTransaction
import com.breckneck.deptbook.domain.repository.HumanRepository
import com.breckneck.deptbook.domain.usecase.Debt.*
import com.breckneck.deptbook.domain.usecase.Debt.GetCurrentDateUseCase
import com.breckneck.deptbook.domain.usecase.Human.*
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.Serializable
import java.math.BigDecimal
import java.util.UUID
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class SavedDebtOwner(
    val id: Int,
    val name: String,
    val currency: String,
    val journalEntry: Boolean = false,
    val createdDebtId: Int = -1,
) : Serializable

internal fun List<HumanDomain>.matchingDebtOwners(name: String, currency: String): List<HumanDomain> =
    filter { it.currency == currency && it.name.trim().equals(name.trim(), ignoreCase = true) }

private const val CONTACT_PHOTO_NAME = "draftContactPhotoName"
private const val DRAFT_PHOTO = "draftPersonPhoto"

@HiltViewModel(assistedFactory = CreateDebtViewModel.Factory::class)
class CreateDebtViewModel @AssistedInject internal constructor(
    private val getDefaultCurrency: GetDefaultCurrency,
    private val getCurrentDateUseCase: GetCurrentDateUseCase,
    private val setHuman: SetHumanUseCase,
    private val getLastHumanId: GetLastHumanIdUseCase,
    private val setDebt: SetDebtUseCase,
    private val editDebt: EditDebtUseCase,
    private val getDebts: GetAllDebtsByIdUseCase,
    private val addSum: AddSumUseCase,
    private val transaction: DataTransaction,
    private val savedState: SavedStateHandle,
    private val people: HumanRepository,
    private val debtUsageAnalytics: DebtUsageAnalytics,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val entryAnalytics: EntryAnalytics,
    @Assisted private val route: DebtForm,
    @Assisted private val entrySource: EntrySource,
) : ViewModel() {
    @AssistedFactory
    internal interface Factory {
        fun create(route: DebtForm, entrySource: EntrySource): CreateDebtViewModel
    }


    val isSaving = MutableLiveData(false)
    val saveError = MutableLiveData(false)
    internal val draftPhoto = savedState.getLiveData<String?>(DRAFT_PHOTO, null)
    internal val loadingPhoto = MutableLiveData(false)
    internal val photoError = MutableLiveData(false)
    internal val savedOwner = savedState.getLiveData<SavedDebtOwner>("savedDebtOwner")
    internal val needsPersonChoice = MutableLiveData(false)
    private val _availablePeople = MutableLiveData<List<HumanDomain>>(emptyList())
    internal val availablePeople: LiveData<List<HumanDomain>> = _availablePeople
    private val _personBalances = MutableLiveData<Map<Int, BigDecimal>>(emptyMap())
    internal val personBalances: LiveData<Map<Int, BigDecimal>> = _personBalances
    internal val selectedPersonId = savedState.getLiveData<Int?>("draftPersonId", null)

    init {
        if (route.idHuman <= 0) {
            viewModelScope.launch {
                reloadPeople()
            }
        }
    }

    private suspend fun reloadPeople() {
        try {
            val (persons, balances) = withContext(Dispatchers.IO) {
                transaction.run {
                    val persons = people.getAllHumans()
                    val journalTotals = people.getJournalTotals()
                    val balances = persons.associate { person ->
                        val roundoff = if (person.openingAdjustment.signum() == 0) BigDecimal.ZERO else {
                            PersonDebtHistory.from(getDebts.execute(person.id))
                                .openingRoundoff(person.openingAdjustment, person.currency)
                        }
                        val journalTotal = journalTotals[person.id] ?: BigDecimal.ZERO
                        person.id to (person.sumDebt - roundoff + journalTotal)
                    }
                    persons to balances
                }
            }
            _personBalances.value = balances
            _availablePeople.value = persons
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("CreateDebt", "Could not read people", error)
        }
    }

    internal fun selectPerson(id: Int?) {
        savedState["draftPersonId"] = id
        needsPersonChoice.value = false
    }

    internal fun selectCurrency(value: String) {
        if (currency.value == value) return
        currency.value = value
        needsPersonChoice.value = false
    }

    internal fun selectContact(name: String) {
        selectPerson(null)
        savedState[CONTACT_PHOTO_NAME] = name
        savedState.set<String?>(DRAFT_PHOTO, null)
        photoError.value = false
    }

    internal fun photoMatchesName(name: String): Boolean =
        savedState.get<String>(CONTACT_PHOTO_NAME)?.trim()?.equals(name.trim(), ignoreCase = true) != false

    internal fun setContactPhoto(name: String, readPhoto: suspend () -> String) {
        if (savedState.get<String>(CONTACT_PHOTO_NAME) == name) loadPhoto(name, readPhoto)
    }

    internal fun setPhoto(readPhoto: suspend () -> String?) = loadPhoto(null, readPhoto)

    private fun loadPhoto(contactName: String?, readPhoto: suspend () -> String?) {
        if (isSaving.value == true || loadingPhoto.value == true) return
        loadingPhoto.value = true
        photoError.value = false
        viewModelScope.launch {
            try {
                val photo = readPhoto()
                savedState[CONTACT_PHOTO_NAME] = contactName
                savedState[DRAFT_PHOTO] = photo
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                photoError.value = true
            } finally {
                loadingPhoto.value = false
            }
        }
    }
    private val initialDueDay = route.dueDayOnEdit?.let(LedgerDate::canonical)
    private val initialRemind = route.remindOnEdit
    val dueDay: LiveData<String?> = savedState.getLiveData("dueDay", initialDueDay)
    val remind: LiveData<Boolean> = savedState.getLiveData("remind", initialRemind)
    private val initialMinute = route.minuteOnEdit.takeIf { it >= 0 } ?: DebtReminderPolicy.DEFAULT_MINUTE
    val minute: LiveData<Int> = savedState.getLiveData("draftMinute", initialMinute)
    val hasRepayments = route.hasRepayments
    internal var deadlineChoice: Int
        get() = savedState["deadlineChoice"] ?: 0
        set(value) { savedState["deadlineChoice"] = value }

    internal val existingId get() = route.idDebt
    internal var overrideOff: Boolean?
        get() = savedState["overrideOff"]
        set(value) { savedState["overrideOff"] = value }
    val canRemind = route.canRemind

    val hasDueChange: Boolean
        get() = canRemind && (dueDay.value != initialDueDay || remind.value != initialRemind ||
            (remind.value == true && minute.value != initialMinute))

    fun hasPastReminder(): Boolean {
        val day = dueDay.value ?: return false
        val time = minute.value ?: return false
        return hasDueChange && remind.value == true && DebtReminderPolicy.trigger(day, time) <= System.currentTimeMillis()
    }

    fun setDueDraft(day: String?, selectedMinute: Int?) {
        if (!canRemind) return
        savedState["dueDay"] = day
        savedState["remind"] = selectedMinute != null
        if (selectedMinute != null) savedState["draftMinute"] = selectedMinute
    }

    fun saveDebt(
        humanId: Int, debtId: Int, name: String, sum: BigDecimal, date: String, info: String,
        journalEntry: Boolean = false,
    ) {
        if (isSaving.value == true || loadingPhoto.value == true || savedOwner.value != null) return
        val draftCurrency = requireNotNull(currency.value)
        val photo = draftPhoto.value.takeIf { photoMatchesName(name) }
        val journalRequestId = if (journalEntry) {
            savedState.get<String>("journalRequestId")
                ?: UUID.randomUUID().toString().also { savedState["journalRequestId"] = it }
        } else null
        val comment = info.ifBlank { null }
        val selectedDay = dueDay.value
        val reminderEnabled = remind.value == true
        val selectedMinute = minute.value.takeIf { reminderEnabled }
        val due = if (hasDueChange) DebtDueChange(selectedDay, selectedMinute) else null
        isSaving.value = true
        saveError.value = false
        needsPersonChoice.value = false
        viewModelScope.launch {
            try {
                val owner = withContext(Dispatchers.IO) {
                    val (owner, changed, reminderChanged) = transaction.run {
                        val owner = resolveOwner(humanId, name.trim(), draftCurrency, photo, journalEntry)
                        val id = owner.id
                        var reminderChanged = false
                        var result = owner
                        val changed = when {
                            journalRequestId != null -> {
                                check(debtId <= 0)
                                val day = requireNotNull(LedgerDate.canonical(date))
                                val entry = JournalEntry(0, id, sum, day, comment, journalRequestId)
                                entry.validate(owner.currency)
                                people.saveJournalEntry(entry)
                            }
                            debtId > 0 -> {
                                val previous = requireNotNull(getDebts.execute(id).firstOrNull { it.id == debtId })
                                editDebt.execute(debtId, sum, id, comment, date, due)
                                addSum.execute(id, sum - previous.sum)
                                reminderChanged = due?.schedulesReminderComparedTo(previous) == true
                                val dueChanged = due != null &&
                                    (due.day != previous.dueDay || due.minute != previous.reminderMinute)
                                previous.sum.compareTo(sum) != 0 || previous.info.orEmpty() != comment.orEmpty() ||
                                    previous.date != date || dueChanged
                            }
                            else -> {
                                val createdDebtId = setDebt.execute(sum, id, comment, date, selectedDay, selectedMinute)
                                addSum.execute(id, sum)
                                result = owner.copy(createdDebtId = createdDebtId)
                                true
                            }
                        }
                        Triple(result, changed, reminderChanged)
                    }
                    if (changed) {
                        interstitialActions.recordAction()
                        ratingPrompt.recordSave()
                    }
                    when {
                        debtId <= 0 && !journalEntry -> {
                            debtUsageAnalytics.debtCreated()
                            entryAnalytics.entrySaved(EntryType.DEBT, entrySource)
                        }
                        reminderChanged -> debtUsageAnalytics.existingDebtActionSaved()
                    }
                    owner
                }
                savedOwner.value = owner
            } catch (_: AmbiguousDebtOwner) {
                needsPersonChoice.value = true
                reloadPeople()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveError.value = true
                Log.e("CreateDebt", "Saving debt failed")
            } finally {
                isSaving.value = false
            }
        }
    }

    private fun resolveOwner(id: Int, name: String, currency: String, photo: String?, journalEntry: Boolean): SavedDebtOwner {
        val existing = if (id > 0) {
            requireNotNull(people.getHuman(id))
        } else {
            val matches = people.getAllHumans().matchingDebtOwners(name, currency)
            if (matches.size > 1) throw AmbiguousDebtOwner()
            matches.singleOrNull()
        }
        if (existing != null) {
            check(!journalEntry || existing.cardMode == CardMode.JOURNAL)
            return SavedDebtOwner(existing.id, existing.name, existing.currency, journalEntry)
        }
        require(name.isNotBlank())
        val mode = if (journalEntry) CardMode.JOURNAL else CardMode.DEBTS
        setHuman.execute(name, BigDecimal.ZERO, currency, photo, mode)
        return SavedDebtOwner(getLastHumanId.exectute(), name, currency, journalEntry)
    }

    private class AmbiguousDebtOwner : IllegalStateException()

    val currency = savedState.getLiveData("draftCurrency", route.currency ?: getDefaultCurrency.execute())
    val date: LiveData<String> = savedState.getLiveData(
        "selectedDebtDate", route.date ?: getCurrentDateUseCase.execute()
    )

    fun setStoredDate(date: String) {
        savedState["selectedDebtDate"] = date
    }
}
