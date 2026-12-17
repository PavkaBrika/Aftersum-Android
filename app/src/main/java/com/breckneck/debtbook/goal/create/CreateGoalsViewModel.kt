package com.breckneck.debtbook.goal.create

import java.math.BigDecimal

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.core.navigation.GoalForm
import com.breckneck.debtbook.goal.create.model.CreateGoalUi
import com.breckneck.debtbook.goal.create.model.SumError
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.debtbook.goal.create.mapper.toCreateGoalUi
import com.breckneck.debtbook.goal.create.mapper.toDomain
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyPolicy
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.usecase.Goal.GoalCurrencyPrecisionMismatch
import com.breckneck.deptbook.domain.usecase.Goal.SetGoal
import com.breckneck.deptbook.domain.usecase.Goal.UpdateGoal
import com.breckneck.deptbook.domain.usecase.GoalDeposit.GetGoalDepositsByGoalId
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.orbitmvi.orbit.ContainerHost
import org.orbitmvi.orbit.viewmodel.container
import java.io.File
import java.io.IOException
import java.util.Date
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

@HiltViewModel(assistedFactory = CreateGoalsViewModel.Factory::class)
class CreateGoalsViewModel @AssistedInject internal constructor(
    @ApplicationContext private val context: Context,
    private val setGoal: SetGoal,
    private val updateGoal: UpdateGoal,
    private val getDefaultCurrency: GetDefaultCurrency,
    private val savedStateHandle: SavedStateHandle,
    private val getGoals: GetAllGoals,
    private val getDeposits: GetGoalDepositsByGoalId,
    private val ratingPrompt: AppRatingPrompt,
    private val interstitialActions: InterstitialActionCounter,
    private val entryAnalytics: EntryAnalytics,
    @Assisted private val route: GoalForm,
    @Assisted private val entrySource: EntrySource,
) : ViewModel(), ContainerHost<CreateGoalsState, CreateGoalsSideEffect> {
    @AssistedFactory
    internal interface Factory {
        fun create(route: GoalForm, entrySource: EntrySource): CreateGoalsViewModel
    }


    internal var deadlineChoice: Int
        get() = savedStateHandle["deadlineChoice"] ?: 0
        set(value) { savedStateHandle["deadlineChoice"] = value }

    private val TAG = "CreateGoalsViewModel"

    private var originalGoal: Goal? = null
    private var savingsScale = 0

    override val container = container<CreateGoalsState, CreateGoalsSideEffect>(
        initialState = CreateGoalsState.initial(),
        onCreate = {
            val createdGoalId = if (route.goalId <= 0) savedStateHandle.get<Int>(CREATED_GOAL_ID) else null
            when {
                createdGoalId != null -> resumeCreatedGoal(createdGoalId)
                route.goalId > 0 -> initEditMode(route.goalId)
                else -> initCreateMode(getDefaultCurrency.execute())
            }
        }
    )

    init {
        Log.d(TAG, "Created")
    }

    override fun onCleared() {
        super.onCleared()
        releaseImageGrant(savedStateHandle["draftImage"])
        Log.d(TAG, "Cleared")
    }

    fun onAction(action: CreateGoalsAction) = when (action) {
        is CreateGoalsAction.NameChanged -> onNameChanged(action.value)
        is CreateGoalsAction.SumChanged -> onSumChanged(action.value)
        is CreateGoalsAction.SavedSumChanged -> onSavedSumChanged(action.value)
        is CreateGoalsAction.CurrencySelected -> onCurrencySelected(action.code)
        CreateGoalsAction.DateClick -> onDateClick()
        CreateGoalsAction.ClearDate -> intent {
            reduce { state.copy(goal = state.goal.copy(goalDate = null), dateInvalid = false) }
            persistDraft(state.goal)
        }
        CreateGoalsAction.DismissDatePicker -> onDismissDatePicker()
        is CreateGoalsAction.DateSelected -> onDateSelected(action.date)
        is CreateGoalsAction.ImagePicked -> onImagePicked(action.uri)
        CreateGoalsAction.DeleteImage -> onDeleteImage()
        CreateGoalsAction.PhotoCardClick -> onPhotoCardClick()
        CreateGoalsAction.SaveClick -> onSaveClick()
        CreateGoalsAction.BackClick -> onBackClick()
    }

    private fun initEditMode(id: Int) = intent {
        val goal = try {
            withContext(Dispatchers.IO) {
                val current = getGoals.execute().firstOrNull { it.id == id && it.archivedDay == null } ?: return@withContext null
                // A whole balance can still contain fractional deposits and withdrawals.
                savingsScale = maxOf(
                    current.savedSum.stripTrailingZeros().scale(),
                    current.openingAdjustment.stripTrailingZeros().scale(),
                    getDeposits.execute(id).maxOfOrNull { it.sum.stripTrailingZeros().scale() } ?: 0,
                )
                current
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            reduce { state.copy(loadFailed = true) }
            return@intent
        }
        if (goal == null) {
            postSideEffect(CreateGoalsSideEffect.MissingGoal)
            return@intent
        }

        originalGoal = goal
        reduce {
            state.withAmounts(restoreDraft(goal.toCreateGoalUi())).copy(
                isEditMode = true, isInitialized = true, loadFailed = false,
            )
        }
    }

    fun retry() = initEditMode(route.goalId)

    private fun resumeCreatedGoal(goalId: Int) = intent {
        reduce { state.copy(isSaving = true) }
        postSideEffect(CreateGoalsSideEffect.Created(goalId))
    }

    private fun initCreateMode(defaultCurrency: String) = intent {
        reduce {
            state.withAmounts(restoreDraft(state.goal.copy(currency = defaultCurrency))).copy(isInitialized = true)
        }
    }

    private fun restoreDraft(fallback: CreateGoalUi): CreateGoalUi {
        if (!savedStateHandle.contains("draftName")) return fallback
        return CreateGoalUi(
            name = savedStateHandle["draftName"] ?: "",
            sum = savedStateHandle["draftSum"] ?: "",
            savedSum = if (route.goalId > 0) "" else savedStateHandle["draftSavedSum"] ?: "",
            currency = savedStateHandle["draftCurrency"] ?: fallback.currency,
            goalDate = savedStateHandle.get<Long>("draftDate")?.let(::Date),
            imageUri = savedStateHandle["draftImage"],
            imagePath = savedStateHandle["draftImagePath"],
        )
    }

    private fun persistDraft(goal: CreateGoalUi) {
        savedStateHandle["draftName"] = goal.name
        savedStateHandle["draftSum"] = goal.sum
        if (route.goalId <= 0) savedStateHandle["draftSavedSum"] = goal.savedSum
        savedStateHandle["draftCurrency"] = goal.currency
        savedStateHandle["draftDate"] = goal.goalDate?.time
        savedStateHandle["draftImage"] = goal.imageUri
        savedStateHandle["draftImagePath"] = goal.imagePath
    }

    private fun onNameChanged(value: String) = intent {
        reduce { state.copy(goal = state.goal.copy(name = value.take(CreateGoalsFormValidation.MAX_NAME_LENGTH)), nameError = null) }
        persistDraft(state.goal)
    }

    private fun CreateGoalsState.withAmounts(draft: CreateGoalUi): CreateGoalsState {
        val scale = MoneyPolicy.scale(draft.currency)
        val error = when {
            originalGoal?.currency == draft.currency -> null
            DecimalInput.exceedsPrecision(draft.sum, draft.currency) -> SumError.TARGET_PRECISION
            savingsScale > scale || DecimalInput.exceedsPrecision(draft.savedSum, draft.currency) -> SumError.SAVINGS_PRECISION
            else -> null
        }
        return copy(goal = draft, sumError = error)
    }

    private fun onSumChanged(value: String) = intent {
        if (DecimalInput.isEditable(value, state.goal.currency, previous = state.goal.sum)) {
            reduce { state.withAmounts(state.goal.copy(sum = value)) }
        }
        persistDraft(state.goal)
    }

    private fun onSavedSumChanged(value: String) = intent {
        if (state.isEditMode) return@intent
        if (DecimalInput.isEditable(value, state.goal.currency, previous = state.goal.savedSum)) {
            reduce { state.withAmounts(state.goal.copy(savedSum = value)).copy(savedSumError = null) }
        }
        persistDraft(state.goal)
    }

    private fun onCurrencySelected(code: String) = intent {
        reduce { state.withAmounts(state.goal.copy(currency = code)).copy(savedSumError = null) }
        persistDraft(state.goal)
    }

    private fun onDateClick() = intent {
        reduce { state.copy(isDatePickerVisible = true) }
    }

    private fun onDismissDatePicker() = intent {
        reduce { state.copy(isDatePickerVisible = false) }
    }

    private fun onDateSelected(date: Date) = intent {
        reduce {
            state.copy(
                goal = state.goal.copy(goalDate = date),
                isDatePickerVisible = false,
                dateInvalid = false,
            )
        }
        persistDraft(state.goal)
    }

    private fun onImagePicked(uri: Uri) = intent {
        if (uri != state.goal.imageUri) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The provider may grant access for this session only.
            }
            releaseImageGrant(state.goal.imageUri)
        }
        reduce {
            state.copy(
                goal = state.goal.copy(
                    imageUri = uri,
                    imagePath = null,
                ),
                photoFailed = false,
            )
        }
        persistDraft(state.goal)
    }

    private fun onDeleteImage() = intent {
        releaseImageGrant(state.goal.imageUri)
        reduce {
            state.copy(
                goal = state.goal.copy(
                    imageUri = null,
                    imagePath = null,
                ),
                photoFailed = false,
            )
        }
        persistDraft(state.goal)
    }

    private fun releaseImageGrant(uri: Uri?) {
        if (uri == null) return
        try {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The provider did not persist a grant.
        }
    }

    private fun onPhotoCardClick() = intent {
        postSideEffect(CreateGoalsSideEffect.LaunchImagePicker)
    }

    private fun onSaveClick() = intent {
        if (!state.isInitialized || state.isSaving || state.hasPrecisionError) return@intent
        val goal = state.goal
        val name = goal.name.trim()
        val sumText = goal.sum.trim()
        val original = originalGoal

        val nameError = CreateGoalsFormValidation.validateName(name)
        val previousTarget = original?.takeIf { it.currency == goal.currency }?.sum
        val (target, parsedSumError) = CreateGoalsFormValidation.validateSum(sumText, goal.currency, previousTarget)
        val sumError = when {
            parsedSumError != null -> parsedSumError
            original != null && target != null && target.compareTo(original.sum) != 0 &&
                target <= original.savedSum -> SumError.BELOW_SAVINGS
            else -> null
        }
        val (saved, savedSumError) = if (original == null) {
            CreateGoalsFormValidation.validateSavedSum(goal.savedSum.trim(), target, goal.currency)
        } else original.savedSum to null

        val deadline = goal.goalDate?.let(LedgerDate::fromDate)
        val originalDeadline = original?.presentationGoalDate?.let(LedgerDate::fromDate)
        val dateInvalid = deadline != null && deadline != originalDeadline && deadline <= LedgerDate.today()
        if (nameError != null || sumError != null || savedSumError != null || dateInvalid) {
            reduce {
                state.copy(
                    nameError = nameError,
                    sumError = sumError,
                    savedSumError = savedSumError,
                    dateInvalid = dateInvalid,
                )
            }
            return@intent
        }

        reduce {
            state.copy(nameError = null, sumError = null, savedSumError = null,
                isSaving = true, saveFailed = false, photoFailed = false, dateInvalid = false)
        }
        try {
            val createdGoalId = withContext(Dispatchers.IO) {
                val newPhoto = goal.imageUri?.let(::savePhotoToInternalStorage)
                val savingGoal: Goal
                val insertedId = try {
                    savingGoal = goal.toDomain(
                        sum = checkNotNull(target),
                        savedSum = saved ?: BigDecimal.ZERO,
                        photoPath = newPhoto?.absolutePath ?: goal.imagePath,
                        originalGoal = original,
                    )
                    if (original == null) setGoal.execute(savingGoal) else {
                        updateGoal.execute(savingGoal)
                        null
                    }
                } catch (failure: Exception) {
                    newPhoto?.delete()
                    throw failure
                }
                if (insertedId != null) entryAnalytics.entrySaved(EntryType.GOAL, entrySource)
                if (original == null || original.name != savingGoal.name ||
                    original.sum.compareTo(savingGoal.sum) != 0 || original.currency != savingGoal.currency ||
                    originalDeadline != deadline || original.photoPath != savingGoal.photoPath
                ) {
                    try {
                        interstitialActions.recordAction()
                        ratingPrompt.recordSave()
                    } catch (failure: Exception) {
                        Log.w(TAG, "Could not record goal save", failure)
                    }
                }
                insertedId
            }
            // Keep the save guard until this screen is removed, including rapid repeated taps.
            if (createdGoalId != null) {
                savedStateHandle[CREATED_GOAL_ID] = createdGoalId
                postSideEffect(CreateGoalsSideEffect.Created(createdGoalId))
            } else {
                postSideEffect(CreateGoalsSideEffect.Updated)
            }
        } catch (cancelled: CancellationException) {
            reduce { state.copy(isSaving = false) }
            throw cancelled
        } catch (_: GoalCurrencyPrecisionMismatch) {
            reduce { state.copy(isSaving = false, sumError = SumError.SAVINGS_PRECISION) }
        } catch (_: GoalPhotoException) {
            reduce { state.copy(isSaving = false, photoFailed = true) }
        } catch (_: Exception) {
            reduce { state.copy(isSaving = false, saveFailed = true) }
        }
    }

    private fun onBackClick() = intent {
        if (!state.isSaving) postSideEffect(CreateGoalsSideEffect.NavigateBack)
    }

    private fun savePhotoToInternalStorage(uri: Uri): File {
        var photo: File? = null
        try {
            val destination = File.createTempFile("goal-photo-", ".img", context.filesDir)
            photo = destination
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Missing photo")
            input.use { source -> destination.outputStream().use { source.copyTo(it) } }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(destination.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
            return destination
        } catch (failure: Exception) {
            photo?.delete()
            throw GoalPhotoException(failure)
        }
    }

    private class GoalPhotoException(cause: Exception) : IOException(cause)

    private companion object {
        const val CREATED_GOAL_ID = "createdGoalId"
    }
}
