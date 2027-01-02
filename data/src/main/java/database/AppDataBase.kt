package database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import entity.BankAccountData
import entity.BankBatchData
import entity.BankEntryData
import entity.BankEpoch
import entity.BudgetFinance
import entity.Debt
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import entity.GoalData
import entity.GoalDepositData
import entity.Human
import entity.JournalEntryData
import util.DATA_BASE_NAME


@Database(
    entities = [Human::class, Debt::class, FinanceData::class, FinanceCategoryData::class, GoalData::class, GoalDepositData::class, JournalEntryData::class,
        ExpenseLimitData::class, BankAccountData::class, BankBatchData::class, BankEntryData::class, BankEpoch::class],
    views = [BudgetFinance::class],
    version = 27
)
@TypeConverters(Converters::class)
abstract class AppDataBase : RoomDatabase() {

    abstract fun appDao(): AppDao
    abstract fun bankDao(): BankDao

    companion object {
        @Volatile
        private var instance: AppDataBase? = null
        private val LOCK = Any()

        operator fun invoke(context: Context) = instance ?: synchronized(LOCK) {
            instance ?: createDatabase(context).also { instance = it }
        }

        operator fun invoke(
            context: Context,
            callback: Callback,
            vararg migrations: Migration
        ) = instance ?: synchronized(LOCK) {
            instance ?: createDatabaseWithMigration(
                context,
                callback,
                *migrations
            ).also { instance = it }
        }

        private fun createDatabase(context: Context) =
            Room.databaseBuilder(context.applicationContext, AppDataBase::class.java, DATA_BASE_NAME)
                .addMigrations(*DatabaseMigrations.forCurrency(context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).getString("finance_currency", "USD") ?: "USD"))
                .addCallback(object : Callback() {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        DatabaseMigrations.insertInitialFinanceCategoryData(db)
                        DatabaseMigrations.addExpensePresets(db)
                    }
                }).build()

        private fun createDatabaseWithMigration(
            context: Context,
            roomDatabaseCallback: Callback,
            vararg migrations: Migration
        ) =
            Room.databaseBuilder(context, AppDataBase::class.java, DATA_BASE_NAME)
                .addCallback(roomDatabaseCallback)
                .addMigrations(*DatabaseMigrations.forCurrency(context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).getString("finance_currency", "USD") ?: "USD"), *migrations)
                .build()
    }
}
