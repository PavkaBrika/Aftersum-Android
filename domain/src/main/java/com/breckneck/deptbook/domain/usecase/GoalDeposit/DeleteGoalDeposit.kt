package com.breckneck.deptbook.domain.usecase.GoalDeposit

import com.breckneck.deptbook.domain.model.DepositRemoval
import com.breckneck.deptbook.domain.repository.GoalDepositRepository

class DeleteGoalDeposit(private val repository: GoalDepositRepository) {
    fun execute(removal: DepositRemoval) = repository.deleteGoalDeposit(removal)
}
