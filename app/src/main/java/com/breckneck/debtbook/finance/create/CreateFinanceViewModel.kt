package com.breckneck.debtbook.finance.create

import com.breckneck.debtbook.common.MoneyRegion
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.core.navigation.FinanceForm
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.Finance
import com.breckneck.deptbook.domain.repository.ExpenseLimitRepository
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.model.FinanceCategoryOption
import com.breckneck.deptbook.domain.usecase.Finance.GetFinanceByCategoryId
import com.breckneck.deptbook.domain.usecase.Finance.SetFinance
import com.breckneck.deptbook.domain.usecase.Finance.UpdateFinance
import com.breckneck.deptbook.domain.usecase.FinanceCategory.ManageFinanceCategories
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
import java.math.BigDecimal

internal data class FinanceEntryResult(
    val direction: FinanceCategoryState,
    val day: String,
    val currency: String,
    val otherCategory: OtherCategorySave? = null,
) : Serializable

internal data class OtherCategorySave(val label: String, val amount: BigDecimal) : Serializable

private const val SAVED_ENTRY = "saved_finance_entry"
private const val SAVE_COMPLETED = "finance_save_completed"

@HiltViewModel(assistedFactory = CreateFinanceViewModel.Factory::class)
class CreateFinanceViewModel @AssistedInject internal constructor(
    private val saved: SavedStateHandle,
    private val setFinance: SetFinance,
    private val getFinances: GetFinanceByCategoryId,
    private val updateFinance: UpdateFinance,
    private val manageCategories: ManageFinanceCategories,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val entryAnalytics: EntryAnalytics,
    private val duplicates: FinanceCategoryDuplicates,
    private val limits: ExpenseLimitRepository,
    @Assisted private val route: FinanceForm,
    @Assisted private val entrySource: EntrySource,
) : ViewModel() {
    @AssistedFactory
    internal interface Factory {
        fun create(route: FinanceForm, entrySource: EntrySource): CreateFinanceViewModel
    }

    private var original: Finance? = null
    internal val fromReminder = route.fromReminder
    val editing = route.financeId > 0
    private val repeating = route.repeatFromId > 0
    private val needsSource = editing || (repeating && !saved.contains("amount"))
    internal val originalAmount get() = original?.sum
    internal val originalCategoryId get() = original?.financeCategoryId
    internal val entryResult: FinanceEntryResult? get() = saved[SAVED_ENTRY]
    internal val canChangeCurrency = !editing && (repeating || route.categoryId <= 0)
    private val selectedCurrency = saved.getLiveData("draftCurrency", route.currency)
    internal val draftCurrency: LiveData<String> = selectedCurrency
    val currency get() = original?.currency ?: requireNotNull(selectedCurrency.value)
    val amount get() = saved.get<String>("amount") ?: original?.let { DecimalInput.format(it.sum, currency = currency, locale = MoneyRegion.locale) }.orEmpty()
    val comment get() = saved.get<String>("comment") ?: original?.info.orEmpty()
    val day = saved.getLiveData("draftDay", route.day)
    val direction = saved.getLiveData("draftDirection", FinanceCategoryState.valueOf(route.categoryState))
    val categoryId = saved.getLiveData("selectedCategory", route.categoryId.coerceAtLeast(0))

    enum class OriginalState { LOADING, READY, MISSING, FAILED }

    private val originalStatus = MutableLiveData(if (needsSource) OriginalState.LOADING else OriginalState.READY)
    val originalState: LiveData<OriginalState> = originalStatus
    private var originalLoad: Job? = null
    internal val categories = MutableLiveData<List<FinanceCategoryOption>>(emptyList())
    val loadFailed = MutableLiveData(false)
    private val pendingRemoval = saved.getLiveData<Int?>("pendingCategoryRemoval", null)
    internal val pendingCategoryRemoval: LiveData<Int?> = pendingRemoval
    private val changingCategory = MutableLiveData(false)
    internal val categoryChanging: LiveData<Boolean> = changingCategory
    private val categoryChangeError = MutableLiveData(false)
    internal val categoryChangeFailed: LiveData<Boolean> = categoryChangeError
    private var load: Job? = null

    enum class SaveState { IDLE, SAVING, SAVED, ERROR }
    private val status = MutableLiveData(
        if (saved.get<Boolean>(SAVE_COMPLETED) == true) SaveState.SAVED else SaveState.IDLE,
    )
    val saveState: LiveData<SaveState> = status
    private var saveHandled = false

    init {
        if (needsSource && status.value != SaveState.SAVED) loadOriginal()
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
                val sourceId = if (editing) route.financeId else route.repeatFromId
                val source = withContext(Dispatchers.IO) {
                    getFinances.execute(route.categoryId).firstOrNull { it.id == sourceId }
                }
                if (source == null) {
                    originalStatus.value = OriginalState.MISSING
                    return@launch
                }
                if (editing) {
                    original = source
                } else {
                    changeAmount(DecimalInput.format(source.sum, currency = currency, locale = MoneyRegion.locale))
                    changeComment(source.info.orEmpty())
                }
                originalStatus.value = OriginalState.READY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                originalStatus.value = OriginalState.FAILED
            }
        }
    }

    // The feed owns one reusable draft. A new selection must never reuse a previous save.
    private val quickVisible = saved.getLiveData("quickOpen", false)
    internal val quickOpen: LiveData<Boolean> = quickVisible

    internal fun closeQuickEntry() {
        quickVisible.value = false
    }

    internal fun startQuickEntry(category: FinanceCategory, currency: String) {
        if (quickOpen.value == true || category.archived) return
        saved.remove<FinanceEntryResult>(SAVED_ENTRY)
        saved[SAVE_COMPLETED] = false
        saveHandled = false
        status.value = SaveState.IDLE
        direction.value = category.state
        selectedCurrency.value = currency
        day.value = LedgerDate.today()
        categoryId.value = category.id
        changeAmount("")
        changeComment("")
        loadFailed.value = false
        categories.value = listOf(FinanceCategoryOption(category, hasTransactions = true))
        quickVisible.value = true
    }

    fun changeAmount(value: String) { saved["amount"] = value }
    fun changeComment(value: String) { saved["comment"] = value }

    internal fun changeCurrency(code: String) {
        if (canChangeCurrency && status.value != SaveState.SAVING && status.value != SaveState.SAVED) {
            selectedCurrency.value = code
        }
    }

    fun changeDirection(value: FinanceCategoryState) {
        if (editing || direction.value == value || changingCategory.value == true) return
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
                categories.value = withContext(Dispatchers.IO) {
                    val options = manageCategories.list(selected)
                    if (editing) options else duplicates.describe(options)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                loadFailed.value = true
            }
        }
    }

    internal fun requestCategoryRemoval(id: Int) {
        if (!canChangeCategory()) return
        if (categories.value.orEmpty().none { it.category.id == id && !it.category.archived }) return
        categoryChangeError.value = false
        pendingRemoval.value = id
    }

    internal fun cancelCategoryRemoval() {
        if (changingCategory.value == true) return
        pendingRemoval.value = null
        categoryChangeError.value = false
    }

    internal fun confirmCategoryRemoval() {
        val option = categories.value.orEmpty()
            .find { it.category.id == pendingRemoval.value && !it.category.archived } ?: return
        val change = if (option.hasTransactions) CategoryChange.ARCHIVE else CategoryChange.DELETE
        changeCategory(option.category.id, change)
    }

    internal fun restoreCategory(id: Int) {
        if (categories.value.orEmpty().none { it.category.id == id && it.category.archived }) return
        changeCategory(id, CategoryChange.RESTORE)
    }

    internal fun categoryLabel(category: FinanceCategory): String = duplicates.label(category)

    internal suspend fun categoryHistory(id: Int): List<Finance> = getFinances.execute(id)

    internal fun mergeCategories(source: FinanceCategoryOption, target: FinanceCategory) {
        if (!canChangeCategory() || source.category.state != direction.value) return
        load?.cancel()
        changingCategory.value = true
        categoryChangeError.value = false
        viewModelScope.launch {
            try {
                val merged = withContext(Dispatchers.IO) { duplicates.merge(source, target) }
                if (merged) {
                    if (categoryId.value == source.category.id) {
                        categoryId.value = target.id.takeUnless { target.archived } ?: 0
                    }
                    categories.value = categories.value.orEmpty().filterNot { it.category.id == source.category.id }
                } else {
                    categoryChangeError.value = true
                }
                reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                categoryChangeError.value = true
                reload()
            } finally {
                changingCategory.value = false
            }
        }
    }

    internal fun clearCategoryChangeError() { categoryChangeError.value = false }

    private enum class CategoryChange { ARCHIVE, DELETE, RESTORE }

    private fun canChangeCategory(): Boolean =
        !editing && changingCategory.value != true && status.value != SaveState.SAVING && status.value != SaveState.SAVED

    private fun changeCategory(id: Int, change: CategoryChange) {
        if (!canChangeCategory()) return
        changingCategory.value = true
        categoryChangeError.value = false
        viewModelScope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    when (change) {
                        CategoryChange.ARCHIVE -> manageCategories.archive(id)
                        CategoryChange.DELETE -> manageCategories.deleteEmpty(id)
                        CategoryChange.RESTORE -> manageCategories.restore(id)
                    }
                }
                pendingRemoval.value = null
                if (changed) {
                    if (change != CategoryChange.RESTORE && categoryId.value == id) categoryId.value = 0
                    categories.value = categories.value.orEmpty().mapNotNull { option ->
                        if (option.category.id != id) option else when (change) {
                            CategoryChange.ARCHIVE -> option.copy(category = option.category.copy(archived = true))
                            CategoryChange.DELETE -> null
                            CategoryChange.RESTORE -> option.copy(category = option.category.copy(archived = false))
                        }
                    }
                } else {
                    categoryChangeError.value = true
                }
                reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                categoryChangeError.value = true
            } finally {
                changingCategory.value = false
            }
        }
    }

    internal suspend fun limitProgress(categoryId: Int, code: String, day: String) = withContext(Dispatchers.IO) {
        limits.progress(categoryId, code, day, route.financeId.takeIf { editing })
    }

    fun parsedAmount() = DecimalInput.parse(amount, currency, original?.sum, locale = MoneyRegion.locale)?.takeIf { it.signum() > 0 }

    internal val savedForNextDraft: BigDecimal? get() = saved["savedForNextDraft"]
    internal val draftNumber = saved.getLiveData("draftNumber", 0)

    internal fun startNextDraft() {
        check(savedForNextDraft != null && saveHandled)
        changeAmount("")
        changeComment("")
        categoryId.value = 0
        saved[SAVE_COMPLETED] = false
        saved.remove<BigDecimal>("savedForNextDraft")
        saveHandled = false
        draftNumber.value = requireNotNull(draftNumber.value) + 1
        status.value = SaveState.IDLE
        reload()
    }

    internal val canSubmit: Boolean
        get() = status.value != SaveState.SAVING && status.value != SaveState.SAVED &&
            changingCategory.value != true && originalStatus.value == OriginalState.READY

    fun save(addAnother: Boolean = false) {
        if (!canSubmit) return
        val original = original
        val sum = parsedAmount() ?: return
        val selectedId = requireNotNull(categoryId.value)
        val selected = categories.value.orEmpty().find {
            it.category.id == selectedId && !it.category.archived && it.category.state == direction.value
        }?.category
        if (selectedId != originalCategoryId && selected == null) return
        val day = requireNotNull(day.value)
        val result = selected?.takeUnless { editing }?.let { category ->
            val otherCategory = if (!addAnother && route.categoryId > 0 && selectedId != route.categoryId) {
                OtherCategorySave(categoryLabel(category), sum)
            } else null
            FinanceEntryResult(category.state, day, currency, otherCategory)
        }
        val sameDay = original != null && day == (original.calendarDay ?: LedgerDate.fromDate(original.date))
        val finance = Finance(
            id = original?.id ?: 0, sum = sum, info = comment, financeCategoryId = selectedId, currency = currency,
            date = if (sameDay) requireNotNull(original).date else requireNotNull(LedgerDate.localDate(day)),
            calendarDay = if (sameDay) original?.calendarDay else day,
        )
        val action = when {
            quickOpen.value == true -> EntryAction.SAVE
            addAnother -> EntryAction.SAVE_ANOTHER
            else -> null
        }
        status.value = SaveState.SAVING
        val fromShortcut = route.fromShortcut && draftNumber.value == 0
        if (action == EntryAction.SAVE) entryAnalytics.actionPressed(action)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (editing) updateFinance.execute(finance) else setFinance.execute(finance)
                    if (result != null) {
                        val type = when (result.direction) {
                            FinanceCategoryState.EXPENSE -> EntryType.EXPENSE
                            FinanceCategoryState.INCOME -> EntryType.INCOME
                        }
                        entryAnalytics.entrySaved(type, entrySource, action, fromShortcut)
                    }
                    if (original == null || selectedId != original.financeCategoryId || !sameDay ||
                        original.sum.compareTo(sum) != 0 ||
                        original.info.orEmpty() != finance.info.orEmpty()
                    ) {
                        interstitialActions.recordAction()
                        ratingPrompt.recordSave()
                    }
                }
                saved[SAVED_ENTRY] = result
                saved["savedForNextDraft"] = sum.takeIf { addAnother && !editing }
                saved[SAVE_COMPLETED] = true
                status.value = SaveState.SAVED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (selectedId != originalCategoryId) reload()
                status.value = SaveState.ERROR
            }
        }
    }
}
