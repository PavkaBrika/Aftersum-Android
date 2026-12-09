package com.breckneck.debtbook.goal.main

import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.usecase.Goal.DeleteGoal
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.deptbook.domain.usecase.GoalDeposit.SetGoalDeposit
import com.breckneck.deptbook.domain.util.ListState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.math.BigDecimal
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class GoalsViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun loadFailureCanBeRetried() = runBlocking {
        val read = mock<GetAllGoals>()
        whenever(read.execute()).thenThrow(IllegalStateException("Read failed")).thenReturn(emptyList())
        val vm = GoalsViewModel(read, mock<DeleteGoal>(), mock(), mock(), mock<SetGoalDeposit>(), mock())
        val states = vm.container.stateFlow
        assertEquals(ListState.LOADING, states.value.listState)
        withTimeout(5000) { states.first { it.loadFailed } }
        vm.onAction(GoalsAction.Retry)
        withTimeout(5000) { states.first { !it.loadFailed && it.listState == ListState.EMPTY } }
        Unit
    }

    @Test fun refreshKeepsEmptyStateUntilNewGoalsAreLoaded() = runBlocking {
        val read = mock<GetAllGoals>()
        val refreshStarted = CompletableDeferred<Unit>()
        val finishRefresh = CountDownLatch(1)
        val newGoal = Goal(
            id = 42,
            name = "Trip",
            sum = BigDecimal.TEN,
            savedSum = BigDecimal.ZERO,
            currency = "RUB",
            photoPath = null,
            creationDate = Date(0),
            goalDate = null,
        )
        whenever(read.execute()).thenReturn(emptyList()).thenAnswer {
            refreshStarted.complete(Unit)
            check(finishRefresh.await(5, TimeUnit.SECONDS))
            listOf(newGoal)
        }
        val vm = GoalsViewModel(read, mock<DeleteGoal>(), mock(), mock(), mock<SetGoalDeposit>(), mock())
        val states = vm.container.stateFlow
        withTimeout(5000) { states.first { it.listState == ListState.EMPTY } }

        try {
            vm.onAction(GoalsAction.RefreshAfterNavigation(null))
            withTimeout(5000) { refreshStarted.await() }
            assertEquals(ListState.EMPTY, states.value.listState)
        } finally {
            finishRefresh.countDown()
        }

        val refreshed = withTimeout(5000) { states.first { it.listState == ListState.RECEIVED } }
        assertEquals(newGoal.id, refreshed.goalList.single().goalId)
    }
}
