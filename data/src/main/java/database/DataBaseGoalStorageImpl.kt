package database

import android.content.Context
import androidx.room.Room
import com.breckneck.deptbook.data.storage.GoalStorage
import entity.GoalData
import util.DATA_BASE_NAME

class DataBaseGoalStorageImpl(context: Context): GoalStorage {

    private val db = AppDataBase(context = context)

    override fun getAllGoals(): List<GoalData> {
        return db.appDao().getAllGoals()
    }

    override fun setGoal(goalData: GoalData): Int = db.appDao().createGoal(goalData)

    override fun updateGoal(goalData: GoalData) {
        synchronized(ReminderRestoreHook.datasetLock) {
            if (db.appDao().updateGoalDetails(goalData)) ReminderRestoreHook.goalEnded?.invoke(goalData.id)
        }
    }

    override fun deleteGoal(goalData: GoalData) {
        synchronized(ReminderRestoreHook.datasetLock) {
            db.appDao().deleteGoal(goalData = goalData)
            ReminderRestoreHook.goalEnded?.invoke(goalData.id)
        }
    }

    override fun replaceAllGoals(goalList: List<GoalData>) {
        db.appDao().deleteAllGoals()
        db.appDao().insertAllGoals(goalList = goalList)
    }
}
