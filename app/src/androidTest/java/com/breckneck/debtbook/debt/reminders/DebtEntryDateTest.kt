package com.breckneck.debtbook.debt.reminders

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.os.ConfigurationCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.debt.awaitTag
import com.breckneck.debtbook.debt.openDebts
import com.breckneck.debtbook.debt.record
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class DebtEntryDateTest {
    @get:Rule val compose = createEmptyComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun manualEntryRejectsImpossibleDaysAndPersistsLeapDay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = AppDataBase(context).appDao()
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val pin = prefs.getBoolean("pin_code_is_enabled", false)
        val name = "Date-${System.nanoTime().toString(36)}"
        fun person() = dao.getAllHuman().firstOrNull { it.name == name }
        try {
            prefs.edit().putBoolean("pin_code_is_enabled", false).commit()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var locale = Locale.getDefault()
                scenario.onActivity { locale = ConfigurationCompat.getLocales(it.resources.configuration)[0] ?: locale }
                val format = DebtDateInputFormat(DateFormat.getBestDateTimePattern(locale, "yyyyMMdd"))
                fun input(year: String, month: String, day: String): String = when (locale.toLanguageTag()) {
                    "en-US" -> "$month/$day/$year"
                    "de-DE" -> "$day.$month.$year"
                    else -> format.digits("$year-$month-$day")
                }
                compose.openDebts()
                compose.awaitTag("addHumanButton").performClick()
                compose.awaitTag("humanNameEditText").performTextReplacement(name)
                compose.awaitTag("debtSumEditText").performTextReplacement("25")
                val initial = LedgerDate.today()
                compose.clickDebtFormAction("createDebtDate")
                val apply = compose.awaitTag("dueSaveButton")
                val badDayMessage = scenario.screenString(R.string.debt_date_input_nonexistent)
                val rangeMessage = scenario.screenString(R.string.debt_date_input_range)
                for (raw in listOf(input("2025", "02", "29"), input("2025", "04", "31"))) {
                    compose.enterRawDebtDate(scenario, raw)
                    compose.onNodeWithText(badDayMessage).assertExists()
                    apply.assertIsNotEnabled()
                }
                compose.enterRawDebtDate(scenario, "2025x")
                val formatMessage = scenario.screenString(R.string.debt_date_input_format, format.pattern)
                compose.onNodeWithText(formatMessage).assertExists()
                apply.assertIsNotEnabled()
                compose.enterDebtDate(scenario, testDay(1))
                compose.onNodeWithText(rangeMessage).assertExists()
                apply.assertIsNotEnabled()
                compose.onNodeWithTag("dueCancelButton").performClick()
                compose.revealDebtFormAction("createDebtDate").assertTextContains(LedgerDate.display(initial))

                compose.clickDebtFormAction("createDebtDate")
                compose.enterRawDebtDate(scenario, input("2024", "02", "29"))
                compose.onNodeWithText(format.pattern).assertExists()
                apply.assertIsEnabled().performClick()
                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitRoute("DebtPerson")
                val owner = checkNotNull(person())
                val saved = dao.getAllDebtsById(owner.id).single()
                assertEquals("2024-02-29", saved.date)

                compose.record(saved.id).performClick()
                compose.awaitTag("editButton").performClick()
                compose.clickDebtFormAction("createDebtDate")
                val calendarDate = "2024-02-28"
                if (compose.onAllNodes(hasTestTag("debtCalendarMode")).fetchSemanticsNodes().isNotEmpty()) {
                    val dayLabel = checkNotNull(DatePickerDefaults.dateFormatter()
                        .formatDate(LedgerDate.pickerMillis(calendarDate), locale, forContentDescription = true))
                    compose.onNode(hasText(dayLabel) and hasClickAction() and hasAnyAncestor(hasTestTag("dueDatePicker")))
                        .performScrollTo().performClick()
                } else {
                    compose.enterDebtDate(scenario, calendarDate)
                }
                apply.performClick()
                compose.awaitTag("setFinanceButton").performClick()
                compose.waitUntil(12_000) { dao.getAllDebtsById(owner.id).single().date == calendarDate }
            }
        } finally {
            person()?.let { owner ->
                dao.deleteDebtsByHumanId(owner.id)
                dao.deleteHumanById(owner.id)
            }
            prefs.edit().putBoolean("pin_code_is_enabled", pin).commit()
        }
    }
}
