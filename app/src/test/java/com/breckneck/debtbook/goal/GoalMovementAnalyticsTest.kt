package com.breckneck.debtbook.goal

import com.breckneck.debtbook.app.GoalMovementKind
import com.breckneck.debtbook.app.SavedOperationAnalytics
import com.breckneck.debtbook.goal.main.GoalAdjustment
import com.breckneck.debtbook.goal.main.GoalSheetPhase
import com.breckneck.debtbook.goal.main.GoalsAction
import com.breckneck.debtbook.goal.main.GoalsViewModel
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.usecase.Goal.GetAllGoals
import com.breckneck.deptbook.domain.usecase.GoalDeposit.SetGoalDeposit
import com.breckneck.deptbook.domain.util.ListState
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class GoalMovementAnalyticsTest {
    private val goal = Goal(
        id = 42,
        name = "Trip",
        sum = 100.toBigDecimal(),
        savedSum = 10.toBigDecimal(),
        currency = "RUB",
        photoPath = null,
        creationDate = Date(0),
        goalDate = null,
    )
    private val read: GetAllGoals = mock()
    private val write: SetGoalDeposit = mock()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, String>?>>()
    private val analytics = SavedOperationAnalytics(enabled = true) { name, parameters ->
        events.add(name to parameters)
    }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        whenever(read.execute()).thenReturn(listOf(goal))
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun listDepositReportsOnceAfterSaveEvenIfSdkThrows() = runBlocking {
        val failingAnalytics = SavedOperationAnalytics(enabled = true) { name, parameters ->
            events.add(name to parameters)
            error("SDK unavailable")
        }
        doThrow(IllegalStateException("Write failed")).doNothing().whenever(write).execute(any())
        val model = GoalsViewModel(read, mock(), mock(), mock(), write, failingAnalytics)
        val states = model.container.stateFlow
        withTimeout(5_000) {
            states.first { it.listState == ListState.RECEIVED }
            model.onAction(GoalsAction.ShowAddDepositPopup(goal.id)).join()
            model.onAction(GoalsAction.AddGoalDeposit).join()
            assertEquals(GoalAdjustment.Error.INVALID_AMOUNT, states.value.adjustment?.error)
            assertTrue(events.isEmpty())

            model.onAction(GoalsAction.UpdateDepositSum("5")).join()
            model.onAction(GoalsAction.AddGoalDeposit).join()
            assertEquals(GoalAdjustment.Error.SAVE_FAILED, states.value.adjustment?.error)
            assertTrue(events.isEmpty())

            val save = model.onAction(GoalsAction.AddGoalDeposit)
            model.onAction(GoalsAction.AddGoalDeposit).join()
            save.join()
            assertEquals(GoalSheetPhase.SAVED, states.value.adjustment?.phase)
            assertEquals(listOf("goal_movement_saved" to mapOf("kind" to "deposit")), events)
        }
    }

    @Test fun withdrawalHasOnlyTheKindParameter() {
        analytics.goalMovementSaved(GoalMovementKind.WITHDRAWAL)
        assertEquals(listOf("goal_movement_saved" to mapOf("kind" to "withdrawal")), events)
    }

    @Test fun disabledAnalyticsDoesNotReportSavedOperations() {
        val disabledAnalytics = SavedOperationAnalytics(enabled = false) { name, parameters ->
            events.add(name to parameters)
        }
        disabledAnalytics.goalMovementSaved(GoalMovementKind.DEPOSIT)
        disabledAnalytics.debtRepaymentSaved()
        assertTrue(events.isEmpty())
    }
}
