package com.breckneck.debtbook.goal.create

sealed interface CreateGoalsSideEffect {
    data class NavigateBack(val saved: Boolean = false) : CreateGoalsSideEffect
    data object MissingGoal : CreateGoalsSideEffect
    data object LaunchImagePicker : CreateGoalsSideEffect
}
