package com.breckneck.debtbook.finance.create

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.core.navigation.FinanceForm
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.usecase.Finance.GetFinanceByCategoryId
import com.breckneck.deptbook.domain.usecase.Finance.SetFinance
import com.breckneck.deptbook.domain.usecase.Finance.UpdateFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.DeleteFinanceCategory
import com.breckneck.deptbook.domain.usecase.FinanceCategory.GetFinanceCategoriesByState
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import com.breckneck.deptbook.domain.util.LedgerDate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.io.Serializable

internal data class FinanceEntryResult(
    val direction: FinanceCategoryState,
    val day: String,
    val currency: String,
) : Serializable

private const val SAVED_ENTRY = "saved_finance_entry"
private const val SAVE_COMPLETED = "finance_save_completed"

@HiltViewModel(assistedFactory = CreateFinanceViewModel.Factory::class)
class CreateFinanceViewModel @AssistedInject internal constructor(
    private val saved: SavedStateHandle,
    private val setFinance: SetFinance,
    private val getFinances: GetFinanceByCategoryId,
    private val updateFinance: UpdateFinance,
    private val deleteCategory: DeleteFinanceCategory,
    private val getCategories: GetFinanceCategoriesByState,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    @Assisted private val route: FinanceForm,
) : ViewModel() {
    @AssistedFactory
    internal interface Factory {
        fun create(route: FinanceForm): CreateFinanceViewModel
    }

    private var original: Finance? = null
    val editing = route.financeId > 0
    internal val entryResult: FinanceEntryResult? get() = saved[SAVED_ENTRY]
    internal val canChangeCurrency = !editing && route.categoryId <= 0
    private val selectedCurrency = saved.getLiveData("draftCurrency", route.currency)
    internal val draftCurrency: LiveData<String> = selectedCurrency
    val currency get() = original?.currency ?: requireNotNull(selectedCurrency.value)
    val amount get() = saved.get<String>("amount") ?: original?.let { DecimalInput.format(it.sum, currency = currency) }.orEmpty()
    val comment get() = saved.get<String>("comment") ?: original?.info.orEmpty()
    val day = saved.getLiveData("draftDay", route.day)
    val direction = saved.getLiveData("draftDirection", FinanceCategoryState.valueOf(route.categoryState))
    val categoryId = saved.getLiveData("selectedCategory", route.categoryId.coerceAtLeast(0))

    enum class OriginalState { LOADING, READY, MISSING, FAILED }

    private val originalStatus = MutableLiveData(if (editing) OriginalState.LOADING else OriginalState.READY)
    val originalState: LiveData<OriginalState> = originalStatus
    private var originalLoad: Job? = null
    val categories = MutableLiveData<List<FinanceCategory>>(emptyList())
    val loadFailed = MutableLiveData(false)
    private val pendingDeletion = saved.getLiveData<Int?>("pendingCategoryDeletion", null)
    internal val pendingCategoryDeletion: LiveData<Int?> = pendingDeletion
    private val deletionInProgress = MutableLiveData(false)
    internal val deleting: LiveData<Boolean> = deletionInProgress
    private val deletionFailed = MutableLiveData(false)
    internal val deleteFailed: LiveData<Boolean> = deletionFailed
    private var load: Job? = null

    enum class SaveState { IDLE, SAVING, SAVED, ERROR }
    private val status = MutableLiveData(
        if (saved.get<Boolean>(SAVE_COMPLETED) == true) SaveState.SAVED else SaveState.IDLE,
    )
    val saveState: LiveData<SaveState> = status
    private var saveHandled = false

    init {
        if (editing && status.value != SaveState.SAVED) loadOriginal()
    }

    internal fun takeSaveCompletion(): Boolean {
        if (status.value != SaveState.SAVED || saveHandled) return false
        saveHandled = true
        return true
    }

    fun loadOriginal() {
        originalLoad?.cancel()
        originalStatus.value = OriginalState.LOADING
        originalLoad = viewModelScope.launch {
            try {
                original = withContext(Dispatchers.IO) {
                    getFinances.execute(route.categoryId).firstOrNull { it.id == route.financeId }
                }
                originalStatus.value = if (original == null) OriginalState.MISSING else OriginalState.READY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                originalStatus.value = OriginalState.FAILED
            }
        }
    }

    fun changeAmount(value: String) { saved["amount"] = value }
    fun changeComment(value: String) { saved["comment"] = value }

    internal fun changeCurrency(code: String) {
        if (canChangeCurrency && status.value != SaveState.SAVING && status.value != SaveState.SAVED) {
            selectedCurrency.value = code
        }
    }

    fun changeDirection(value: FinanceCategoryState) {
        if (editing || direction.value == value || deleting.value == true) return
        direction.value = value
        categoryId.value = 0
        categories.value = emptyList()
        reload()
    }

    fun reload() {
        load?.cancel()
        val selected = requireNotNull(direction.value)
        loadFailed.value = false
        load = viewModelScope.launch {
            try {
                categories.value = withContext(Dispatchers.IO) { getCategories.execute(selected) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadFailed.value = true
            }
        }
    }

    internal fun requestCategoryDeletion(id: Int) {
        if (editing || deleting.value == true || status.value == SaveState.SAVING || status.value == SaveState.SAVED) return
        if (categories.value.orEmpty().none { it.id == id }) return
        deletionFailed.value = false
        pendingDeletion.value = id
    }

    internal fun cancelCategoryDeletion() {
        if (deleting.value != true) pendingDeletion.value = null
    }

    internal fun confirmCategoryDeletion() {
        if (editing || deleting.value == true || status.value == SaveState.SAVING || status.value == SaveState.SAVED) return
        val category = categories.value?.find { it.id == pendingDeletion.value } ?: return
        deletionInProgress.value = true
        deletionFailed.value = false
        viewModelScope.launch {
            try {
                // Room cascades to this category's transactions in the same statement.
                withContext(Dispatchers.IO) { deleteCategory.execute(category) }
                if (categoryId.value == category.id) categoryId.value = 0
                categories.value = categories.value.orEmpty().filterNot { it.id == category.id }
                pendingDeletion.value = null
                reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                deletionFailed.value = true
            } finally {
                deletionInProgress.value = false
            }
        }
    }

    fun parsedAmount() = DecimalInput.parse(amount, currency, original?.sum)?.takeIf { it.signum() > 0 }

    fun save() {
        if (status.value == SaveState.SAVING || status.value == SaveState.SAVED || deleting.value == true) return
        if (originalStatus.value != OriginalState.READY) return
        val original = original
        val sum = parsedAmount() ?: return
        val selected = categories.value?.find { it.id == categoryId.value }
        val category = original?.financeCategoryId ?: selected?.id ?: return
        val day = requireNotNull(day.value)
        val result = selected?.takeUnless { editing }?.let { FinanceEntryResult(it.state, day, currency) }
        val sameDay = original != null && day == (original.calendarDay ?: LedgerDate.fromDate(original.date))
        val finance = Finance(
            id = original?.id ?: 0, sum = sum, info = comment, financeCategoryId = category, currency = currency,
            date = if (sameDay) requireNotNull(original).date else requireNotNull(LedgerDate.localDate(day)),
            calendarDay = if (sameDay) original?.calendarDay else day,
        )
        status.value = SaveState.SAVING
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (editing) updateFinance.execute(finance) else setFinance.execute(finance)
                    if (original == null || !sameDay || original.sum.compareTo(sum) != 0 ||
                        original.info.orEmpty() != finance.info.orEmpty()
                    ) {
                        interstitialActions.recordAction()
                        ratingPrompt.recordSave()
                    }
                }
                saved[SAVED_ENTRY] = result
                saved[SAVE_COMPLETED] = true
                status.value = SaveState.SAVED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                status.value = SaveState.ERROR
            }
        }
    }
}
