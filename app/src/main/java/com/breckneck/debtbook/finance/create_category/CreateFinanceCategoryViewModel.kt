package com.breckneck.debtbook.finance.create_category

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import com.breckneck.debtbook.core.navigation.FinanceCategoryForm
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import androidx.lifecycle.ViewModel
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.debtbook.finance.util.GetFinanceCategoryNameInLocalLanguage
import com.breckneck.deptbook.domain.usecase.FinanceCategory.ManageFinanceCategories
import dagger.hilt.android.qualifiers.ApplicationContext
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.usecase.FinanceCategory.SetFinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.orbitmvi.orbit.ContainerHost
import org.orbitmvi.orbit.viewmodel.container
import javax.inject.Inject

data class CreateFinanceCategoryState(
    val categoryName: String,
    val selectedImage: Int?,
    val selectedColor: String?,
    val financeCategoryState: FinanceCategoryState,
    val isNameErrorVisible: Boolean,
    val isImageErrorVisible: Boolean,
    val isColorErrorVisible: Boolean,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val editing: Boolean = false,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
) {
    companion object {
        fun initial() = CreateFinanceCategoryState(
            categoryName = "",
            selectedImage = null,
            selectedColor = null,
            financeCategoryState = FinanceCategoryState.EXPENSE,
            isNameErrorVisible = false,
            isImageErrorVisible = false,
            isColorErrorVisible = false,
        )
    }
}

sealed class CreateFinanceCategorySideEffect {
    data class CategorySaved(val id: Int) : CreateFinanceCategorySideEffect()
}

@HiltViewModel
class CreateFinanceCategoryViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val ratingPrompt: AppRatingPrompt,
    private val setFinanceCategory: SetFinanceCategory,
    private val manageCategories: ManageFinanceCategories,
    @ApplicationContext private val context: Context,
) : ViewModel(), ContainerHost<CreateFinanceCategoryState, CreateFinanceCategorySideEffect> {

    private val submitting = AtomicBoolean(false)
    private val route = saved.toRoute<FinanceCategoryForm>()
    val editing = route.categoryId > 0

    override val container = container<CreateFinanceCategoryState, CreateFinanceCategorySideEffect>(
        CreateFinanceCategoryState.initial().copy(
            categoryName = saved["name"] ?: "", selectedImage = saved["image"], selectedColor = saved["color"],
            financeCategoryState = FinanceCategoryState.valueOf(route.categoryState),
            editing = editing, loading = editing,
        )
    )


    init { if (editing) loadCategory() }

    fun loadCategory() = intent {
        reduce { state.copy(loading = true, loadFailed = false) }
        try {
            val category = withContext(Dispatchers.IO) {
                manageCategories.list(state.financeCategoryState)
                    .firstOrNull { it.category.id == route.categoryId && !it.category.archived }?.category
            } ?: error("Category is unavailable")
            val displayedName = GetFinanceCategoryNameInLocalLanguage().execute(category.name, category.state, context)
            if (!saved.contains("originalName")) saved["originalName"] = category.name
            if (!saved.contains("name")) saved["displayedName"] = displayedName
            reduce {
                state.copy(
                    categoryName = saved["name"] ?: displayedName,
                    selectedImage = saved["image"] ?: category.image,
                    selectedColor = saved["color"] ?: category.color,
                    loading = false,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(loading = false, loadFailed = true) }
        }
    }

    fun onNameChange(value: String) {
        if (value.length > 60) return
        saved["name"] = value
        intent {
            reduce {
                state.copy(
                    categoryName = value,
                    isNameErrorVisible = if (value.trim().isNotEmpty()) false else state.isNameErrorVisible,
                )
            }
        }
    }

    fun onImageSelected(image: Int) {
        saved["image"] = image
        intent { reduce { state.copy(selectedImage = image, isImageErrorVisible = false) } }
    }

    fun onColorSelected(color: String) {
        saved["color"] = color
        intent { reduce { state.copy(selectedColor = color, isColorErrorVisible = false) } }
    }

    fun onSaveClick() = intent {
        val draft = state.copy(
            categoryName = saved["name"] ?: state.categoryName,
            selectedImage = saved["image"] ?: state.selectedImage,
            selectedColor = saved["color"] ?: state.selectedColor,
        )
        val nameInvalid = draft.categoryName.trim().isEmpty()
        val imageInvalid = draft.selectedImage == null
        val colorInvalid = draft.selectedColor == null

        if (nameInvalid || imageInvalid || colorInvalid) {
            reduce {
                state.copy(
                    isNameErrorVisible = nameInvalid,
                    isImageErrorVisible = imageInvalid,
                    isColorErrorVisible = colorInvalid
                )
            }
            return@intent
        }

        if (!submitting.compareAndSet(false, true)) return@intent
        reduce { state.copy(saving = true, saveFailed = false) }
        try {
            val id = withContext(Dispatchers.IO) {
                if (editing) {
                    val name = draft.categoryName.trim().let {
                        if (it == saved.get<String>("displayedName")) saved.get<String>("originalName") ?: it else it
                    }
                    check(manageCategories.update(route.categoryId, name, draft.selectedColor!!, draft.selectedImage!!))
                    route.categoryId.toLong()
                } else setFinanceCategory.execute(
                    financeCategory = FinanceCategory(
                        name = draft.categoryName.trim(),
                        color = draft.selectedColor!!,
                        state = draft.financeCategoryState,
                        image = draft.selectedImage!!
                    )
                )
            }
            if (!editing) ratingPrompt.recordSave()
            postSideEffect(CreateFinanceCategorySideEffect.CategorySaved(id.toInt()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            submitting.set(false)
            reduce { state.copy(saving = false, saveFailed = true) }
        }
    }
}
