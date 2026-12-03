package com.breckneck.debtbook.debt

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.debt.main.signedMoney
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import com.breckneck.deptbook.domain.util.MoneyDisplay
import database.AppDataBase
import database.DatabaseMigrations
import entity.Debt
import entity.Human
import java.io.File
import java.math.BigDecimal
import java.util.Locale
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Uses test fixtures in the database of a disposable device. */
class DebtBalanceReleaseTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val old = prefs.all
    private val personId = 924100
    private val realAdjustmentId = 924101
    private val tinyId = 924102
    private val currency = "USD"
    private val day = "2024-02-05"

    @Before fun settings() {
        prefs.edit().putBoolean("pin_code_is_enabled", false).putBoolean("ads_disabled", true)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).putString("default_currency", currency).commit()
    }

    @After fun cleanup() {
        for (id in listOf(personId, realAdjustmentId, tinyId)) {
            dao.deleteDebtsByHumanId(id)
            dao.deleteHumanById(id)
        }
        prefs.edit().apply {
            for (key in listOf("pin_code_is_enabled", "ads_disabled", "debts_quantity_for_app_rate_dialog_show", "default_currency")) {
                when (val value = old[key]) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    null -> remove(key)
                }
            }
        }.commit()
    }

    @Test fun room5BalancesDisplayRoundoffWithoutLosingHistoryOrSubCentDebt() {
        val databaseName = "aftersum-release-room5"
        val credit = "57.21".toBigDecimal()
        val debit = "-12.34".toBigDecimal()
        val storedTotal = BigDecimal.valueOf(credit.toDouble() + debit.toDouble())
        val adjustment = storedTotal - credit - debit
        val tiny = "0.001".toBigDecimal()
        val originalDate = "5 февр. 2024 г."
        val oldCreditId = 924110
        val oldDebitId = 924111
        val realCreditId = 924112
        val tinyLoanId = 924113
        context.deleteDatabase(databaseName)
        try {
            val path = context.getDatabasePath(databaseName).apply { parentFile!!.mkdirs() }
            SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                db.execSQL("CREATE TABLE Human (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, sumDebt REAL NOT NULL, currency TEXT NOT NULL)")
                db.execSQL("CREATE TABLE Debt (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sum REAL NOT NULL, idHuman INTEGER NOT NULL, info TEXT, date TEXT NOT NULL)")
                db.execSQL("INSERT INTO Human VALUES (?, 'Legacy transfers', ?, 'USD')", arrayOf<Any>(personId, storedTotal.toDouble()))
                db.execSQL("INSERT INTO Human VALUES (?, 'Opening amount', 65.10, 'USD')", arrayOf(realAdjustmentId))
                db.execSQL("INSERT INTO Human VALUES (?, 'Fractional loan', 0.001, 'USD')", arrayOf(tinyId))
                db.execSQL("INSERT INTO Debt VALUES (?, 57.21, ?, 'Old credit', ?)", arrayOf<Any>(oldCreditId, personId, originalDate))
                db.execSQL("INSERT INTO Debt VALUES (?, -12.34, ?, 'Old debit', '2024-02-06')", arrayOf(oldDebitId, personId))
                db.execSQL("INSERT INTO Debt VALUES (?, 57.21, ?, 'Real adjustment', '2024-02-05')", arrayOf(realCreditId, realAdjustmentId))
                db.execSQL("INSERT INTO Debt VALUES (?, 0.001, ?, 'Fractional loan', '2024-02-05')", arrayOf(tinyLoanId, tinyId))
                db.version = 5
            }
            fun open(): AppDataBase = Room.databaseBuilder(context, AppDataBase::class.java, databaseName)
                .addMigrations(*DatabaseMigrations.ALL).build()
            open().use { db ->
                assertEquals(0, db.appDao().getHumanSumDebt(personId).compareTo(BigDecimal("44.870000000000005")))
            }
            open().use { db ->
                val source = db.appDao()
                val person = requireNotNull(source.getHuman(personId))
                assertEquals(0, person.openingAdjustment.compareTo(adjustment))
                val migratedRows = source.getAllDebtsById(personId).sortedBy { it.id }
                assertEquals(listOf(oldCreditId, oldDebitId), migratedRows.map { it.id })
                assertEquals(listOf(personId, personId), migratedRows.map { it.idHuman })
                assertEquals(listOf(null, null), migratedRows.map { it.repaymentOfId })
                assertEquals(listOf(credit, debit), migratedRows.map { it.sum })
                assertEquals(listOf(day, "2024-02-06"), migratedRows.map { it.date })
                assertEquals(listOf(originalDate, "2024-02-06"), migratedRows.map { it.legacyDate })
                assertEquals(listOf("Old credit", "Old debit"), migratedRows.map { it.info })
                // Exercise the persisted migrated fixture through the app's normal debts route.
                dao.insertAllHumans(source.getAllHuman())
                dao.insertAllDebts(source.getAllDebts())
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
        // A due date records the known loan purpose of a migrated row.
        dao.setDebtDueDate(tinyLoanId, "2099-01-01", null, null, System.currentTimeMillis())
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            personRow(personId).assertTextContains((credit + debit).signedMoney(currency)).performClick()
            assertBalance(credit + debit)
            compose.onNodeWithText(adjustmentLabel(adjustment)).assertDoesNotExist()
            compose.awaitTag("journalTab").assertIsSelected()
            compose.record(oldCreditId).assertTextContains("Old credit").assertTextContains(credit.signedMoney(currency))
                .assertTextContains(LedgerDate.display(day))
            compose.record(oldDebitId).assertTextContains("Old debit").assertTextContains(debit.signedMoney(currency))
                .assertTextContains(LedgerDate.display("2024-02-06"))
            backToList()
            personRow(realAdjustmentId).performClick()
            assertBalance(BigDecimal("65.10"))
            compose.onNodeWithText(adjustmentLabel(BigDecimal("7.89"))).assertIsDisplayed()
            backToList()
            personRow(tinyId).performClick()
            assertBalance(tiny)
            compose.awaitTag("openDebtsTab").assertIsSelected()
            compose.awaitTag("personHistory").performScrollToNode(hasTestTag("repay-$tinyLoanId"))
            compose.onNodeWithTag("repay-$tinyLoanId").assertIsEnabled().performClick()
            compose.awaitTag("repaymentFullButton").performClick()
            compose.onNodeWithTag("repaymentAmountInput").assertTextContains(DecimalInput.format(tiny, currency = currency))
            compose.onNodeWithTag("repaymentSaveButton").performClick()
            compose.waitUntil(12_000) { dao.getAllDebtsById(tinyId).any { it.repaymentOfId == tinyLoanId } }
            assertEquals(0, dao.getAllDebtsById(tinyId).single { it.repaymentOfId == tinyLoanId }.sum.compareTo(-tiny))
        }
        assertEquals(0, dao.getHumanSumDebt(personId).compareTo(storedTotal))
        assertEquals(0, dao.getHumanSumDebt(tinyId).signum())
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            personRow(tinyId).performClick()
            assertBalance(BigDecimal.ZERO)
            compose.awaitTag("settledDebtsTab").performClick()
            compose.record(tinyLoanId).assertTextContains(context.getString(R.string.repayment_closed))
        }
    }

    @Test fun longBalanceAndNameFitInListSearchAndPersonCard() {
        val name = "Aria Wide"
        val first = "999999999999999999.99".toBigDecimal()
        val second = "0.02".toBigDecimal()
        val total = first + second
        val rowTag = "person-$personId"
        dao.insertHuman(Human(personId, name, BigDecimal.ZERO, currency))
        dao.saveDebt(Debt(924110, first, personId, null, day, recordedAsLoan = true))
        dao.saveDebt(Debt(924111, second, personId, null, day, recordedAsLoan = true))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.openDebts()
            personRow(personId)
            capture("wide-list")
            assertTextFits(rowTag, name)
            assertTextFits(rowTag, total.signedMoney(currency))
            compose.onNodeWithContentDescription(context.getString(R.string.find_person)).performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("Aria")
            closeSoftKeyboard()
            val row = personRow(personId)
            capture("wide-search")
            assertTextFits(rowTag, name)
            assertTextFits(rowTag, total.signedMoney(currency))
            row.performTouchInput { click(centerRight - Offset(23.dp.toPx(), 0f)) }
            assertBalance(total)
            capture("wide-person")
        }
        assertEquals(0, dao.getHumanSumDebt(personId).compareTo(total))
    }

    @Test fun historyTabsKeepReadableLabelsSelectionAndSorting() {
        for ((id, hasEarlyEntries) in listOf(personId to false, realAdjustmentId to true)) {
            dao.insertHuman(Human(id, "History $id", BigDecimal.ZERO, currency))
            dao.saveDebt(Debt(id, BigDecimal.TEN, id, null, day, recordedAsLoan = true))
            if (hasEarlyEntries) dao.saveDebt(Debt(id + 10, BigDecimal.ONE, id, "Early record", day))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openDebts()
                personRow(id).performClick()
                compose.awaitRoute("DebtPerson")
                val history = compose.awaitTag("personHistory")
                val tabs = buildList {
                    add("openDebtsTab" to R.string.open_debts)
                    add("settledDebtsTab" to R.string.settled_debts)
                    if (hasEarlyEntries) add("journalTab" to R.string.card_journal)
                }
                history.performScrollToNode(hasTestTag("debtHistoryTabs"))
                val screenshot = "tabs-${tabs.size}-${Locale.getDefault().language}"
                capture(screenshot)
                fun visibleTab(tag: String) = compose.awaitTag(tag).performScrollTo()
                val tabRow = compose.onNodeWithTag("debtHistoryTabs")
                val tabTops = tabs.map { (tag, _) ->
                    val top = visibleTab(tag).assertIsDisplayed().fetchSemanticsNode().boundsInWindow.top
                    top - tabRow.fetchSemanticsNode().boundsInWindow.top
                }
                assertTrue("Tabs should share one horizontal row: $tabTops", tabTops.max() - tabTops.min() <= 1f)
                for ((tag, textId) in tabs) {
                    visibleTab(tag)
                    val label = context.getString(textId)
                    val layout = assertTextFits(tag, label)
                    for (line in 0 until layout.lineCount - 1) {
                        val end = layout.getLineEnd(line, visibleEnd = true)
                        assertTrue("Word split in $label", label.getOrNull(end)?.isWhitespace() == true)
                    }
                }
                if (!hasEarlyEntries) compose.onNodeWithTag("journalTab").assertDoesNotExist()
                visibleTab("openDebtsTab").assertIsSelected()
                val sort = compose.onNodeWithTag("sortButton").assertIsEnabled().assertIsDisplayed()
                val sortBounds = sort.fetchSemanticsNode().boundsInWindow
                val tabBounds = tabRow.fetchSemanticsNode().boundsInWindow
                val beside = sortBounds.left >= tabBounds.right && sortBounds.center.y in tabBounds.top..tabBounds.bottom
                val below = sortBounds.top >= tabBounds.bottom
                assertTrue("Sort button should be beside or below the tabs", beside || below)
                when (InstrumentationRegistry.getArguments().getString("sortPlacement")) {
                    "beside" -> assertTrue("Sort should fit beside ${tabs.size} tabs", beside)
                    "below" -> if (hasEarlyEntries) assertTrue("Sort should move below three tabs", below)
                }
                sort.performClick()
                compose.onNodeWithText(context.getString(R.string.debt_history_order)).assertIsDisplayed()
                pressBack()
                compose.awaitTag("sortButton").assertIsEnabled()
                visibleTab("settledDebtsTab").performClick().assertIsSelected()
                val selected = if (hasEarlyEntries) {
                    visibleTab("journalTab").performClick().assertIsSelected()
                    "journalTab"
                } else "settledDebtsTab"
                scenario.recreate()
                compose.awaitRoute("DebtPerson")
                compose.awaitTag("personHistory").performScrollToNode(hasTestTag(selected))
                compose.onNodeWithTag(selected).assertIsSelected().assertIsDisplayed()
                capture("$screenshot-selected")
                visibleTab("openDebtsTab").performClick().assertIsSelected()
            }
        }
    }

    private fun assertTextFits(container: String, label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag(container)), useUnmergedTree = true)
            .assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().also { layout ->
            // Plain Text recreates the semantics paragraph at the parent's max width, so
            // compare the width of each visible line with the measured size of the Text node.
            assertFalse("$label is taller than ${layout.size.height}px", layout.didOverflowHeight)
            assertTrue("No lines for $label", layout.lineCount > 0)
            assertEquals("Incomplete text for $label", label.length, layout.getLineEnd(layout.lineCount - 1))
            for (line in 0 until layout.lineCount) {
                val width = layout.getLineRight(line) - layout.getLineLeft(line)
                assertTrue("$label needs ${width}px, allocated ${layout.size.width}px", width <= layout.size.width + 1f)
                assertFalse("Ellipsis in $label", layout.isLineEllipsized(line))
            }
        }
    }

    private fun assertBalance(amount: BigDecimal) {
        compose.awaitRoute("DebtPerson")
        compose.awaitTag("personBalanceCard")
        compose.onNode(hasAnyAncestor(hasTestTag("personBalanceCard")) and hasText(amount.financeMoney(currency)))
            .assertIsDisplayed()
    }

    private fun adjustmentLabel(amount: BigDecimal) = context.getString(
        R.string.opening_adjustment, "+${MoneyDisplay.formatExact(amount, currency)}", currency,
    )

    private fun personRow(id: Int): SemanticsNodeInteraction {
        val list = compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$id"))
        val row = compose.onNodeWithTag("person-$id")
        compose.onAllNodesWithTag("addHumanButton").fetchSemanticsNodes().singleOrNull()?.let { action ->
            val overlap = row.fetchSemanticsNode().boundsInWindow.bottom - action.boundsInWindow.top
            if (overlap > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 8f) }
        }
        return row.assertIsDisplayed()
    }

    private fun backToList() {
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("Debts")
    }

    private fun capture(label: String) {
        compose.waitForIdle()
        val filename = "aftersum-$label-${context.resources.configuration.screenWidthDp}dp-${compose.density.fontScale}.png"
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: run {
            Log.w("DebtBalanceReleaseTest", "Screenshot unavailable for $filename")
            return
        }
        File(context.getExternalFilesDir(null), filename).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}

private inline fun <T> AppDataBase.use(block: (AppDataBase) -> T): T = try { block(this) } finally { close() }
