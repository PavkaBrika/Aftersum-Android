package com.breckneck.debtbook.debt

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.settings.synchronization.BackupFiles
import com.breckneck.debtbook.settings.synchronization.BackupTransfer
import com.breckneck.deptbook.domain.model.Goal
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import database.AppDataBase
import entity.Debt
import entity.Human
import java.io.File
import java.math.BigDecimal
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import repository.AppDataRepositoryImpl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class WaveTwoDataTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private fun resources(tag: String) = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
    ).resources

    @Test fun daysAndMixedDirectionFields() {
        val ar = resources("ar-EG")
        val cs = resources("cs-CZ")
        val days = R.plurals.overview_soon
        val arForms = listOf("الأيام المتبقية: #", "الأيام المتبقية: #", "الأيام المتبقية: #",
            "بعد # أيام", "بعد # يومًا", "بعد # يوم")
        for ((index, n) in listOf(0, 1, 2, 3, 11, 100).withIndex()) {
            val text = ar.getQuantityString(days, n, n)
            val number = text.filter(Char::isDigit)
            assertEquals(n, number.toInt())
            assertEquals(arForms[index].replace("#", "\u2066$number\u2069"), text)
        }
        assertEquals(listOf("Za 1 den", "Za 2 dny", "Za 4 dny", "Za 5 dní", "Za 21 dní"),
            listOf(1, 2, 4, 5, 21).map { cs.getQuantityString(days, it, it) })
        for (name in listOf("Anna", "علي")) {
            assertTrue("\u2068$name\u2069" in ar.getString(R.string.finance_income_saved_in, "70 USD", name))
        }
        val line = ar.getString(R.string.repayment_context, "-70", "₽", "05.12.2026")
        assertTrue("\u2066-70 ₽\u2069" in line && "\u206805.12.2026\u2069" in line)
        assertTrue("\u206625%\u2069" in ar.getString(R.string.finance_share_of_total, "25"))
    }

    @Test fun closingAndUndoAffectOnlyTheSelectedLoan() {
        val db = Room.inMemoryDatabaseBuilder(app, AppDataBase::class.java).build()
        try {
            val dao = db.appDao()
            dao.insertHuman(Human(1, "Anna", BigDecimal.ZERO, "USD"))
            val day = "2026-05-01"
            dao.saveDebt(Debt(1, 100.toBigDecimal(), 1, null, day, recordedAsLoan = true))
            dao.saveDebt(Debt(2, (-100).toBigDecimal(), 1, null, day, recordedAsLoan = true))
            fun remaining(id: Int): Int {
                val history = dao.getAllDebts().map { it.toDomain() }
                RepaymentPolicy.validate(history)
                return RepaymentPolicy.remaining(history.single { it.id == id }, history).intValueExact()
            }
            for (id in listOf(1, 2)) {
                val payment = if (id == 1) -100 else 100
                dao.saveDebt(Debt(0, payment.toBigDecimal(), 1, null, day,
                    repaymentOfId = id, operationId = "request-wave-two-$id"))
                assertEquals(0, remaining(id))
                assertEquals(100, remaining(3 - id))
                dao.removeDebt(dao.getAllDebts().single { it.repaymentOfId == id })
                assertEquals(100, remaining(1))
                assertEquals(100, remaining(2))
            }
        } finally {
            db.close()
        }
    }

    @Test fun portablePhotoAndCurrencyAcrossAllLanguages() = runBlocking {
        val repo = AppDataRepositoryImpl(app)
        val files = BackupFiles(app)
        val transfer = BackupTransfer(repo::getAllAppData, repo::replaceAllAppData, files::retainPrevious, files)
        // Use existing image bytes as a photo fixture. No capture or image generator.
        val fixture = File("src/main/res/drawable-mdpi/empty_list.png")
        val bytes = fixture.readBytes()
        val goal = Goal(3, "رحلة 台北", "1234.51".toBigDecimal(), BigDecimal.ZERO,
            "EUR", fixture.absolutePath, Date(1), null)
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            val data = repo.getAllAppData().copy(goalList = listOf(goal))
            repo.replaceAllAppData(data)
            for (tag in "ar-EG zh-TW ja-JP ko-KR nl-NL sv-SE nb-NO da-DK fi-FI cs-CZ ru-RU".split(" ")) {
                var portable = ""
                transfer.upload { portable = it }
                assertFalse(portable.contains(fixture.absolutePath))
                Locale.setDefault(Locale.forLanguageTag(tag))
                repo.replaceAllAppData(data.copy(goalList = emptyList()))
                transfer.restore { portable }
                val restored = repo.getAllAppData()
                val path = requireNotNull(restored.goalList.single().photoPath)
                assertNotEquals(fixture.absolutePath, path)
                assertArrayEquals(bytes, File(path).readBytes())
                assertEquals(data.copy(goalList = listOf(goal.copy(photoPath = path))), restored)
            }
        } finally {
            Locale.setDefault(saved)
        }
    }
}
