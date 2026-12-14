package com.breckneck.debtbook.goal.create

import android.content.ContentResolver
import android.content.Context
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.SavedStateHandle
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.core.navigation.GoalForm
import com.breckneck.debtbook.goal.create.model.CreateGoalUi
import com.breckneck.debtbook.goal.create.model.NameError
import com.breckneck.debtbook.goal.create.model.SumError
import com.breckneck.debtbook.core.InterstitialActionCounter
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.model.GoalDeposit
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.deptbook.domain.usecase.Goal.SetGoal
import com.breckneck.deptbook.domain.usecase.Goal.UpdateGoal
import com.breckneck.deptbook.domain.usecase.GoalDeposit.GetGoalDepositsByGoalId
import com.breckneck.deptbook.domain.usecase.Settings.GetDefaultCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.verify
import org.mockito.kotlin.times
import org.orbitmvi.orbit.test.TestSettings
import org.orbitmvi.orbit.test.test
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class CreateGoalsViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private val entryAnalytics = EntryAnalytics(enabled = true) { name, parameters -> events.add(name to parameters) }

    private fun mockContext(): Context {
        val context = mock(Context::class.java)
        `when`(context.contentResolver).thenReturn(mock(ContentResolver::class.java))
        return context
    }

    private fun baseReadyState(): CreateGoalsState =
        CreateGoalsState.initial().copy(
            isInitialized = true,
            goal = CreateGoalUi(
                name = "Trip",
                sum = "100",
                savedSum = "10",
                currency = "$",
            ),
        )

    private fun viewModel(
        setGoal: SetGoal = mock(SetGoal::class.java),
        updateGoal: UpdateGoal = mock(UpdateGoal::class.java),
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
        goal: Goal? = null,
        deposits: List<GoalDeposit> = emptyList(),
        source: EntrySource = EntrySource.MAIN,
    ): CreateGoalsViewModel {
        val getDefaultCurrency = mock(GetDefaultCurrency::class.java)
        `when`(getDefaultCurrency.execute()).thenReturn("$")
        val getGoals = mock(GetAllGoals::class.java)
        `when`(getGoals.execute()).thenReturn(listOfNotNull(goal))
        val getDeposits = mock(GetGoalDepositsByGoalId::class.java)
        if (goal != null) `when`(getDeposits.execute(goal.id)).thenReturn(deposits)
        return CreateGoalsViewModel(
            mockContext(),
            setGoal,
            updateGoal,
            getDefaultCurrency,
            savedStateHandle,
            getGoals,
            getDeposits,
            mock(AppRatingPrompt::class.java),
            mock(InterstitialActionCounter::class.java),
            entryAnalytics,
            GoalForm(goalId = goal?.id ?: 0),
            source,
        )
    }

    @Test
    fun `changing currency rejects fractional target and allows retry in dollars`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val existing = Goal(
                id = 7, name = "Trip", sum = "10.49".toBigDecimal(), savedSum = "1".toBigDecimal(),
                currency = "USD", photoPath = null, creationDate = Date(1000), goalDate = null,
            )
            val updateGoal = mock(UpdateGoal::class.java)
            val vm = viewModel(updateGoal = updateGoal, goal = existing)
            withTimeout(5000) { vm.container.stateFlow.first { it.isInitialized } }
            vm.onAction(CreateGoalsAction.CurrencySelected("JPY")).join()
            assertEquals(SumError.TARGET_PRECISION, vm.container.stateFlow.value.sumError)
            vm.onAction(CreateGoalsAction.SaveClick).join()
            verify(updateGoal, times(0)).execute(any())

            vm.onAction(CreateGoalsAction.CurrencySelected("USD")).join()
            assertEquals(null, vm.container.stateFlow.value.sumError)
            vm.onAction(CreateGoalsAction.SaveClick).join()
            verify(updateGoal).execute(existing)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `restored currency checks fractional history even with a whole balance`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val goal = Goal(
                id = 7, name = "Trip", sum = "10".toBigDecimal(), savedSum = "1".toBigDecimal(),
                currency = "USD", photoPath = null, creationDate = Date(1000), goalDate = null,
                openingAdjustment = "0".toBigDecimal(),
            )
            val vm = viewModel(
                goal = goal,
                deposits = listOf("0.49", "0.51").map { GoalDeposit(sum = it.toBigDecimal(), date = Date(), goalId = 7) },
                savedStateHandle = SavedStateHandle(mapOf(
                    "draftName" to "Trip", "draftSum" to "10", "draftCurrency" to "JPY",
                )),
            )
            val state = withTimeout(5000) { vm.container.stateFlow.first { it.isInitialized } }
            assertEquals(SumError.SAVINGS_PRECISION, state.sumError)
            vm.onAction(CreateGoalsAction.SumChanged("20")).join()
            assertEquals(SumError.SAVINGS_PRECISION, vm.container.stateFlow.value.sumError)
            vm.onAction(CreateGoalsAction.CurrencySelected("EUR")).join()
            assertEquals(null, vm.container.stateFlow.value.sumError)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `edit ignores saved amount from restored draft and actions`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val existing = Goal(
                id = 7, name = "Trip", sum = "500".toBigDecimal(), savedSum = "160".toBigDecimal(),
                currency = "USD", photoPath = null, creationDate = Date(1000), goalDate = null,
                openingAdjustment = "80.25".toBigDecimal(),
            )
            val draft = SavedStateHandle(mapOf(
                "draftName" to "Renamed trip",
                "draftSum" to "500",
                "draftSavedSum" to "999",
            ))
            val updateGoal = mock(UpdateGoal::class.java)
            val vm = viewModel(updateGoal = updateGoal, savedStateHandle = draft, goal = existing)
            val initialized = withTimeout(5000) { vm.container.stateFlow.first { it.isInitialized } }
            assertEquals("", initialized.goal.savedSum)
            vm.onAction(CreateGoalsAction.SavedSumChanged("1")).join()
            assertEquals("", vm.container.stateFlow.value.goal.savedSum)
            vm.onAction(CreateGoalsAction.SaveClick).join()
            val update = argumentCaptor<Goal>()
            verify(updateGoal).execute(update.capture())
            assertEquals("Renamed trip", update.firstValue.name)
            assertEquals(existing.savedSum, update.firstValue.savedSum)
            assertEquals(existing.openingAdjustment, update.firstValue.openingAdjustment)
            assertTrue(events.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `SaveClick with invalid name sets nameError and does not navigate`() = runTest {
        val scope = this
        val setGoal = mock(SetGoal::class.java)
        val vm = viewModel(setGoal = setGoal)
        val state = baseReadyState().copy(goal = baseReadyState().goal.copy(name = "  "))
        vm.test(
            scope,
            initialState = state,
            settings = TestSettings(autoCheckInitialState = false),
        ) {
            scope.advanceUntilIdle()
            expectState(containerHost.container.stateFlow.value)
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            expectState {
                copy(
                    nameError = NameError.EMPTY,
                    sumError = null,
                    savedSumError = null,
                )
            }
        }
    }

    @Test
    fun `valid save returns the inserted goal ID and ignores repeated taps`() = runTest {
        val scope = this
        val setGoal = mock(SetGoal::class.java)
        `when`(setGoal.execute(any())).thenReturn(37)
        val vm = viewModel(setGoal = setGoal, source = EntrySource.ONBOARDING)
        vm.test(
            scope,
            initialState = baseReadyState(),
            settings = TestSettings(autoCheckInitialState = false),
        ) {
            scope.advanceUntilIdle()
            expectState(containerHost.container.stateFlow.value)
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            expectState { copy(isSaving = true) }
            expectSideEffect(CreateGoalsSideEffect.Created(37))
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            verify(setGoal, times(1)).execute(any())
            assertEquals(listOf("entry_saved" to mapOf("type" to "goal", "source" to "onboarding")), events)
        }
    }

    @Test
    fun `SaveClick when SetGoal throws does not navigate`() = runTest {
        val scope = this
        val setGoal = mock(SetGoal::class.java)
        doThrow(RuntimeException("db")).`when`(setGoal).execute(any())
        val vm = viewModel(setGoal = setGoal)
        vm.test(
            scope,
            initialState = baseReadyState(),
            settings = TestSettings(autoCheckInitialState = false),
        ) {
            scope.advanceUntilIdle()
            expectState(containerHost.container.stateFlow.value)
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            expectState { copy(isSaving = true) }
            expectState { copy(isSaving = false, saveFailed = true) }
            assertTrue(events.isEmpty())
            doReturn(61).`when`(setGoal).execute(any())
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            expectState { copy(isSaving = true, saveFailed = false) }
            expectSideEffect(CreateGoalsSideEffect.Created(61))
            verify(setGoal, times(2)).execute(any())
            assertEquals(listOf("entry_saved" to mapOf("type" to "goal", "source" to "main")), events)
        }
    }

    @Test
    fun `restored creation result is delivered without another insert`() = runBlocking<Unit> {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val setGoal = mock(SetGoal::class.java)
            val vm = viewModel(setGoal = setGoal, savedStateHandle = SavedStateHandle(mapOf("createdGoalId" to 37)))
            val result = withTimeout(5_000) { vm.container.sideEffectFlow.first() }
            assertEquals(CreateGoalsSideEffect.Created(37), result)
            vm.onAction(CreateGoalsAction.SaveClick).join()
            verify(setGoal, times(0)).execute(any())
            assertTrue(events.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `SaveClick with zero sum sets ZERO error`() = runTest {
        val scope = this
        val vm = viewModel()
        val state = baseReadyState().copy(
            goal = baseReadyState().goal.copy(sum = "0", savedSum = ""),
        )
        vm.test(
            scope,
            initialState = state,
            settings = TestSettings(autoCheckInitialState = false),
        ) {
            scope.advanceUntilIdle()
            expectState(containerHost.container.stateFlow.value)
            vm.onAction(CreateGoalsAction.SaveClick)
            scope.advanceUntilIdle()
            expectState {
                copy(
                    nameError = null,
                    sumError = SumError.ZERO,
                    savedSumError = null,
                )
            }
        }
    }
}
