package database

/** Coordinates ledger replacement with local reminder delivery. No Android scheduler in Room. */
object ReminderRestoreHook {
    val datasetLock = Any()
    @Volatile var afterRestore: (() -> Unit)? = null
    @Volatile var afterHabitRestore: (() -> Unit)? = null
    @Volatile var goalEnded: ((Int) -> Unit)? = null
}
