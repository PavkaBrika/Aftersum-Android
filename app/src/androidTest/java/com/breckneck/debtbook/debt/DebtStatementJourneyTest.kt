package com.breckneck.debtbook.debt

import com.breckneck.debtbook.common.MoneyRegion
import com.breckneck.debtbook.debt.statement.statementMoney
import com.breckneck.debtbook.finance.financeMoney
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import com.breckneck.debtbook.debt.record
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import androidx.core.app.LocaleManagerCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.debt.reminders.screenString
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.Human
import entity.JournalEntryData
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import java.util.UUID

class DebtStatementJourneyTest {
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dao = AppDataBase(context).appDao()
    private val name = "Statement " + System.nanoTime().toString(36)
    private fun tapTab(tag: String) {
        compose.awaitTag("personHistory").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
    }
    private fun preview() {
        compose.awaitTag("shareHumanButton").performClick()
        compose.awaitTag("shareDebtText").performClick()
        compose.awaitTag("sendDebtStatement").assertIsDisplayed()
    }
    private fun rub(value: Int, signed: Boolean = false) =
        value.toBigDecimal().statementMoney("RUB", MoneyRegion.locale, signed)

    private fun displayedText(): String =
        compose.awaitTag("statementText").fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    private fun dismissChooser(chooser: Intent, returnTag: String = "settledDebtsTab") {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val chooserPackage = requireNotNull(chooser.resolveActivity(context.packageManager)).packageName
        val target = requireNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        val sharePackages = context.packageManager.queryIntentActivities(target, 0).map { it.activityInfo.packageName } + chooserPackage
        // On API 23 the chooser can immediately open the only app that handles the file type.
        compose.waitUntil(8000) { automation.rootInActiveWindow?.packageName?.toString() in sharePackages }
        automation.executeShellCommand("input keyevent 4")
            .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        compose.awaitTag(returnTag).assertIsDisplayed()
    }

    private fun assertWorkbook(
        chooser: Intent,
        amounts: List<Int>,
        summary: String,
        descriptions: List<String>,
    ) {
        val excel = requireNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        assertEquals("application/vnd.ms-excel", excel.type)
        val uri = requireNotNull(excel.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            HSSFWorkbook(input).use { workbook ->
                val sheet = workbook.getSheetAt(0)
                val rows = (1 until sheet.lastRowNum).mapNotNull(sheet::getRow)
                assertEquals(amounts.sorted().map(Int::toDouble), rows.map { it.getCell(1).numericCellValue }.sorted())
                val comments = rows.joinToString("\n") { it.getCell(2).stringCellValue }
                for (description in descriptions) assertTrue(comments, description in comments)
                assertEquals(summary, sheet.getRow(sheet.lastRowNum).getCell(0).stringCellValue)
            }
        }
    }

    @Test fun shareExcelWritesAnInspectableWorkbookAndOpensTheChooser() {
        dao.insertHuman(Human(0, name, BigDecimal.ZERO, "USD"))
        val person = dao.getAllHuman().single { it.name == name }
        val sent = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val callback = IntentCallback { if (it.action == Intent.ACTION_CHOOSER) sent.add(it) }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val previousCurrency = prefs.getString("default_currency", null)
        prefs.edit().putString("default_currency", "USD").commit()
        try {
            listOf("57.21", "-12.34", "999999999999999999.99", "0", "0.00125")
                .forEachIndexed { index, amount ->
                    dao.saveDebt(Debt(0, amount.toBigDecimal(), person.id, "Export $amount", "2026-11-0${index + 1}"))
                }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.openDebts()
                compose.awaitTag("peopleList").performScrollToNode(hasText(name))
                compose.onNode(hasText(name) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
                tapTab("settledDebtsTab")
                compose.awaitTag("shareHumanButton").performClick()
                compose.awaitTag("includeJournalEntries").assertIsOff().performClick()
                compose.awaitTag("shareDebtExcel").performClick()
                compose.waitUntil(10_000) { sent.isNotEmpty() }
                val chooser = sent.single()
                val excel = requireNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                assertEquals(Intent.ACTION_SEND, excel.action)
                assertEquals("application/vnd.ms-excel", excel.type)
                assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, excel.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val uri = requireNotNull(excel.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    File(context.getExternalFilesDir(null), "aftersum-release-debts.xls").outputStream().use { output ->
                        assertTrue(input.copyTo(output) > 0)
                    }
                }
                dismissChooser(chooser)
            }
        } finally {
            prefs.edit().putString("default_currency", previousCurrency).commit()
            monitor.removeIntentCallback(callback)
            dao.deleteDebtsByHumanId(person.id)
            dao.deleteHumanById(person.id)
        }
    }

    @Test fun journalOnlyCardSharesTextAndAnExactExcelAmount() {
        dao.insertHuman(Human(0, name, BigDecimal.ZERO, "USD", cardMode = "JOURNAL"))
        val person = dao.getAllHuman().single { it.name == name }
        val entry = JournalEntryData(0, person.id, "-999999999999999999.99".toBigDecimal(),
            "2026-12-01", "Journal expense", UUID.randomUUID().toString())
        dao.saveJournalEntry(entry)
        val earlyNote = "Earlier receipt"
        dao.saveDebt(Debt(0, BigDecimal.TEN, person.id, earlyNote, "2026-11-30"))
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val previousCurrency = prefs.getString("default_currency", null)
        val sent = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val callback = IntentCallback { if (it.action == Intent.ACTION_CHOOSER) sent.add(it) }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        try {
            prefs.edit().putString("default_currency", "USD").commit()
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                compose.openDebts()
                compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-${person.id}"))
                compose.onNodeWithTag("person-${person.id}").performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitTag("cardJournal").assertIsDisplayed()
                val dateLocale = context.regionalDateLocale()
                val displayDate = when (dateLocale.country) {
                    "US" -> "Dec 1, 2026"
                    "GB" -> "1 Dec 2026"
                    else -> LedgerDate.display(entry.day, dateLocale)
                }
                compose.onNode(hasAnyAncestor(hasTestTag("cardJournal")) and hasText(displayDate), useUnmergedTree = true)
                    .assertExists()
                preview()
                val text = displayedText()
                assertTrue(text, text.contains("$displayDate · "))
                assertTrue(text.contains(screen.screenString(R.string.statement_i_owe).substringBefore("%1")))
                val journalLabel = screen.screenString(R.string.journal_entry)
                assertFalse(text.contains(journalLabel))
                assertEquals(1, text.lines().count { it == entry.comment })
                assertEquals(1, text.lines().count { it == earlyNote })
                assertTrue(text, "-999999999999999999.99".toBigDecimal().statementMoney("USD", MoneyRegion.locale) in text)
                compose.awaitTag("sendDebtStatement").performClick()
                compose.waitUntil(10_000) { sent.size == 1 }
                val textChooser = sent.single()
                val textIntent = requireNotNull(textChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                assertEquals("text/plain", textIntent.type)
                assertEquals(text, textIntent.getStringExtra(Intent.EXTRA_TEXT))
                dismissChooser(textChooser, "cardJournal")

                compose.awaitTag("shareHumanButton").performClick()
                compose.awaitTag("shareDebtExcel").performClick()
                compose.waitUntil(10_000) { sent.size == 2 }
                val excelChooser = sent.last()
                val excel = requireNotNull(excelChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                assertEquals("application/vnd.ms-excel", excel.type)
                val uri = requireNotNull(excel.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
                assertTrue(bytes.size > 512)
                assertArrayEquals(byteArrayOf(0xd0.toByte(), 0xcf.toByte(), 0x11, 0xe0.toByte()), bytes.copyOf(4))
                val workbookText = bytes.toString(Charsets.ISO_8859_1)
                assertTrue(workbookText.contains(entry.amount.toPlainString()))
                val deviceLocale = LocaleManagerCompat.getSystemLocales(context)[0]
                val expectedDates = when (deviceLocale?.toLanguageTag()) {
                    "ru-RU" -> listOf("01.12.2026", "30.11.2026")
                    "en-US" -> listOf("12/01/2026", "11/30/2026")
                    else -> emptyList()
                }
                for (date in expectedDates) assertTrue("Missing date $date in $deviceLocale export", workbookText.contains(date))
                assertTrue(workbookText.contains(requireNotNull(entry.comment)))
                assertTrue(workbookText.contains(earlyNote))
                assertFalse(workbookText.contains(journalLabel))
                assertFalse(workbookText.contains(journalLabel.toByteArray(Charsets.UTF_16LE).toString(Charsets.ISO_8859_1)))
                File(context.getExternalFilesDir(null), "card-journal-export.xls").writeBytes(bytes)
                dismissChooser(excelChooser, "cardJournal")
            }
        } finally {
            prefs.edit().putString("default_currency", previousCurrency).commit()
            monitor.removeIntentCallback(callback)
            dao.deleteDebtsByHumanId(person.id)
            dao.deleteHumanById(person.id)
        }
    }

    @Test fun bothFormatsShareLenasMutualLoansFromEveryHistoryFilter() {
        val lena = "Лена"
        dao.insertHuman(Human(0, lena, BigDecimal.ZERO, "RUB"))
        val person = dao.getAllHuman().single { it.name == lena }
        val lent = dao.saveDebt(Debt(0, 1000.toBigDecimal(), person.id, "Lent to Lena", "2026-10-01", recordedAsLoan = true))
        val borrowed = dao.saveDebt(Debt(0, (-400).toBigDecimal(), person.id, "Borrowed from Lena", "2026-10-02", recordedAsLoan = true))
        val sent = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val monitor = IntentMonitorRegistry.getInstance()
        val callback = IntentCallback { if (it.action == Intent.ACTION_CHOOSER) sent.add(it) }
        monitor.addIntentCallback(callback)
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val previousCurrency = prefs.getString("default_currency", null)
        prefs.edit().putString("default_currency", "RUB").commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                compose.openDebts()
                compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-${person.id}"))
                compose.onNodeWithTag("person-${person.id}").performClick()
                compose.awaitTag("openDebtsTab").assertIsSelected()

                fun checkFormats(repaid: Boolean) {
                    val total = if (repaid) rub(700) else rub(600)
                    val remaining = if (repaid) 300 else 400
                    val summary = screen.screenString(R.string.statement_you_owe).format(total)
                    var allText: String? = null
                    for (direction in listOf("ALL", "POSITIVE", "NEGATIVE")) {
                        val tag = "historyFilter-$direction"
                        tapTab(tag)
                        compose.awaitTag(tag).assertIsSelected()
                        if (direction != "ALL") {
                            val shown = if (direction == "POSITIVE") lent else borrowed
                            val hidden = if (direction == "POSITIVE") borrowed else lent
                            compose.record(shown).assertExists()
                            compose.onNodeWithTag("record-$hidden").assertDoesNotExist()
                        }
                        compose.awaitTag("shareHumanButton").performClick()
                        compose.onNodeWithText(screen.screenString(R.string.statement_share_scope)).assertIsDisplayed()
                        compose.awaitTag("shareDebtText").performClick()
                        val text = displayedText()
                        assertTrue(text, summary in text)
                        assertTrue(text, screen.screenString(R.string.statement_lent).format(rub(1000)) in text)
                        assertTrue(text, screen.screenString(R.string.statement_borrowed).format(rub(400)) in text)
                        assertTrue(text, screen.screenString(R.string.statement_remaining).format(rub(remaining)) in text)
                        if (repaid) assertTrue(text, screen.screenString(R.string.statement_payment).format(rub(100)) in text)
                        if (allText == null) allText = text else assertEquals(allText, text)
                        val previousCount = sent.size
                        compose.awaitTag("sendDebtStatement").performClick()
                        compose.waitUntil(10_000) { sent.size == previousCount + 1 }
                        val textChooser = sent.last()
                        val send = requireNotNull(textChooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                        assertEquals("text/plain", send.type)
                        assertEquals(text, send.getStringExtra(Intent.EXTRA_TEXT))
                        dismissChooser(textChooser, tag)
                        compose.awaitTag(tag).assertIsSelected()

                        compose.awaitTag("shareHumanButton").performClick()
                        compose.awaitTag("shareDebtExcel").performClick()
                        compose.waitUntil(10_000) { sent.size == previousCount + 2 }
                        val excelChooser = sent.last()
                        val amounts = if (repaid) listOf(1000, -400, 100) else listOf(1000, -400)
                        val descriptions = buildList {
                            add("Lent to Lena")
                            add("Borrowed from Lena")
                            add(screen.screenString(R.string.debt_remaining).format(rub(remaining)))
                            if (repaid) add(screen.screenString(R.string.repayment_paid))
                        }
                        assertWorkbook(excelChooser, amounts, summary, descriptions)
                        dismissChooser(excelChooser, tag)
                        compose.awaitTag(tag).assertIsSelected()
                    }
                }

                checkFormats(repaid = false)
                compose.record(borrowed).performClick()
                compose.awaitTag("repaymentButton").performClick()
                compose.awaitTag("repaymentAmountInput").performTextReplacement("100")
                compose.awaitTag("repaymentSaveButton").performClick()
                compose.waitUntil(10_000) { dao.getAllDebtsById(person.id).any { it.repaymentOfId == borrowed } }
                checkFormats(repaid = true)
            }
        } finally {
            prefs.edit().putString("default_currency", previousCurrency).commit()
            monitor.removeIntentCallback(callback)
            dao.deleteDebtsByHumanId(person.id)
            dao.deleteHumanById(person.id)
        }
    }

    @Test fun previewFromArchiveCancelFilterRecreateAndSend() {
        dao.insertHuman(Human(0, name, BigDecimal.ZERO, "RUB"))
        val person = dao.getAllHuman().single { it.name == name }
        fun add(sum: Int, day: Int, note: String, parent: Int? = null): Debt {
            dao.saveDebt(Debt(0, sum.toBigDecimal(), person.id, note, "2026-10-%02d".format(java.util.Locale.ROOT, day),
                repaymentOfId = parent, operationId = parent?.let { UUID.randomUUID().toString() }))
            return dao.getAllDebtsById(person.id).single { it.info == note }
        }
        val sent = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        val callback = IntentCallback { if (it.action == Intent.ACTION_CHOOSER) sent.add(it) }
        val monitor = IntentMonitorRegistry.getInstance()
        monitor.addIntentCallback(callback)
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val rateKey = "debts_quantity_for_app_rate_dialog_show"
        val legacyBalanceKey = "sum_in_share_text"
        val previousRateThreshold = prefs.all[rateKey] as? Int
        val previousBalanceSetting = prefs.all[legacyBalanceKey] as? Boolean
        val currencyKey = "default_currency"
        val previousCurrency = prefs.all[currencyKey] as? String
        prefs.edit().putInt(rateKey, Int.MAX_VALUE).putBoolean(legacyBalanceKey, true).putString(currencyKey, "RUB").commit()
        try {
            val earlyNote = "Earlier receipt"
            val early = add(250, 1, earlyNote)
            val lent = add(16000, 1, "Original loan")
            add(-3600, 4, "First payment", lent.id)
            add(-2400, 7, "Second payment", lent.id)
            dao.removeDebt(add(-800, 8, "Voided payment", lent.id))
            dao.removeDebt(add(-300, 6, "Another voided payment", lent.id))
            val borrowed = add(-500, 2, "Settled loan")
            add(500, 3, "Repaid in full", borrowed.id)
            // Enough settled entries to exercise scrolling even with compact loan summaries.
            repeat(10) { index ->
                val closed = add(50, 1, "Closed $index")
                add(-50, 2, "Closed payment $index", closed.id)
            }

            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                compose.openDebts()
                compose.awaitTag("peopleList").performScrollToNode(hasText(name))
                compose.onNodeWithText(name).performClick()
                compose.awaitTag("openDebtsTab").assertIsSelected()
                tapTab("journalTab")
                compose.record(early.id)
                    .assertTextContains(earlyNote)
                    .assertTextContains(250.toBigDecimal().financeMoney("RUB", signed = true))
                    .assertTextContains(LedgerDate.display(early.date, context.regionalDateLocale()))
                    .assert(!hasText(screen.screenString(R.string.journal_entry)))
                    .performClick()
                compose.awaitTag("editButton").assertExists()
                compose.onNodeWithTag("repaymentButton").assertDoesNotExist()
                compose.onNodeWithTag("debtActionsCancel").performClick()
                tapTab("settledDebtsTab")
                preview()
                compose.awaitTag("debtStatementSheet").assertExists()
                fun line(id: Int, value: String) = screen.screenString(id).format(value)
                val includeSettled = compose.onNodeWithTag("includeSettled").assertIsOff()
                val includeEarly = compose.onNodeWithTag("includeJournalEntries").assertIsOff()
                val open = displayedText()
                assertFalse(open.contains(earlyNote))
                assertTrue(open.contains(line(R.string.statement_you_owe, rub(10000))))
                includeEarly.performClick()
                val withEarly = displayedText()
                assertTrue(withEarly.contains(line(R.string.statement_you_owe, rub(10250))))
                assertTrue(withEarly.contains(line(R.string.statement_entry, rub(250, signed = true))))
                assertEquals(1, withEarly.lines().count { it == earlyNote })
                assertFalse(withEarly.contains(line(R.string.statement_borrowed, rub(500))))
                assertTrue(open.contains(line(R.string.statement_remaining, rub(10000))))
                assertFalse(open.contains(line(R.string.statement_borrowed, rub(500))))
                assertEquals(1, open.lines().count { it == "Original loan" })
                assertFalse(open.contains("Settled loan"))
                assertFalse(open.contains("First payment"))
                val payments = listOf(
                    line(R.string.statement_payment, rub(3600)),
                    line(R.string.statement_payment, rub(2400)),
                )
                assertTrue(payments.all { it in open })
                assertFalse(open.contains(rub(300)))
                assertFalse(open.contains(rub(800)))
                assertTrue(payments.zipWithNext().all { (first, second) -> open.indexOf(first) < open.indexOf(second) })
                val scroll = compose.onNodeWithTag("statementScroll")
                includeSettled.performClick()
                scroll.performTouchInput { swipeUp() }
                assertTrue("Long statements must scroll inside the sheet",
                    scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0)
                compose.onNodeWithTag("sendDebtStatement").assertIsDisplayed()
                compose.onNodeWithTag("closeDebtStatement").assertIsDisplayed()
                val all = displayedText()
                for (expected in listOf(
                    line(R.string.statement_you_owe, rub(10250)), line(R.string.statement_lent, rub(16000)),
                    line(R.string.statement_repaid, rub(6000)), line(R.string.statement_remaining, rub(10000)),
                    line(R.string.statement_borrowed, rub(500)),
                    line(R.string.statement_payment, rub(500)), line(R.string.statement_remaining, rub(0))
                )) assertTrue(expected, all.contains(expected))
                assertTrue(all.contains(earlyNote))
                assertEquals(1, all.lines().count { it == "Settled loan" })
                screen.recreate()
                compose.awaitTag("includeJournalEntries").assertIsOn()
                includeSettled.assertIsOn()
                assertEquals(all, displayedText())
                includeEarly.performClick()
                compose.waitUntil(5000) { !displayedText().contains(earlyNote) }
                val onlySettledAndOpen = displayedText()
                assertFalse(onlySettledAndOpen.contains(earlyNote))
                assertTrue(onlySettledAndOpen.contains(line(R.string.statement_borrowed, rub(500))))
                includeSettled.performClick()
                assertEquals(open, displayedText())
                compose.awaitTag("closeDebtStatement").performClick()
                compose.awaitTag("settledDebtsTab").assertIsSelected()
                compose.record(borrowed.id).assertTextContains("Settled loan")
                assertTrue(sent.isEmpty())

                preview()
                pressBack()
                compose.awaitTag("settledDebtsTab").assertIsSelected()
                assertTrue(sent.isEmpty())

                tapTab("historyFilter-NEGATIVE")
                compose.awaitTag("historyFilter-NEGATIVE").assertIsSelected()
                preview()
                includeSettled.assertIsOff()
                includeEarly.assertIsOff()
                assertEquals(open, displayedText())
                includeSettled.performClick()
                includeEarly.performClick()
                assertEquals(all, displayedText())
                screen.recreate()
                compose.awaitTag("includeSettled").assertIsOn()
                val shown = displayedText()
                assertEquals(all, shown)
                compose.awaitTag("sendDebtStatement").assertIsDisplayed().assertIsEnabled().performClick()
                compose.waitUntil(8000) { sent.size == 1 }
                val intent = sent.single().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
                assertEquals(Intent.ACTION_SEND, intent.action)
                assertEquals("text/plain", intent.type)
                assertEquals(shown, intent.getStringExtra(Intent.EXTRA_TEXT))
                dismissChooser(sent.single())
                compose.awaitTag("historyFilter-NEGATIVE").assertIsSelected()
                assertEquals(1, sent.size)
                compose.awaitTag("shareHumanButton").performClick()
                compose.awaitTag("includeSettled").assertIsOff()
                compose.awaitTag("includeJournalEntries").assertIsOff()
                compose.awaitTag("shareDebtExcel").performClick()
                compose.waitUntil(10000) { sent.size == 2 }
                assertWorkbook(sent.last(), listOf(16000, -3600, -2400),
                    line(R.string.statement_you_owe, rub(10000)),
                    listOf("Original loan", "First payment"))
                dismissChooser(sent.last())

                compose.awaitTag("shareHumanButton").performClick()
                compose.awaitTag("includeSettled").performClick()
                compose.awaitTag("includeJournalEntries").performClick()
                compose.awaitTag("shareDebtExcel").performClick()
                compose.waitUntil(10000) { sent.size == 3 }
                assertWorkbook(sent.last(), listOf(16000, -3600, -2400, 250, -500, 500) + List(10) { listOf(50, -50) }.flatten(),
                    line(R.string.statement_you_owe, rub(10250)), listOf(earlyNote, "Settled loan", "Repaid in full"))
                dismissChooser(sent.last())
            }
        } finally {
            prefs.edit().apply {
                if (previousRateThreshold == null) remove(rateKey) else putInt(rateKey, previousRateThreshold)
                if (previousBalanceSetting == null) remove(legacyBalanceKey) else putBoolean(legacyBalanceKey, previousBalanceSetting)
                if (previousCurrency == null) remove(currencyKey) else putString(currencyKey, previousCurrency)
            }.commit()
            monitor.removeIntentCallback(callback)
            dao.deleteDebtsByHumanId(person.id)
            dao.deleteHumanById(person.id)
        }
    }
}
