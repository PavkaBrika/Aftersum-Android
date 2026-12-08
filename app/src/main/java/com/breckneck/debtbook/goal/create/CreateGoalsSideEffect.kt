package com.breckneck.debtbook.goal.create

sealed interface CreateGoalsSideEffect {
    data object NavigateBack : CreateGoalsSideEffect
    data object Updated : CreateGoalsSideEffect
    data class Created(val goalId: Int) : CreateGoalsSideEffect
    data object MissingGoal : CreateGoalsSideEffect
    data object LaunchImagePicker : CreateGoalsSideEffect
}
