package com.breckneck.debtbook.finance.create_category

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceCategoryForm
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.debtbook.finance.util.matchingNames
import com.breckneck.debtbook.finance.util.nameKeys
import com.breckneck.debtbook.finance.util.preferActive
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.orbitmvi.orbit.ContainerHost
import org.orbitmvi.orbit.syntax.Syntax
import org.orbitmvi.orbit.viewmodel.container
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

data class CreateFinanceCategoryState(
    val categoryName: String = "",
    val selectedImage: Int? = null,
    val selectedColor: String? = null,
    val financeCategoryState: FinanceCategoryState = FinanceCategoryState.EXPENSE,
    val isNameErrorVisible: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val editing: Boolean = false,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val matches: List<FinanceCategory> = emptyList(),
) {
    companion object {
        fun initial() = CreateFinanceCategoryState()
    }
}

sealed class CreateFinanceCategorySideEffect {
    data class Completed(val id: Int) : CreateFinanceCategorySideEffect()
}

@HiltViewModel
class CreateFinanceCategoryViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val ratingPrompt: AppRatingPrompt,
    private val store: FinanceCategoryFormStore,
    @ApplicationContext private val context: Context,
) : ViewModel(), ContainerHost<CreateFinanceCategoryState, CreateFinanceCategorySideEffect> {

    private val submitting = AtomicBoolean(false)
    private val route = saved.toRoute<FinanceCategoryForm>()
    private val type = FinanceCategoryState.valueOf(route.categoryState)
    val editing = route.categoryId > 0
    private val localizer = GetFinanceCategoryNameInLocalLanguage()
    private var categories = emptyList<FinanceCategory>()

    private var originalAppearance: CategoryAppearance? = null
    private lateinit var suggestions: CategorySuggestions

    // Only explicit overrides belong in SavedStateHandle. Recompute automatic values
    // on restore and on save, even if the last name change has not rendered yet.
    private fun appearance(name: String): CategoryAppearance {
        val base = originalAppearance ?: suggestions.suggest(name)
        return CategoryAppearance(saved["image"] ?: base.image, saved["color"] ?: base.color)
    }

    override val container = container<CreateFinanceCategoryState, CreateFinanceCategorySideEffect>(
        CreateFinanceCategoryState(
            categoryName = saved["name"] ?: "", selectedImage = saved["image"], selectedColor = saved["color"],
            financeCategoryState = type, editing = editing, loading = true,
        )
    )

    init { loadCategory() }

    fun loadCategory() = intent {
        reduce { state.copy(loading = true, loadFailed = false) }
        try {
            categories = withContext(Dispatchers.IO) {
                store.list(type).also { suggestions = CategorySuggestions(it) }
            }
            val original = if (editing) {
                checkNotNull(categories.firstOrNull { it.id == route.categoryId && !it.archived })
            } else null
            originalAppearance = original?.let { CategoryAppearance(it.image, it.color) }
            reduce {
                val name = saved["name"] ?: original?.let(::label).orEmpty()
                val appearance = appearance(name)
                state.copy(
                    categoryName = name,
                    selectedImage = appearance.image,
                    selectedColor = appearance.color,
                    loading = false,
                    matches = findMatches(name),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(loading = false, loadFailed = true) }
        }
    }

    private fun label(category: FinanceCategory): String = localizer.execute(category, context)

    private fun draft(name: String, color: String = "", image: Int = 0): FinanceCategory {
        val original = categories.firstOrNull { it.id == route.categoryId }
        val trimmed = name.trim()
        return FinanceCategory(
            id = if (editing) route.categoryId else 0, state = type, color = color, image = image,
            name = if (original != null && trimmed == label(original)) original.name else trimmed,
            preset = original?.preset == true && trimmed == label(original),
        )
    }

    private fun findMatches(name: String): List<FinanceCategory> {
        val draft = draft(name)
        val original = categories.firstOrNull { it.id == draft.id }
        return if (original?.nameKeys(::label) == draft.nameKeys(::label)) emptyList()
        else categories.matchingNames(draft, ::label).preferActive()
    }

    fun onNameChange(value: String) {
        if (value.length > 60 || submitting.get()) return
        saved["name"] = value
        intent {
            reduce {
                val appearance = appearance(value)
                state.copy(
                    selectedImage = appearance.image,
                    selectedColor = appearance.color,
                    categoryName = value,
                    isNameErrorVisible = value.isBlank() && state.isNameErrorVisible,
                    matches = findMatches(value),
                    saveFailed = false,
                )
            }
        }
    }

    fun onImageSelected(image: Int) {
        if (submitting.get()) return
        saved["image"] = image
        intent { reduce { state.copy(selectedImage = image) } }
    }

    fun onColorSelected(color: String) {
        if (submitting.get()) return
        saved["color"] = color
        intent { reduce { state.copy(selectedColor = color) } }
    }

    fun onSaveClick() = intent {
        if (state.loading || state.loadFailed || submitting.get()) return@intent
        val name = saved["name"] ?: state.categoryName
        if (findMatches(name).isNotEmpty()) return@intent
        if (name.isBlank()) {
            reduce { state.copy(isNameErrorVisible = true) }
            return@intent
        }
        val appearance = appearance(name)
        val draft = draft(name, appearance.color, appearance.image)
        submit(recordCreation = !editing) { store.save(draft, ::label) }
    }

    fun onSelectMatch(category: FinanceCategory) = intent {
        if (editing || state.loading || state.loadFailed) return@intent
        val name = saved["name"] ?: state.categoryName
        if (category !in findMatches(name)) return@intent
        val draft = draft(name)
        submit { store.select(draft, category, ::label) }
    }

    private suspend fun Syntax<CreateFinanceCategoryState, CreateFinanceCategorySideEffect>.submit(
        recordCreation: Boolean = false,
        write: () -> FinanceCategoryFormStore.Result,
    ) {
        if (!submitting.compareAndSet(false, true)) return
        reduce { state.copy(saving = true, saveFailed = false) }
        try {
            when (val result = withContext(Dispatchers.IO) { write() }) {
                is FinanceCategoryFormStore.Result.Done -> {
                    if (recordCreation) ratingPrompt.recordSave()
                    postSideEffect(CreateFinanceCategorySideEffect.Completed(result.id))
                }
                is FinanceCategoryFormStore.Result.Changed -> {
                    categories = result.categories
                    suggestions = CategorySuggestions(categories)
                    submitting.set(false)
                    reduce {
                        val matches = findMatches(state.categoryName)
                        state.copy(saving = false, matches = matches, saveFailed = matches.isEmpty())
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            submitting.set(false)
            reduce { state.copy(saving = false, saveFailed = true) }
        }
    }
}
