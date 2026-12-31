package com.breckneck.debtbook.debt

import com.breckneck.debtbook.core.ui.awaitRoute
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.debt.main.signedMoney
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.testing.resetFirstRun
import com.breckneck.deptbook.domain.model.AppDataLists
import com.breckneck.deptbook.domain.model.HumanDomain
import database.AppDataBase
import org.junit.Assert.*
import org.junit.Test
import repository.AppDataRepositoryImpl
import java.math.BigDecimal

/** Run on a disposable AVD: temporarily replaces the database and restores it afterwards. */
class DebtRefreshScreenTest {
    @get:org.junit.Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repo = AppDataRepositoryImpl(context)
    private val empty = AppDataLists(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    private val progressIndicator = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and
            hasAnyAncestor(hasTestTag("peopleList")),
    )
    private fun await(condition: () -> Boolean) {
        compose.waitUntil(15_000, condition)
    }
    @Test fun firstEmptyDebtVisitShowsNoBalanceOrProgressWhileLoading() {
        val original = repo.getAllAppData()
        val database = AppDataBase(context).openHelper.writableDatabase
        try {
            repo.replaceAllAppData(empty)
            resetFirstRun(context)
            database.beginTransactionNonExclusive()
            ActivityScenario.launch(MainActivity::class.java).use {
                try {
                    compose.openDebts()
                    compose.awaitTag("bubbleRootTitle").assertIsDisplayed()
                    val observeThrough = SystemClock.elapsedRealtime() + 500
                    compose.waitUntil(5_000) {
                        progressIndicator.assertDoesNotExist()
                        compose.onNodeWithTag("debtBalance").assertDoesNotExist()
                        SystemClock.elapsedRealtime() >= observeThrough
                    }
                } finally {
                    database.endTransaction()
                }
                val hint = compose.onNodeWithText(context.getString(R.string.first_entry_debt_title))
                await { hint.isDisplayed() }
                compose.onNodeWithTag("debtBalance").assertDoesNotExist()
            }
        } finally {
            if (database.inTransaction()) database.endTransaction()
            repo.replaceAllAppData(original)
        }
    }

    @Test fun emptyCurrencyOffersOpenLoansWithoutChangingDefaultOrDuplicatingEvents() {
        val original = repo.getAllAppData()
        val app = context as App
        val analytics = app.entryAnalytics
        val events = mutableListOf<String>()
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val currency = prefs.getString("default_currency", null)
        try {
            prefs.edit().putString("default_currency", "USD").commit()
            app.onboarding.recordCreated(FirstEntrySection.DEBTS)
            app.entryAnalytics = EntryAnalytics(true) { name, params ->
                if (params == mapOf("screen" to "debts", "action" to "show_other_currency")) events += name
            }
            val person = HumanDomain(990001, "Rita Vale", BigDecimal("849.95"), "EUR", BigDecimal.ZERO)
            val loan = DebtDomain(1, BigDecimal("1250.75"), person.id, null, "2026-12-26", recordedAsLoan = true)
            val payment = DebtDomain(2, BigDecimal("-400.80"), person.id, null, "2026-12-28",
                repaymentOfId = loan.id, operationId = "currency-test-payment")
            repo.replaceAllAppData(empty.copy(humanList = listOf(person), debtList = listOf(loan, payment)))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openDebts()
                val shortcut = compose.onNodeWithTag("openLoans-EUR")
                await { shortcut.isDisplayed() }
                shortcut.assertTextContains("1")
                assertEquals(listOf("action_shown"), events)
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                compose.onNode(hasText(context.getString(R.string.show_negative)) and hasClickAction()).performClick()
                await { !shortcut.isDisplayed() }
                compose.onNode(hasText(context.getString(R.string.show_positive)) and hasClickAction()).performClick()
                await { shortcut.isDisplayed() }
                assertEquals(listOf("action_shown"), events)
                compose.awaitTag("bottomTab-settings").performClick()
                compose.awaitRoute("Settings")
                compose.openDebts()
                await { shortcut.isDisplayed() && events.size >= 2 }
                shortcut.performTouchInput { click() }
                compose.awaitTag("person-${person.id}").assertTextContains(person.sumDebt.signedMoney("EUR"))
                shortcut.assertDoesNotExist()
                assertEquals("USD", prefs.getString("default_currency", null))
                assertEquals(listOf("action_shown", "action_shown", "action_pressed"), events)
            }
        } finally {
            app.entryAnalytics = analytics
            prefs.edit().putString("default_currency", currency).commit()
            repo.replaceAllAppData(original)
        }
    }

    @Test fun emptyListThenCreateThenReplaceThenEmptyRefreshWithoutRestart() {
        val original = repo.getAllAppData()
        val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
        val pin = prefs.getBoolean("pin_code_is_enabled", false)
        val ads = prefs.getBoolean("ads_disabled", false)
        val rate = prefs.getInt("debts_quantity_for_app_rate_dialog_show", 0)
        val currency = prefs.getString("default_currency", null)
        prefs.edit().putBoolean("pin_code_is_enabled", false).putBoolean("ads_disabled", true)
            .putString("default_currency", "EUR")
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        val database = AppDataBase(context).openHelper.writableDatabase
        try {
            repo.replaceAllAppData(empty)
            (context as App).onboarding.recordCreated(FirstEntrySection.DEBTS)
            // Hold the writer used by DebtViewModel's read transaction until the first layout is visible.
            database.beginTransactionNonExclusive()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openDebts()
                val title = compose.awaitTag("bubbleRootTitle").assertIsDisplayed()
                val titleTop = title.fetchSemanticsNode().boundsInWindow.top
                compose.onNodeWithTag("debtBalance").assertDoesNotExist()
                database.endTransaction()
                await { compose.onNodeWithText(context.getString(R.string.first_entry_debt_title)).isDisplayed() }
                assertEquals(titleTop, title.fetchSemanticsNode().boundsInWindow.top, 0f)
                compose.awaitTag("addHumanButton").performClick()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                compose.awaitTag("humanNameEditText").performTextReplacement("Refresh test")
                compose.awaitTag("debtSumEditText").performTextReplacement("123.45")
                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitRoute("DebtPerson")
                androidx.test.espresso.Espresso.pressBack()
                await { compose.onNodeWithText("Refresh test").isDisplayed() }

                fun replaceAndResume(data: AppDataLists) {
                    // RefreshOnStart observes ON_START, so stop the activity before replacing the book.
                    scenario.moveToState(Lifecycle.State.CREATED)
                    repo.replaceAllAppData(data)
                    scenario.moveToState(Lifecycle.State.RESUMED)
                }
                replaceAndResume(empty.copy(humanList = listOf(HumanDomain(990001, "Replaced data", BigDecimal.TEN, "EUR"))))
                await { compose.onNodeWithText("Replaced data").isDisplayed() }
                replaceAndResume(empty)
                await { compose.onNodeWithText(context.getString(R.string.first_entry_debt_title)).isDisplayed() }
                compose.onNodeWithText(context.getString(R.string.first_entry_add_tip)).assertDoesNotExist()
                replaceAndResume(empty.copy(humanList = listOf(HumanDomain(990002, "After empty", BigDecimal.ONE, "EUR"))))
                await { compose.onNodeWithText("After empty").isDisplayed() }
                compose.onNodeWithContentDescription(context.getString(R.string.find_person)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("absent")
                await { compose.onNodeWithText(context.getString(R.string.debt_empty_search)).isDisplayed() }
                replaceAndResume(empty.copy(humanList = listOf(HumanDomain(990003, "Absent match", BigDecimal.ONE, "EUR"))))
                await { compose.onNodeWithText("Absent match").isDisplayed() }
            }
        } finally {
            if (database.inTransaction()) database.endTransaction()
            repo.replaceAllAppData(original)
            prefs.edit().putBoolean("pin_code_is_enabled", pin).putBoolean("ads_disabled", ads)
                .putInt("debts_quantity_for_app_rate_dialog_show", rate).putString("default_currency", currency).commit()
        }
    }
}
