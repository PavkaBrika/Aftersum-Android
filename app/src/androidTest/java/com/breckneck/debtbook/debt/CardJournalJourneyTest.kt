package com.breckneck.debtbook.debt

import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.SdkSuppress
import com.breckneck.debtbook.R
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.debt.main.signedMoney
import com.breckneck.debtbook.debt.reminders.enterDebtDate
import com.breckneck.debtbook.debt.reminders.revealDebtFormAction
import com.breckneck.debtbook.debt.reminders.screenString
import com.breckneck.debtbook.debt.reminders.testDay
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.Human
import entity.JournalEntryData
import java.io.File
import java.math.BigDecimal
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CardJournalJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao = AppDataBase(context).appDao()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val previous = prefs.all.toMap()
    private val store = 932101
    private val other = 932102
    private val early = 932111
    private val loan = 932114
    private var payment = 0

    @Before fun seed() {
        val theme = InstrumentationRegistry.getArguments().getString("journalTheme") ?: "LIGHT"
        prefs.edit().putString("app_theme", theme).putString("default_currency", "RUB")
            .putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        dao.insertHuman(Human(store, "Магазин", BigDecimal.ZERO, "RUB"))
        dao.insertHuman(Human(other, "Oleg", BigDecimal.ZERO, "RUB"))
        dao.saveDebt(Debt(early, 18000.toBigDecimal(), store, "Выручка за неделю", "2026-11-09"))
        dao.saveDebt(Debt(early + 1, (-3200).toBigDecimal(), store, "Закупка упаковки", "2026-11-11"))
        dao.saveDebt(Debt(early + 2, 5400.toBigDecimal(), store, "Оплата заказа", "2026-11-16"))
        dao.saveDebt(Debt(loan, 3000.toBigDecimal(), store, "Аванс курьеру", "2026-11-17", recordedAsLoan = true))
        dao.saveDebt(Debt(0, (-1000).toBigDecimal(), store, null, "2026-11-19",
            repaymentOfId = loan, operationId = UUID.randomUUID().toString()))
        payment = dao.getAllDebtsById(store).single { it.repaymentOfId == loan }.id
    }

    @After fun cleanup() {
        for (id in listOf(store, other)) {
            dao.deleteDebtsByHumanId(id)
            dao.deleteHumanById(id)
        }
        prefs.edit().apply {
            for (key in listOf("app_theme", "default_currency", "ads_disabled", "pin_code_is_enabled", "debts_quantity_for_app_rate_dialog_show")) {
                when (val value = previous[key]) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    null -> remove(key)
                }
            }
        }.commit()
    }

    private fun openPerson(id: Int): SemanticsNodeInteraction {
        val matcher = hasTestTag("person-$id")
        val list = compose.awaitTag("peopleList").performScrollToNode(matcher)
        val row = compose.onNode(matcher)
        val overlap = row.fetchSemanticsNode().boundsInWindow.bottom -
            compose.awaitTag("addHumanButton").fetchSemanticsNode().boundsInWindow.top
        if (overlap > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 8f) }
        return row.performClick()
    }

    private fun switchMode(scenario: ActivityScenario<MainActivity>, label: Int) {
        compose.onNodeWithContentDescription(scenario.screenString(R.string.debt_manage)).performClick()
        compose.onNodeWithText(scenario.screenString(label)).performClick()
    }

    private fun balance(total: Int) {
        val label = total.toBigDecimal().signedMoney("RUB")
        compose.waitUntil(8_000) {
            compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun capture(state: String) {
        if (InstrumentationRegistry.getArguments().getString("captureJournal") != "true") return
        compose.waitForIdle()
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "card-journal-$state.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    private fun assertSaveAboveKeyboard(scenario: ActivityScenario<MainActivity>) {
        val automation = instrumentation.uiAutomation
        val flags = automation.serviceInfo.flags
        automation.serviceInfo = automation.serviceInfo.apply {
            this.flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val save = compose.onNodeWithTag("journalSave")
        var stableFrames = 0
        var lastBottom = 0f
        try {
            compose.waitUntil(8_000) {
                val windows = automation.windows
                val keyboard = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                    ?.let { Rect().also(it::getBoundsInScreen).takeUnless(Rect::isEmpty) }
                val node = save.fetchSemanticsNode()
                val bottom = node.positionOnScreen.y + node.size.height
                // Android 6 can omit the IME from accessibility windows even while it is visible.
                var keyboardTop = keyboard?.top
                if (keyboardTop == null) {
                    scenario.onActivity { activity ->
                        val decor = activity.window.decorView
                        val frame = Rect().also(decor::getWindowVisibleDisplayFrame)
                        if (decor.height - frame.bottom > decor.height / 5) keyboardTop = frame.bottom
                    }
                }
                stableFrames = if (bottom == lastBottom && keyboardTop?.let { bottom <= it + 1f } == true) {
                    stableFrames + 1
                } else 0
                lastBottom = bottom
                stableFrames >= 5
            }
        } finally {
            automation.serviceInfo = automation.serviceInfo.apply { this.flags = flags }
        }
    }

    @Test fun doubleTapSaveReturnsToJournal() {
        dao.saveDebt(Debt(0, 100.toBigDecimal(), other, null, testDay(0), recordedAsLoan = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(other)
            compose.awaitTag("personHistory")
            balance(100)
            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalMinus").performClick()
            compose.awaitTag("journalAmount").performTouchInput { click() }
            compose.awaitTag("journalAmount").performTextInput("130")
            if (InstrumentationRegistry.getArguments().getString("verifyJournalKeyboard") == "true") {
                assertSaveAboveKeyboard(scenario)
            } else {
                closeSoftKeyboard()
            }
            val save = compose.awaitTag("journalSave").assertIsDisplayed().fetchSemanticsNode()
            val x = save.positionOnScreen.x + save.size.width / 2f
            val y = save.positionOnScreen.y + save.size.height / 2f
            capture("before-save")
            // A second tap can land in the activity after the dialog window disappears.
            fun tap() {
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(instrumentation.uiAutomation.injectInputEvent(event, false))
                    } finally {
                        event.recycle()
                    }
                }
            }
            val start = SystemClock.uptimeMillis()
            tap()
            compose.waitUntil(2_000) { SystemClock.uptimeMillis() - start >= 160 }
            tap()
            balance(-30)
            capture("after-save")
            compose.onNodeWithTag("journalEntrySheet").assertDoesNotExist()
            assertEquals(1, dao.getAllDebtsById(other).size)
            val entry = dao.getJournalEntries(other).single()
            assertEquals(0, entry.amount.compareTo((-130).toBigDecimal()))
            compose.awaitTag("journal-entry-${entry.id}").assertIsDisplayed().performClick()
            compose.awaitTag("journalAmount").assertTextContains("130")
        }
    }

    @Test fun fullJournalSortsTheFeedAndKeepsTheChoiceOnRecreation() {
        dao.updateCardMode(store, "JOURNAL")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(store)
            val feed = compose.awaitTag("cardJournal")
            val sort = hasTestTag("journalSortButton")
            fun chooseOrder(label: Int) {
                feed.performScrollToNode(sort)
                compose.onNode(sort).performClick()
                compose.onNodeWithText(scenario.screenString(label)).performClick()
            }
            fun assertFirst(id: Int) {
                feed.performScrollToIndex(2)
                compose.onNodeWithTag("journal-debt-$id").assertIsDisplayed()
                val movements = SemanticsMatcher("Journal movement") {
                    it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("journal-debt-")
                }
                val first = compose.onAllNodes(movements).fetchSemanticsNodes().minBy { it.boundsInWindow.top }
                assertEquals("journal-debt-$id", first.config[SemanticsProperties.TestTag])
            }

            assertFirst(payment)
            chooseOrder(R.string.debt_order_date_oldest)
            assertFirst(early)
            chooseOrder(R.string.debt_order_amount_lowest)
            assertFirst(early + 1)
            scenario.recreate()
            compose.awaitTag("cardJournal")
            assertFirst(early + 1)
        }
    }

    private fun row(key: String): SemanticsNodeInteraction {
        val matcher = hasTestTag("journal-$key")
        val list = compose.awaitTag("cardJournal").performScrollToNode(matcher)
        val row = compose.onNode(matcher)
        val overlap = row.fetchSemanticsNode().boundsInWindow.bottom -
            compose.awaitTag("addJournalEntry").fetchSemanticsNode().boundsInWindow.top
        if (overlap > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 8f) }
        return row
    }

    @Test fun earlyEntriesSwitchAddAndReopenWithUpdatedOverview() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(store)
            val history = compose.awaitTag("personHistory")
            history.performScrollToNode(hasTestTag("journalTab"))
            compose.onNodeWithTag("journalTab").performClick()
            history.performScrollToNode(hasTestTag("continueAsJournal"))
            capture("early")
            compose.onNodeWithTag("continueAsJournal").performClick()
            compose.awaitTag("cardJournal")
            balance(22200)
            capture("feed")
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalPlus").assertIsSelected()
            compose.awaitTag("journalSave").performClick()
            assertTrue(dao.getJournalEntries(store).isEmpty())
            compose.onNodeWithTag("journalMinus").performClick()
            compose.awaitTag("journalAmount").performTouchInput { click() }
            compose.awaitTag("journalAmount").performTextInput("450")
            compose.awaitTag("journalSave").assertIsDisplayed()
            if (InstrumentationRegistry.getArguments().getString("verifyJournalKeyboard") == "true") {
                assertSaveAboveKeyboard(scenario)
            }
            closeSoftKeyboard()
            compose.awaitTag("journalComment").performTextInput("Доставка заказа")
            closeSoftKeyboard()
            scenario.recreate()
            compose.awaitTag("journalMinus").assertIsSelected()
            compose.awaitTag("journalAmount").assertTextContains("450")
            compose.awaitTag("journalComment").assertTextContains("Доставка заказа")
            val entryDay = "2026-11-15"
            compose.awaitTag("journalDate").scrollIntoViewIfNeeded().performClick()
            compose.enterDebtDate(scenario, entryDay)
            compose.awaitTag("dueSaveButton").assertIsEnabled().performClick()
            compose.awaitTag("journalDate").assertTextContains(LedgerDate.display(entryDay))
            capture("entry")
            val save = compose.awaitTag("journalSave").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            compose.runOnIdle { save(); save() }
            awaitJournalClosed()
            compose.waitUntil(8_000) { dao.getJournalEntries(store).size == 1 }
            compose.awaitTag("cardJournal").performScrollToIndex(0)
            balance(21750)
            val entry = dao.getJournalEntries(store).single()
            assertEquals(0, entry.amount.compareTo((-450).toBigDecimal()))
            assertEquals("Доставка заказа", entry.comment)
            assertEquals(entryDay, entry.day)
            assertEquals(0, dao.getHumanSumDebt(store).compareTo(22200.toBigDecimal()))

            row("debt-$loan").performClick()
            compose.awaitTag("repaymentButton").assertIsDisplayed()
            compose.awaitTag("dueSettingsButton").assertIsDisplayed()
            compose.awaitTag("debtActionsCancel").performClick()
            row("debt-$payment").performClick()
            compose.awaitTag("deleteButton").performClick()
            val cancel = scenario.screenString(R.string.repayment_delete)
            compose.onNode(hasText(cancel) and hasClickAction()).performClick()
            compose.waitUntil(8_000) { dao.getAllDebtsById(store).single { it.id == payment }.cancelled }
            compose.awaitTag("cardJournal").performScrollToIndex(0)
            balance(22750)
            compose.onNodeWithTag("journal-debt-$payment").assertDoesNotExist()
            compose.onNodeWithText(scenario.screenString(R.string.repayment_undo)).performClick()
            compose.waitUntil(8_000) { !dao.getAllDebtsById(store).single { it.id == payment }.cancelled }

            compose.awaitTag("cardJournal").performScrollToIndex(0)
            balance(21750)
            pressBack()
            compose.awaitTag("peopleList").performScrollToIndex(0)
            val overviewAmount = 21750.toBigDecimal().signedMoney("RUB")
            compose.waitUntil(8_000) {
                compose.onAllNodes(hasText(overviewAmount) and hasAnyAncestor(hasTestTag("debtBalance")), useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$store"))
            compose.onNodeWithTag("person-$store").assertTextContains(scenario.screenString(R.string.card_journal))
                .assertTextContains(21750.toBigDecimal().signedMoney("RUB"))
            openPerson(store)
            compose.awaitTag("cardJournal")
            row("entry-${entry.id}").assertTextContains("Доставка заказа")
            switchMode(scenario, R.string.settled_debts)
            compose.awaitTag("settledDebtsTab").assertIsSelected()
            assertEquals("JOURNAL", dao.getHuman(store)?.cardMode)
            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("cardJournal")
            switchMode(scenario, R.string.card_switch_to_debts)
            compose.awaitTag("addDebtButton").assertIsDisplayed()
            compose.awaitTag("personHistory").performScrollToIndex(0)
            balance(21750)
            history.performScrollToNode(hasTestTag("journalTab"))
            compose.onNodeWithTag("journalTab").performClick()
            val newRow = hasTestTag("journal-entry-${entry.id}")
            history.performScrollToNode(newRow)
            compose.onNode(newRow).assertTextContains("Доставка заказа")
            compose.record(early).assertTextContains("Выручка за неделю")
            compose.onNodeWithTag("record-$loan").assertDoesNotExist()
            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("cardJournal")
            assertEquals(listOf(entry), dao.getJournalEntries(store))
            pressBack()
            openPerson(other)
            compose.awaitTag("personHistory")
            assertEquals("JOURNAL", dao.getHuman(store)?.cardMode)
            assertEquals("DEBTS", dao.getHuman(other)?.cardMode)
        }
    }

    @Test fun journalExpenseMovesCardFromReceivableToPayable() {
        dao.updateCardMode(store, "JOURNAL")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            val people = compose.awaitTag("peopleList")
            val person = hasTestTag("person-$store")
            fun selectFilter(label: Int) {
                val chip = hasText(scenario.screenString(label)) and hasClickAction()
                people.performScrollToNode(chip)
                compose.onNode(chip).performClick().assertIsSelected()
            }

            selectFilter(R.string.show_positive)
            openPerson(store)
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalMinus").performClick()
            compose.awaitTag("journalAmount").performTextInput("22700")
            closeSoftKeyboard()
            compose.awaitTag("journalSave").performClick()
            balance(-500)
            compose.onNodeWithContentDescription(scenario.screenString(R.string.back)).performClick()

            people.performScrollToIndex(0)
            val overview = hasAnyAncestor(hasTestTag("debtBalance"))
            val total = overview and hasText((-500).toBigDecimal().signedMoney("RUB"))
            compose.waitUntil(8_000) {
                compose.onAllNodes(total, useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty()
            }
            compose.onNode(overview and hasText(500.toBigDecimal().financeMoney("RUB")), useUnmergedTree = true)
                .assertIsDisplayed()
            compose.onNode(overview and hasText(BigDecimal.ZERO.financeMoney("RUB")), useUnmergedTree = true)
                .assertIsDisplayed()
            compose.onNode(person).assertDoesNotExist()

            selectFilter(R.string.show_negative)
            people.performScrollToNode(person)
            compose.onNode(person).assertIsDisplayed().assertTextContains((-500).toBigDecimal().signedMoney("RUB"))
        }
    }

    @Test fun mainFormCreatesAJournalAndAddsEntriesOrLoansToIt() {
        val name = "Журнал с главной"
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openDebts()
                fun field(tag: String) = compose.revealDebtFormAction(tag)
                fun enterName() {
                    compose.awaitTag("addHumanButton")
                        .assertTextContains(scenario.screenString(R.string.first_entry_add_debt))
                        .performClick()
                    field("humanNameEditText").performTextReplacement(name)
                    closeSoftKeyboard()
                }
                fun inputAmount(value: String) {
                    field("debtSumEditText").performTextReplacement(value)
                    closeSoftKeyboard()
                }
                fun backToPeople() {
                    compose.onNodeWithContentDescription(scenario.screenString(R.string.back)).performClick()
                    compose.awaitTag("peopleList")
                }
                val formMenu = compose.onNodeWithContentDescription(scenario.screenString(R.string.debt_manage))
                val debtTitle = compose.onNodeWithText(scenario.screenString(R.string.newdebt))
                val journalTitle = compose.onNodeWithText(scenario.screenString(R.string.journal_new_card))
                val entryTitle = compose.onNodeWithText(scenario.screenString(R.string.journal_new_entry))

                enterName()
                debtTitle.assertIsDisplayed()
                switchMode(scenario, R.string.card_switch_to_journal)
                journalTitle.assertIsDisplayed()
                inputAmount("1000")
                switchMode(scenario, R.string.card_switch_to_debts)
                debtTitle.assertIsDisplayed()
                field("debtSumEditText").assertTextContains("1000")
                switchMode(scenario, R.string.card_switch_to_journal)
                backToPeople()
                assertTrue(dao.getAllHuman().none { it.name == name })

                enterName()
                debtTitle.assertIsDisplayed()
                switchMode(scenario, R.string.card_switch_to_journal)
                journalTitle.assertIsDisplayed()
                inputAmount("1000")
                compose.awaitTag("setFinanceButton").assertTextContains(scenario.screenString(R.string.journal_save_entry))
                    .performClick()
                compose.awaitTag("cardJournal")
                balance(1000)
                val person = dao.getAllHuman().single { it.name == name }
                assertEquals("JOURNAL", person.cardMode)
                assertTrue(dao.getAllDebtsById(person.id).isEmpty())
                assertEquals(1000.toBigDecimal(), dao.getJournalEntries(person.id).single().amount)
                backToPeople()

                enterName()
                field("debtPerson-${person.id}")
                    .assertTextContains(scenario.screenString(R.string.card_journal), substring = true)
                    .assertTextContains(1000.toBigDecimal().financeMoney("RUB"))
                formMenu.assertDoesNotExist()
                field("journalOperationEntry").assertIsSelected()
                entryTitle.assertIsDisplayed()
                field("directionNegative").performClick()
                inputAmount("1500")
                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitTag("cardJournal")
                balance(-500)
                assertEquals(listOf(-1500, 1000), dao.getJournalEntries(person.id).map { it.amount.toInt() }.sorted())
                backToPeople()

                val overview = hasAnyAncestor(hasTestTag("debtBalance"))
                val payable = overview and hasText(500.toBigDecimal().financeMoney("RUB"))
                compose.awaitTag("peopleList").performScrollToIndex(0)
                compose.waitUntil(8_000) {
                    compose.onAllNodes(payable, useUnmergedTree = true).fetchSemanticsNodes(false).isNotEmpty()
                }

                enterName()
                field("debtPerson-${person.id}").assertTextContains((-500).toBigDecimal().financeMoney("RUB")).performClick()
                field("journalOperationEntry").assertIsSelected()
                inputAmount("200")
                field("debtInfoEditText").performTextReplacement("Loan comment")
                closeSoftKeyboard()
                val entryDay = testDay(-1)
                var displayedEntryDay = ""
                scenario.onActivity { displayedEntryDay = LedgerDate.display(entryDay, it.regionalDateLocale()) }
                field("createDebtDate").performClick()
                compose.enterDebtDate(scenario, entryDay)
                compose.awaitTag("dueSaveButton").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
                compose.waitUntil(8_000) {
                    compose.onAllNodesWithTag("debtDueSheet").fetchSemanticsNodes().isEmpty()
                }
                field("createDebtDate").assertTextContains(displayedEntryDay)
                field("journalOperationDebt").performClick().assertIsSelected()
                debtTitle.assertIsDisplayed()
                field("createDebtDate").assertTextContains(displayedEntryDay)
                field("createDebtDue").assertIsDisplayed()
                field("debtSumEditText").assertTextContains("200")
                field("debtInfoEditText").assertTextContains("Loan comment")
                compose.awaitTag("setFinanceButton").assertTextContains(scenario.screenString(R.string.debt_save)).performClick()
                // A newly created loan opens its own record. Reopening the person restores the journal.
                compose.awaitTag("personHistory")
                val newLoan = dao.getAllDebtsById(person.id).single()
                compose.record(newLoan.id).assertIsDisplayed()
                assertTrue(newLoan.recordedAsLoan)
                assertEquals("Loan comment", newLoan.info)
                assertEquals(entryDay, newLoan.date)
                assertEquals("JOURNAL", dao.getHuman(person.id)?.cardMode)
                assertEquals(2, dao.getJournalEntries(person.id).size)
                backToPeople()
                openPerson(person.id)
                compose.awaitTag("cardJournal")
                balance(-300)
            }
        } finally {
            dao.getAllHuman().filter { it.name == name }.forEach {
                dao.deleteDebtsByHumanId(it.id)
                dao.deleteHumanById(it.id)
            }
        }
    }

    @Test fun journalTabAppearsAfterFirstEntryAndSurvivesReopeningInDebtMode() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(other)
            val history = compose.awaitTag("personHistory")
            history.performScrollToNode(hasTestTag("debtHistoryTabs"))
            compose.onNodeWithTag("journalTab").assertDoesNotExist()
            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("cardJournal")
            switchMode(scenario, R.string.card_switch_to_debts)
            history.performScrollToNode(hasTestTag("debtHistoryTabs"))
            compose.onNodeWithTag("journalTab").assertDoesNotExist()

            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalAmount").performTextInput("350")
            closeSoftKeyboard()
            val note = "First journal entry"
            compose.awaitTag("journalComment").performTextInput(note)
            closeSoftKeyboard()
            compose.awaitTag("journalSave").performClick()
            compose.waitUntil(8_000) { dao.getJournalEntries(other).size == 1 }
            val key = "entry-${dao.getJournalEntries(other).single().id}"
            val tag = "journal-$key"
            awaitJournalClosed()
            compose.awaitTag(tag)
            row(key).assertTextContains(note)

            switchMode(scenario, R.string.card_switch_to_debts)
            history.performScrollToNode(hasTestTag("journalTab"))
            compose.onNodeWithTag("journalTab").assertTextContains(scenario.screenString(R.string.card_journal)).performClick()
            history.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertTextContains(note).performClick()
            compose.awaitTag("journalAmount").assertTextContains("350")
            compose.awaitTag("journalComment").assertTextContains(note)
            compose.onNodeWithContentDescription(scenario.screenString(R.string.cancel)).performClick()
            compose.onNodeWithTag("journalEntrySheet").assertDoesNotExist()
            assertEquals("DEBTS", dao.getHuman(other)?.cardMode)
            compose.onNodeWithContentDescription(scenario.screenString(R.string.back)).performClick()
            openPerson(other)
            history.performScrollToNode(hasTestTag("journalTab"))
            compose.onNodeWithTag("journalTab").assertIsSelected()
            history.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertTextContains(note).performClick()
            confirmJournalDelete(scenario)
            history.performScrollToNode(hasTestTag("debtHistoryTabs"))
            compose.onNodeWithTag("journalTab").assertDoesNotExist()
            assertTrue(dao.getJournalEntries(other).isEmpty())
        }
    }

    @SdkSuppress(minSdkVersion = 26)
    @Test fun amountBackgroundBlendsBetweenPlusAndMinusInBothDirections() {
        dao.updateCardMode(store, "JOURNAL")
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            openPerson(store)
            compose.awaitTag("addJournalEntry").performClick()
            val amount = compose.awaitTag("journalAmount")
            fun fieldColor() = amount.captureToImage().toPixelMap().let { it[it.width / 2, it.height - 5] }

            val clock = compose.mainClock
            val plus = fieldColor()
            clock.autoAdvance = false
            try {
                compose.onNodeWithTag("journalMinus").performClick()
                clock.advanceTimeBy(112)
                val towardMinus = fieldColor()
                clock.advanceTimeBy(240)
                val minus = fieldColor()
                assertNotEquals(plus, minus)
                assertNotEquals(plus, towardMinus)
                assertNotEquals(minus, towardMinus)

                compose.onNodeWithTag("journalPlus").performClick()
                clock.advanceTimeBy(112)
                val towardPlus = fieldColor()
                assertNotEquals(minus, towardPlus)
                assertNotEquals(plus, towardPlus)
                clock.advanceTimeBy(240)
                assertEquals(plus, fieldColor())
            } finally {
                clock.autoAdvance = true
            }
        }
    }
    @Test fun draftSurvivesRotationAndSavedModeSurvivesActivityRelaunch() {
        dao.updateCardMode(store, "JOURNAL")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(store)
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalAmount").performTextInput("12,5")
            closeSoftKeyboard()
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(10_000) {
                var landscape = false
                scenario.onActivity { landscape = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
                landscape
            }
            compose.awaitTag("journalAmount").assertTextContains("12,5")
            compose.awaitTag("journalPlus").assertIsSelected()
            compose.awaitTag("journalSave").assertIsDisplayed().performClick()
            awaitJournalClosed()
            compose.waitUntil(8_000) { dao.getJournalEntries(store).size == 1 }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            openPerson(store)
            compose.awaitTag("cardJournal").assertIsDisplayed()
            assertEquals("12.5".toBigDecimal(), dao.getJournalEntries(store).single().amount)
        }
    }

    @Test fun deletingJournalRowsKeepsMatchingIdsSeparateAndRecalculatesBalance() {
        dao.insertJournalEntry(JournalEntryData(early, store, (-9).toBigDecimal(), "2026-11-20",
            "DuplicateMemo", UUID.randomUUID().toString()))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            openPerson(store)
            switchMode(scenario, R.string.card_switch_to_journal)
            compose.awaitTag("cardJournal")
            balance(22191)
            compose.awaitTag("addJournalEntry").performClick()
            compose.awaitTag("journalSave")
            compose.onNodeWithTag("journalDelete").assertDoesNotExist()
            compose.onNodeWithContentDescription(scenario.screenString(R.string.cancel)).performClick()

            row("entry-$early").performClick()
            compose.awaitTag("journalDelete").scrollIntoViewIfNeeded().performClick()
            compose.awaitTag("journalDeleteConfirmation")
            compose.onNodeWithText(scenario.screenString(R.string.cancel)).performClick()
            compose.waitUntil(8_000) {
                compose.onAllNodesWithTag("journalDeleteConfirmation").fetchSemanticsNodes().isEmpty()
            }
            compose.awaitTag("journalComment").assertTextContains("DuplicateMemo")
            assertEquals(1, dao.getJournalEntries(store).size)
            confirmJournalDelete(scenario)
            balance(22200)
            compose.onNodeWithTag("journal-entry-$early").assertDoesNotExist()
            assertTrue(dao.getJournalEntries(store).isEmpty())

            row("debt-$early").performClick()
            confirmJournalDelete(scenario)
            compose.awaitTag("cardJournal").performScrollToIndex(0)
            balance(4200)
            assertTrue(dao.getAllDebtsById(store).none { it.id == early })
            assertEquals(4200.toBigDecimal(), dao.getHuman(store)?.sumDebt)
        }
    }

    private fun confirmJournalDelete(scenario: ActivityScenario<MainActivity>) {
        compose.awaitTag("journalDelete").scrollIntoViewIfNeeded().performClick()
        compose.awaitTag("journalDeleteConfirmation")
        compose.onNodeWithText(scenario.screenString(R.string.journal_entry_delete_question)).assertIsDisplayed()
        compose.onNode(hasText(scenario.screenString(R.string.delete)) and
            hasAnyAncestor(hasTestTag("journalDeleteConfirmation"))).performClick()
        awaitJournalClosed()
    }

    private fun awaitJournalClosed() {
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("journalEntrySheet").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun matchingIdsOpenTheRightEditorsAndKeepUnknownEarlyData() {
        val old = dao.getAllDebtsById(store).single { it.id == early }
            .copy(sum = "12.3456".toBigDecimal(), date = "unknown")
        dao.reviseDebt(old)
        dao.insertJournalEntry(JournalEntryData(early, store, (-9).toBigDecimal(), "2026-11-20",
            "Journal expense", UUID.randomUUID().toString()))
        dao.updateCardMode(store, "JOURNAL")

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            openPerson(store)
            row("debt-$early").assertTextContains("unknown").performClick()
            compose.awaitTag("journalComment").performTextReplacement("Early note")
            compose.awaitTag("journalSave").assertIsDisplayed().performClick()
            compose.waitUntil(8_000) { dao.getAllDebtsById(store).single { it.id == early }.info == "Early note" }
            awaitJournalClosed()
            val debt = dao.getAllDebtsById(store).single { it.id == early }
            assertEquals(old.sum, debt.sum)
            assertEquals(old.date, debt.date)

            row("entry-$early").assertTextContains("Journal expense").performClick()
            compose.awaitTag("journalMinus").assertIsSelected()
            compose.awaitTag("journalPlus").performClick()
            compose.awaitTag("journalAmount").performTextReplacement("3,25")
            compose.awaitTag("journalSave").assertIsDisplayed().performClick()
            compose.waitUntil(8_000) { dao.getJournalEntries(store).single().amount == "3.25".toBigDecimal() }
            assertEquals("2026-11-20", dao.getJournalEntries(store).single().day)
            assertEquals(debt, dao.getAllDebtsById(store).single { it.id == early })
        }
    }
}
