package com.breckneck.debtbook.finance

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import entity.FinanceData
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import util.DeviceCurrency
import util.FinanceCategoryStateData

class FinanceCsvJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()

    @Test fun importsBothCurrenciesAndWarnsBeforeReimport() {
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val original = prefs.all
        val ids = dao.getAllFinanceCategories().map { it.id }.toSet()
        val file = File(context.cacheDir, "october.csv")
        val regionalFile = File(context.cacheDir, "regional.csv")
        try {
            assertTrue("Use a disposable book without RUB or USD operations", dao.getAllFinances().none {
                it.currency in setOf("RUB", "USD")
            })
            val groceries = dao.insertFinanceCategory(
                FinanceCategoryData(0, "Groceries", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F96C),
            ).toInt()
            val october = "2026-10-31"
            val november = "2026-11-01"
            dao.insertFinance(FinanceData(
                0, 250.toBigDecimal(), requireNotNull(LedgerDate.localDate(october)), "Аптека в октябре", groceries, "RUB",
            ))
            val existingOctober = dao.getAllFinances().single { it.info == "Аптека в октябре" }
            dao.insertFinance(FinanceData(
                0, 100.toBigDecimal(), requireNotNull(LedgerDate.localDate(november)), "Аптека в ноябре", groceries, "RUB",
            ))
            markIntroComplete(context)
            (context.applicationContext as App).onboarding.recordCreated(FirstEntrySection.FINANCES)
            val theme = if (InstrumentationRegistry.getArguments().getString("theme") == "dark") "DARK" else "LIGHT"
            prefs.edit().putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
                .remove("default_currency").putString("finance_currency", "GBP").putString("app_theme", theme).commit()
            context.launchFromFirstRunLauncher()
            // Overview also has a clickable "Finances" heading.
            if (!compose.onNodeWithTag("Finances").isDisplayed()) {
                waitFor(hasTestTag("bottomTab-finances") and hasClickAction()).performClick()
            }
            compose.awaitRoute("Finances")

            openImport()
            cancelFilePicker()
            val regionalCurrency = DeviceCurrency.get(context)
            val secondary = if (regionalCurrency == "USD") "EUR" else "USD"
            saveTemplate(regionalFile, regionalCurrency, secondary)
            waitFor(hasContentDescription(context.getString(R.string.cancel))).performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(context.getString(R.string.csv_template)).fetchSemanticsNodes().isEmpty()
            }
            prefs.edit().putString("default_currency", "RUB").commit()
            openImport()
            saveTemplate(file, "RUB", "USD")
            capture("entry")
            pickFile(file, R.string.csv_choose)
            waitFor(hasText(context.getString(R.string.csv_review_hint))).assertIsDisplayed()
            val duplicateNotice = hasText(context.getString(R.string.csv_duplicates_notice))
            waitFor(duplicateNotice).assertIsDisplayed()
            waitFor(hasText(context.getString(R.string.csv_balance_title))).assertIsDisplayed()
            waitFor(hasText(file.name)).assertIsDisplayed()
            val previewBalance = hasText("+" + "11420".toBigDecimal().financeMoney("RUB")) and
                hasAnyAncestor(hasTestTag("financeBalance"))
            waitFor(previewBalance).assertIsDisplayed()
            val expenseCount = context.resources.getQuantityString(R.plurals.csv_expense_count, 3, 3)
            val incomeCount = context.resources.getQuantityString(R.plurals.csv_income_count, 1, 1)
            waitFor(hasText("RUB · $incomeCount · $expenseCount")).assertIsDisplayed()
            val usdChip = hasText("USD") and hasClickAction()
            val rubChip = hasText("RUB") and hasClickAction()
            waitFor(usdChip).performClick()
            val usdPreviewBalance = hasText("+" + "80.25".toBigDecimal().financeMoney("USD")) and
                hasAnyAncestor(hasTestTag("financeBalance"))
            waitFor(usdPreviewBalance).assertIsDisplayed()
            capture("preview-usd")
            compose.recreateLauncherActivity()
            waitFor(usdChip and isSelected()).assertIsDisplayed()
            waitFor(usdPreviewBalance).assertIsDisplayed()
            waitFor(rubChip).performClick()
            val selectedIncome = hasText(context.getString(R.string.revenues)) and isSelected()
            val incomeTab = hasText(context.getString(R.string.revenues)) and hasClickAction()
            val previewList = compose.onNodeWithTag("csvPreviewList")
            previewList.performScrollToNode(incomeTab)
            waitFor(incomeTab).performClick()
            waitFor(selectedIncome)
            val incomeSummary = hasText("15000".toBigDecimal().financeMoney("RUB")) and
                hasAnyAncestor(hasTestTag("csvDirectionSummary"))
            previewList.performScrollToNode(incomeSummary)
            waitFor(incomeSummary).assertIsDisplayed()
            previewList.performScrollToNode(hasText("Freelance"))
            previewList.performScrollToNode(hasText(context.getString(R.string.expenses)) and hasClickAction())
            waitFor(hasText(context.getString(R.string.expenses)) and hasClickAction()).performClick()
            assertEquals(2, dao.getAllFinances().count { it.currency == "RUB" })
            assertFalse(dao.getAllFinanceCategories().any { it.name == "Cafe" })
            assertTrue(dao.getAllFinances().none { it.currency == "USD" })
            previewList.performScrollToIndex(0)
            capture("preview")
            previewList.performScrollToNode(hasText("Coffee")).performTouchInput { swipeUp() }
            val previewCoffees = compose.onAllNodesWithText("Coffee")
            compose.waitUntil(10_000) { previewCoffees.fetchSemanticsNodes().size == 2 }
            previewCoffees[1].assertIsDisplayed()
            capture("preview-operations")

            click(R.string.csv_add_all)
            waitFor(hasText(context.getString(R.string.csv_saved)))
            click(R.string.csv_view_period)
            compose.awaitRoute("Finances")
            val balance = hasText("+" + "11170".toBigDecimal().financeMoney("RUB")) and hasAnyAncestor(hasTestTag("financeBalance"))
            waitFor(balance).assertIsDisplayed()
            assertEquals(listOf("100.5", "20.25"), dao.getAllFinances().filter { it.currency == "USD" }
                .sortedBy { it.calendarDay }.map { it.sum.toPlainString() })
            assertEquals(groceries, dao.getAllFinances().single { it.info == "Market" }.financeCategoryId)
            assertEquals(existingOctober, dao.getAllFinances().single { it.id == existingOctober.id })
            capture("balance")
            click(R.string.finance_analytics)
            compose.awaitRoute("FinanceAnalytics")
            val exp = compose.onNodeWithTag("financeCategories-EXPENSE")
            fun categoryRow(label: String) = hasText(label) and hasClickAction() and
                !hasText(context.getString(R.string.finance_category_shares))
            exp.performScrollToNode(categoryRow("Cafe")).performTouchInput { swipeUp() }
            waitFor(categoryRow("Cafe")).performClick()
            compose.awaitRoute("FinanceHistory")
            val coffees = hasText("Coffee") and hasClickAction()
            compose.waitUntil(15_000) { compose.onAllNodes(coffees).fetchSemanticsNodes().size == 2 }
            capture("coffee")
            assertEquals(2, dao.getAllFinances().count { it.info == "Coffee" && it.sum.compareTo(340.toBigDecimal()) == 0 })
            assertEquals(groceries, dao.getAllFinances().single { it.calendarDay == "2026-10-10" }.financeCategoryId)
            waitFor(hasContentDescription(context.getString(R.string.back))).performClick()
            compose.awaitRoute("FinanceAnalytics")
            waitFor(hasContentDescription(context.getString(R.string.back))).performClick()
            compose.awaitRoute("Finances")
            waitFor(balance)
            val next = hasContentDescription(context.getString(R.string.finance_next))
            waitFor(next).performClick()
            click(R.string.finance_analytics)
            compose.awaitRoute("FinanceAnalytics")
            exp.performScrollToNode(categoryRow("Groceries")).performTouchInput { swipeUp() }
            waitFor(categoryRow("Groceries")).performClick()
            compose.awaitRoute("FinanceHistory")
            waitFor(hasText("Аптека в ноябре"))

            waitFor(hasContentDescription(context.getString(R.string.back))).performClick()
            compose.awaitRoute("FinanceAnalytics")
            waitFor(hasContentDescription(context.getString(R.string.back))).performClick()
            compose.awaitRoute("Finances")
            openImport()
            pickFile(file, R.string.csv_choose)
            waitFor(duplicateNotice).assertIsDisplayed()
            waitFor(hasText(context.getString(R.string.csv_add_all)) and hasClickAction()).assertIsEnabled()
            assertEquals(6, dao.getAllFinances().count { it.currency == "RUB" })
            capture("reimport")
            click(R.string.csv_add_all)
            click(R.string.cancel)
            assertEquals(6, dao.getAllFinances().count { it.currency == "RUB" })
            click(R.string.csv_add_all)
            click(R.string.bank_repeat_csv)
            waitFor(hasText(context.getString(R.string.csv_saved)))
            waitFor(usdChip).performClick()
            capture("saved-currencies")
            click(R.string.csv_view_period)
            compose.awaitRoute("Finances")
            val finalUsdBalance = hasText("+" + "160.50".toBigDecimal().financeMoney("USD")) and
                hasAnyAncestor(hasTestTag("financeBalance"))
            waitFor(finalUsdBalance).assertIsDisplayed()
            assertEquals(4, dao.getAllFinances().count { it.currency == "USD" })
            waitFor(usdChip).performClick()
            compose.awaitRoute("Currencies")
            waitFor(hasContentDescription(context.getString(R.string.search_currency))).performClick()
            waitFor(hasSetTextAction()).performTextReplacement("RUB")
            click(R.string.rub)
            compose.awaitRoute("Finances")
            val finalBalance = hasText("+" + "22590".toBigDecimal().financeMoney("RUB")) and
                hasAnyAncestor(hasTestTag("financeBalance"))
            waitFor(finalBalance).assertIsDisplayed()
            assertEquals(10, dao.getAllFinances().count { it.currency == "RUB" })
        } finally {
            finishLauncherActivities()
            dao.getAllFinanceCategories().filter { it.id !in ids }.forEach(dao::deleteFinanceCategory)
            val editor = prefs.edit().clear()
            for ((key, value) in original) {
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            editor.commit()
            file.delete()
            regionalFile.delete()
        }
    }

    private fun openImport() {
        waitFor(hasContentDescription(context.getString(R.string.csv_finance_menu))).performClick()
        click(R.string.csv_title)
        waitFor(hasText(context.getString(R.string.csv_choose)) and hasClickAction()).assertIsDisplayed()
        compose.onNodeWithTag("FinanceCsvPreview").assertDoesNotExist()
    }

    private fun cancelFilePicker() {
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val result = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        val picker = instrumentation.addMonitor(filter, result, true)
        try {
            click(R.string.csv_choose)
            waitFor(hasText(context.getString(R.string.csv_template)) and hasClickAction()).assertIsDisplayed()
            assertEquals(1, picker.hits)
            compose.onNodeWithTag("FinanceCsvPreview").assertDoesNotExist()
        } finally {
            instrumentation.removeMonitor(picker)
        }
    }

    private fun saveTemplate(file: File, primary: String, secondary: String) {
        val filter = IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply { addDataType("text/csv") }
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        val picker = instrumentation.addMonitor(filter, result, true)
        try {
            click(R.string.csv_template)
            compose.waitUntil(10_000) { file.exists() && file.readText().count { it == '\n' } == 7 }
            val bytes = file.readBytes()
            assertTrue(bytes.all { it.toInt() in 0..127 })
            val lines = bytes.toString(Charsets.US_ASCII).lines()
            assertEquals("date,amount,currency,category,comment", lines.first())
            assertEquals(
                listOf(primary, primary, secondary, secondary, primary, primary),
                lines.drop(1).filter(String::isNotEmpty).map { it.split(',')[2] },
            )
            assertEquals(1, picker.hits)
        } finally {
            instrumentation.removeMonitor(picker)
        }
    }

    private fun pickFile(file: File, label: Int) {
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        val picker = instrumentation.addMonitor(filter, result, true)
        try {
            click(label)
            compose.awaitRoute("FinanceCsvPreview")
            waitFor(hasText(file.name))
            compose.onNodeWithText(context.getString(R.string.csv_template)).assertDoesNotExist()
            assertEquals(1, picker.hits)
        } finally {
            instrumentation.removeMonitor(picker)
        }
    }

    private fun click(label: Int) = waitFor(hasText(context.getString(label)) and hasClickAction()).performClick()

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(15_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        return compose.onNode(matcher)
    }

    private fun capture(step: String) {
        if (InstrumentationRegistry.getArguments().getString("capture") != "finance-csv") return
        compose.waitForIdle()
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(context.getExternalFilesDir(null), "csv-$step.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }
}
