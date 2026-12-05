package com.breckneck.debtbook.goal.main

sealed interface GoalsSideEffect {
    data object DepositSaved : GoalsSideEffect
    data object GoalReached : GoalsSideEffect
}
