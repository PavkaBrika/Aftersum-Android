package com.breckneck.debtbook.overview

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.auth.AuthorizationActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceData
import entity.GoalData
import entity.toEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Only the separate preview APK uses this entry point. Never replace an existing book. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val app = application as App
            val prefs = app.getSharedPreferences("preview", MODE_PRIVATE)
            if (!prefs.getBoolean("started", false)) {
                withContext(Dispatchers.IO) {
                    seedBook(app)
                    prefs.edit().putBoolean("started", true).commit()
                }
            }
            startActivity(Intent(this@PreviewActivity, AuthorizationActivity::class.java))
            finish()
        }
    }

    private fun seedBook(app: App) {
        check(app.packageName.endsWith(".preview"))
        val db = AppDataBase(app)
        val dao = db.appDao()
        db.runInTransaction {
            if (dao.hasFinanceEntries() || dao.hasDebtPeople() || dao.hasGoalEntries()) return@runInTransaction
            val photo = File(app.filesDir, "travel.jpg")
            app.assets.open("travel.jpg").use { input -> photo.outputStream().use { input.copyTo(it) } }
            val today = LedgerDate.today()
            val data = overviewExample(Example.MANY, today, photo.path)
            dao.insertAllHumans(data.people.map { it.toEntity() })
            dao.insertAllDebts(data.rows.map { it.toEntity() })
            dao.insertAllGoals(data.goals.map {
                GoalData(it.id, it.name, it.sum, it.savedSum, it.currency, it.photoPath,
                    it.creationDate, it.presentationGoalDate, it.savedSum, it.goalDay)
            })
            val categories = dao.getAllFinanceCategories()
            fun add(day: String, amount: Int, name: String, note: String, currency: String = "RUB") =
                FinanceData(0, amount.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)), note,
                    categories.first { it.name == name }.id, currency, day)
            dao.insertAllFinances(listOf(
                add(today.shiftDays(-14), 74000, "Salary", "Зарплата"),
                add(today.shiftDays(-12), 28500, "Home", "Аренда"),
                add(today.shiftDays(-10), 1250, "Health", "Аптека"),
                add(today.shiftDays(-9), 480, "Transport", "Такси"),
                add(today.shiftDays(-8), 890, "Food", "Рынок"),
                add(today.shiftDays(-6), 2400, "Gifts", "День рождения"),
                add(today.shiftDays(-5), 820, "Cafés and restaurants", "Завтрак"),
                add(today.shiftDays(-4), 1500, "Entertainment", "Кино"),
                add(today.shiftDays(-3), 597, "Communications", "Интернет"),
                add(today.shiftDays(-2), 1800, "Education", "Английский"),
                add(today.shiftDays(-2), 65, "Home", "Отель", "EUR"),
                add(today.shiftDays(-1), 890, "Transport", "Метро"),
                add(today.shiftDays(-1), 2900, "Shopping", "Кроссовки"),
                add(today, 2180, "Food", "Продукты на неделю"),
                add(today, 4250, "Investments", "Дивиденды"),
                add(today, 760, "Cafés and restaurants", "Обед"),
            ))
        }
        app.onboarding.skip()
        FirstEntrySection.entries.forEach { app.onboarding.claimAddTip(it) }

        app.getSharedPreferences("shared_prefs_settings", MODE_PRIVATE).edit()
            .putString("default_currency", "RUB").putString("finance_currency", "RUB").commit()
    }
}
