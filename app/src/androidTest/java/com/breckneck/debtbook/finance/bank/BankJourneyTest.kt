package com.breckneck.debtbook.finance.bank

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.*
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Use an empty, dedicated test install. Only the document picker is stubbed. */
class BankJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val capture = InstrumentationRegistry.getArguments().getString("capture") == "banks"
    private val directory get() = context.getExternalFilesDir(null)
    private fun label(id: Int) = context.getString(id)

    private fun waitFor(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(15_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        return compose.onNode(matcher)
    }

    private fun click(text: String) {
        val target = hasText(text) and hasClickAction()
        compose.waitForIdle()
        if (compose.onAllNodes(target).fetchSemanticsNodes().isEmpty()) {
            waitFor(hasTestTag("bank-list")).performScrollToNode(target)
        }
        waitFor(target).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun click(id: Int) = click(label(id))
    private fun back() {
        waitFor(hasContentDescription(label(R.string.back))).performClick()
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        if (!capture) return
        compose.waitForIdle()
        Thread.sleep(500)
        val image = requireNotNull(instrument.uiAutomation.takeScreenshot())
        try {
            File(directory, "bank-$name.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { image.recycle() }
    }

    private fun pick(account: String, amount: String, merchant: String, direction: String) {
        val file = File(directory, "demo-statement.csv")
        val day = LedgerDate.today()
        file.writeText("Date,Amount,Description,Own transfer ID\n$day,$amount,$merchant,\n$day,$direction,null,shared-payment\n".replace(",null,", ",,"))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val filter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }
        val result = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
        val picker = instrument.addMonitor(filter, result, true)
        try {
            click(R.string.bank_load)
            waitFor(hasText(label(R.string.bank_select)))
            click(account)
            waitFor(hasText(label(R.string.bank_columns)))
            compose.waitUntil(12_000) {
                compose.onAllNodes(hasText("Date") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
            }
            click(R.string.statement_preview)
            waitFor(hasText(label(R.string.csv_operations)))
        } finally {
            instrument.removeMonitor(picker)
            file.delete()
        }
    }

    @Test fun addTwoStatementsFromFinanceMenu() {
        val db = AppDataBase(context)
        val store = BankLedger(context)
        val original = runBlocking { store.read() }
        org.junit.Assume.assumeTrue(capture || InstrumentationRegistry.getArguments().getString("bankJourney") == "true")
        check(original.accounts.isEmpty() && original.finances.isEmpty())
        markIntroComplete(context)
        (context.applicationContext as App).onboarding.recordCreated(FirstEntrySection.FINANCES)
        context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("ads_disabled", true).putString("finance_currency", "RUB").commit()
        context.launchFromFirstRunLauncher()
        try {
            if (!compose.onNodeWithTag("Finances").isDisplayed()) waitFor(hasTestTag("bottomTab-finances") and hasClickAction()).performClick()
            compose.awaitRoute("Finances")
            waitFor(hasContentDescription(label(R.string.csv_finance_menu))).performClick()
            waitFor(hasText(label(R.string.bank_title)) and hasClickAction()).performClick()
            compose.awaitRoute("Banks")
            for (bank in listOf("Сбер", "Т-Банк")) {
                click(R.string.bank_add)
                click(bank)
                click(R.string.save)
                waitFor(hasText(label(R.string.bank_load)))
            }
            shot("sources")
            for ((account, category, merchant) in listOf(
                Triple("Сбер", R.string.food, "Продукты"), Triple("Т-Банк", R.string.preset_transport, "Такси")
            )) {
                val first = account == "Сбер"
                pick(account, if (first) "-1200" else "-450", merchant, if (first) "-5000" else "5000")
                click(R.string.bank_bulk)
                click(category)
                val apply = context.getString(R.string.bank_apply, 1)
                waitFor(hasText(apply))
                if (!first) shot("preview")
                click(apply)
                waitFor(hasText(label(R.string.csv_view_period)))
                back()
            }
            click(R.string.bank_history)
            waitFor(hasText(label(R.string.bank_excluded)))
            shot("history")
            assertEquals(1650.toBigDecimal(), db.appDao().getAllFinances().sumOf { it.sum })
            back()
            pick("Сбер", "-1200", "Продукты", "-5000")
            waitFor(hasText(label(R.string.bank_repeated)))
            assertEquals(2, db.appDao().getAllFinances().size)
        } catch (error: Throwable) {
            shot("failure")
            throw error
        } finally {
            finishLauncherActivities()
            if (!capture) {
                runBlocking {
                    val dao = db.bankDao()
                    val rows = dao.entries()
                    for (row in rows) dao.updateEntry(row.copy(pairId = null))
                    rows.forEach { dao.deleteEntry(it.id) }
                    dao.batches().filter { it !in original.batches }.forEach { dao.deleteBatch(it.id) }
                    rows.mapNotNull { it.financeId }.forEach { dao.deleteFinance(it) }
                    dao.accounts().forEach { db.openHelper.writableDatabase.execSQL("DELETE FROM BankAccount WHERE id = ?", arrayOf(it.id)) }
                }
            }
        }
    }
}
