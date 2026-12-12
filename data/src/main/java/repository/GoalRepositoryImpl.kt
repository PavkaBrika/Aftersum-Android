package repository

import com.breckneck.deptbook.data.storage.GoalStorage
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.repository.GoalRepository
import entity.GoalData
import entity.toEntity

class GoalRepositoryImpl(private val goalStorage: GoalStorage) : GoalRepository {
    override fun getAllGoals() = goalStorage.getAllGoals().map(GoalData::toDomain)

    override fun setGoal(goal: Goal): Int = goalStorage.setGoal(goal.toEntity())

    override fun updateGoal(goal: Goal) = goalStorage.updateGoal(goal.toEntity())

    override fun deleteGoal(goal: Goal) = goalStorage.deleteGoal(goal.toEntity())

    override fun replaceAllGoals(goalList: List<Goal>) = goalStorage.replaceAllGoals(goalList.map(Goal::toEntity))
}
