package com.breckneck.debtbook.debt

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.navigation.RouteResumed
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.screenAnimationsEnabled
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.hideKeyboardBeforeBack
import com.breckneck.debtbook.core.ui.routeIsVisible
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.settings.edgeSwipe
import com.breckneck.debtbook.settings.requirePredictiveGestures
import com.breckneck.deptbook.domain.util.DecimalInput
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.Debt
import entity.Human
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.math.BigDecimal

/** Fixtures belong to a disposable device. All navigation starts at the launcher destination. */
class BubbleDebtJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val dao = AppDataBase(context).appDao()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val old = prefs.all.toMap()
    private var fixtureCategory: Int? = null
    private val anna = 921001
    private val other = 921002
    private val euro = 921003
    private val today = LedgerDate.today()
    private lateinit var main: MainActivity
    private fun onActivity(action: (MainActivity) -> Unit) = inst.runOnMainSync { action(main) }

    @Before fun launch() {
        (context.applicationContext as App).onboarding.recordCreated(FirstEntrySection.FINANCES)
        val dark = InstrumentationRegistry.getArguments().getString("theme") == "dark"
        prefs.edit().putString("app_theme", if (dark) "DARK" else "LIGHT")
            .putBoolean("ads_disabled", true).putString("default_currency", "RUB")
            .putBoolean("pin_code_is_enabled", false).putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        for ((id, name, amount) in listOf(Triple(anna, "Анна", 12400), Triple(other, "Борис", 5900), Triple(euro, "Claire", 810))) {
            dao.insertHuman(Human(id, name, BigDecimal.ZERO, if (id == euro) "EUR" else "RUB"))
            dao.saveDebt(Debt(id, amount.toBigDecimal(), id, name, today, recordedAsLoan = true, dueDay = today))
        }
        inst.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        SystemClock.sleep(650)
        context.startActivity(requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val debtsTab = hasText(context.getString(R.string.debts)) and isSelectable()
        compose.waitUntil(30_000) {
            compose.onAllNodes(debtsTab).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNode(debtsTab).performClick()
        compose.awaitTag("addHumanButton")
        inst.runOnMainSync {
            main = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().single()
        }
    }

    @After fun clean() {
        if (::main.isInitialized) onActivity { it.finish() }
        fixtureCategory?.let { id ->
            dao.getAllFinanceCategories().firstOrNull { it.id == id }?.let(dao::deleteFinanceCategory)
        }
        for (id in listOf(anna, other, euro)) { dao.deleteDebtsByHumanId(id); dao.deleteHumanById(id) }
        prefs.edit().apply {
            for (key in listOf("app_theme", "ads_disabled", "default_currency", "pin_code_is_enabled",
                "debts_quantity_for_app_rate_dialog_show", "human_order_attribute", "human_order_by_increase")) {
                when (val value = old[key]) {
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    null -> remove(key)
                }
            }
        }.commit()
    }

    private fun text(value: String) = compose.onNodeWithText(value)
    private fun person() {
        val list = compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$anna"))
        val row = compose.onNodeWithTag("person-$anna")
        val overlap = row.fetchSemanticsNode().boundsInWindow.bottom -
            compose.awaitTag("addHumanButton").fetchSemanticsNode().boundsInWindow.top
        if (overlap > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap) }
        row.assertTextContains(context.getString(R.string.debt_today)).performClick()
        compose.awaitTag("personHistory")
    }
    private fun balance(expected: BigDecimal, signed: Boolean = false) {
        val label = expected.financeMoney("RUB", signed)
        compose.waitUntil(8000) { compose.onAllNodesWithText(label).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
    }
    private fun capture(name: String) {
        if (!name.startsWith("gesture-")) {
            compose.waitUntil(6000) { inst.uiAutomation.rootInActiveWindow?.packageName?.toString() == context.packageName }
            SystemClock.sleep(350)
        }
        val image = inst.uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "debt-$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
    private fun remainingAmount(id: Int, amount: BigDecimal, label: Int = R.string.debt_remaining_to_receive) {
        compose.record(id)
        val panel = hasAnyAncestor(hasTestTag("loanRemaining-$id"))
        compose.onNode(panel and hasText(context.getString(label)), useUnmergedTree = true).assertExists()
        compose.onNode(panel and hasText(amount.financeMoney("RUB")) and
            !SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).assertExists()
    }

    @Test fun personRowOpensHistoryFromItsChevron() {
        val rowTag = hasTestTag("person-$anna")
        compose.awaitTag("peopleList").performScrollToNode(rowTag)
        val row = compose.onNode(rowTag).assertIsDisplayed()
        compose.onNodeWithText("А", useUnmergedTree = true).assertIsDisplayed()
        row.assertHasClickAction().assert(!SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        capture("people-chevron")
        row.performTouchInput { click(centerRight - Offset(23.dp.toPx(), 0f)) }
        compose.awaitRoute("DebtPerson")
        val record = hasTestTag("record-$anna")
        compose.awaitTag("personHistory").performScrollToNode(record)
        compose.onNode(record).assertIsDisplayed()
    }

    @Test fun repeatedTapDuringPersonEntryOpensOneHistory() {
        compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$anna"))
        val onClick = requireNotNull(compose.onNodeWithTag("person-$anna")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            onClick()
            onClick()
        }
        compose.awaitTag("personHistory").assertIsDisplayed()
        pressBack()
        compose.awaitRoute("Debts")
    }

    @Test fun personBubbleStaysAsCloseToCenterAsItsWidthAllows() {
        val human = requireNotNull(dao.getHuman(anna))
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val back = compose.onNodeWithContentDescription(context.getString(R.string.back))
        val share = compose.onNodeWithTag("shareHumanButton")
        val manage = compose.onNodeWithContentDescription(context.getString(R.string.debt_manage))
        val gap = with(compose.density) { 8.dp.roundToPx() }

        val names = listOf(
            "Алексей" to "centered-person-bubble",
            "Анна Александровна Константинопольская" to "centered-person-bubble-long-name",
        )
        for ((name, screenshot) in names) {
            dao.updateHuman(human.copy(name = name))
            person()
            compose.awaitRoute("DebtPerson")
            val history = compose.awaitTag("personHistory").fetchSemanticsNode().boundsInWindow
            val bubble = compose.onNode(hasText(name) and heading)
                .assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            val backEdge = back.assertIsEnabled().fetchSemanticsNode().boundsInWindow.right + gap
            val shareEdge = share.assertIsEnabled().fetchSemanticsNode().boundsInWindow.left - gap
            assertTrue(backEdge <= bubble.left)
            assertTrue(bubble.right <= shareEdge)
            val halfWidth = bubble.width / 2f
            val expectedCenter = history.center.x.coerceIn(backEdge + halfWidth, shareEdge - halfWidth)
            assertEquals(expectedCenter, bubble.center.x, 1f)
            if (name == "Алексей" && with(compose.density) { fontScale == 1f && history.width.toDp() >= 320.dp }) {
                val textLayouts = mutableListOf<TextLayoutResult>()
                compose.onNode(hasText(name) and hasAnyAncestor(heading), useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
                assertEquals(1, textLayouts.single().lineCount)
            }
            manage.assertIsEnabled()
            capture(screenshot)
            back.performClick()
            compose.awaitRoute("Debts")
        }
    }

    @Test fun fractionalDebtWarnsBeforeSavingInYen() {
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitRoute("DebtForm")
        val amount = compose.awaitTag("debtSumEditText")
        amount.performTextReplacement("9,25")
        compose.onNodeWithContentDescription(context.getString(R.string.select_currency)).performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        compose.onNodeWithContentDescription(context.getString(R.string.search_currency)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("JPY")
        text(context.getString(R.string.jpy)).performClick()
        compose.awaitRoute("DebtForm")
        val warning = text(context.getString(R.string.currency_precision_amount, "JPY"))
        warning.assertIsDisplayed()
        val save = compose.awaitTag("setFinanceButton")
        save.assertIsNotEnabled()
        amount.assertTextContains("9,25")
        capture("currency-warning")
        amount.performTextReplacement("9,2")
        amount.assertTextContains("9,2")
        save.assertIsNotEnabled()
        amount.performTextReplacement("9")
        warning.assertDoesNotExist()
        save.assertIsEnabled()
    }

    @Test fun currencyScreenFiltersDebtsAndPreservesTheNewDebtDraft() {
        balance(18300.toBigDecimal(), signed = true)
        compose.onNode(hasText("RUB") and hasClickAction()).performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        text(context.getString(R.string.rub)).assertIsSelected()
        text(context.getString(R.string.usd)).assertDoesNotExist()
        text(context.getString(R.string.eur)).performClick()
        compose.awaitRoute("Debts")
        compose.awaitTag("peopleList").performScrollToNode(hasText("Claire"))
        text("Claire").assertIsDisplayed()
        text("Анна").assertDoesNotExist()

        compose.awaitTag("addHumanButton").performClick()
        compose.awaitRoute("DebtForm")
        compose.awaitTag("debtSumEditText").performTextReplacement("123")
        compose.awaitTag("humanNameEditText").performTextReplacement("Draft")
        closeSoftKeyboard()
        val currencyButton = compose.onNodeWithContentDescription(context.getString(R.string.select_currency))
        currencyButton.performScrollTo().performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        pressBack()
        compose.awaitRoute("DebtForm")
        compose.awaitTag("humanNameEditText").assertTextContains("Draft")
        compose.awaitTag("debtSumEditText").assertTextContains("123")
        currencyButton.performScrollTo().performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        text(context.getString(R.string.eur)).performClick()
        compose.awaitRoute("DebtForm")
        compose.awaitTag("humanNameEditText").assertTextContains("Draft")
        compose.awaitTag("debtSumEditText").assertTextContains("123")
        compose.onNode(hasText("EUR") and hasClickAction()).assertIsDisplayed()
        assertEquals("RUB", prefs.getString("default_currency", null))
    }

    private fun awaitCurrencyScreen() {
        val title = hasText(context.getString(R.string.select_currency))
        compose.waitUntil(8000) { compose.onAllNodes(title).fetchSemanticsNodes(false).isNotEmpty() }
    }

    @Test fun newDebtSuggestsAnExistingPersonAndKeepsTheirCurrency() {
        val peopleCount = dao.getAllHuman().size
        compose.awaitTag("addHumanButton").performClick()
        val name = compose.awaitTag("humanNameEditText")
        val contacts = compose.awaitTag("pickDebtContact").performScrollTo().assertIsDisplayed()
        assertEquals(
            name.fetchSemanticsNode().boundsInWindow.center.y,
            contacts.fetchSemanticsNode().boundsInWindow.center.y,
            2f,
        )
        name.performTextReplacement("clai")
        closeSoftKeyboard()
        val suggestion = compose.awaitTag("debtPerson-$euro").performScrollTo()
        val suggestions = compose.awaitTag("debtPersonSuggestions")
        compose.onNodeWithText("C", useUnmergedTree = true).assertIsDisplayed()
        val bounds = suggestions.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        try {
            suggestion.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(80)
            assertEquals(bounds, suggestions.fetchSemanticsNode().boundsInRoot)
            compose.mainClock.advanceTimeBy(180)
            suggestions.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        val currencyPicker = hasContentDescription(context.getString(R.string.select_currency))
        compose.waitUntil(8000) { compose.onAllNodes(currencyPicker).fetchSemanticsNodes().isEmpty() }
        text("Claire").assertExists()
        text("EUR").assertExists()
        compose.awaitTag("directionNegative").performScrollTo().performClick().assertIsSelected()
        compose.awaitTag("debtSumEditText").performTextReplacement("10")
        capture("existing-person-form")
        compose.awaitTag("setFinanceButton").performClick()
        compose.awaitRoute("DebtPerson")
        assertEquals(peopleCount, dao.getAllHuman().size)
        assertEquals(2, dao.getAllDebtsById(euro).size)
        assertEquals(0, dao.getHumanSumDebt(euro).compareTo(800.toBigDecimal()))
    }

    @Test fun ambiguousPersonErrorReturnsToNameAndHighlightsTheChoices() {
        val duplicate = 921004
        dao.insertHuman(Human(duplicate, "Анна", BigDecimal.ZERO, "RUB"))
        try {
            compose.awaitTag("addHumanButton").performClick()
            compose.awaitTag("humanNameEditText").performTextReplacement("Анна")
            compose.awaitTag("debtSumEditText").performTextReplacement("20")
            compose.awaitTag("setFinanceButton").performClick()
            val message = context.getString(R.string.debt_choose_matching_person)
            compose.waitUntil(8000) { compose.onAllNodesWithText(message).fetchSemanticsNodes(false).isNotEmpty() }
            text(message).assertIsDisplayed()
            compose.awaitTag("debtPersonSuggestions").assertIsDisplayed()
            compose.onNodeWithTag("pickDebtPhoto").assertDoesNotExist()
            capture("person-choice-error")
            compose.awaitTag("debtPerson-$duplicate").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntil(8000) {
                compose.onAllNodesWithTag("debtPersonSuggestions").fetchSemanticsNodes().isEmpty()
            }
            text(message).assertDoesNotExist()
            compose.awaitTag("setFinanceButton").performClick()
            compose.awaitRoute("DebtPerson")
            assertEquals(1, dao.getAllDebtsById(duplicate).size)
        } finally {
            dao.deleteDebtsByHumanId(duplicate)
            dao.deleteHumanById(duplicate)
        }
    }

    @Test fun saveShowsAmountAndNameErrorsBesideTheirFields() {
        val peopleCount = dao.getAllHuman().size
        compose.awaitTag("addHumanButton").performClick()
        val amount = compose.awaitTag("debtSumEditText")
        val name = compose.awaitTag("humanNameEditText")
        val save = compose.awaitTag("setFinanceButton")
        val hint = compose.onNodeWithTag("debtAmountError")
        val missingAmount = context.getString(R.string.debt_amount_required)
        val missingName = context.getString(R.string.debt_name_required)
        val zero = context.getString(R.string.zerodebt)
        fun fieldError(message: String) = SemanticsMatcher.expectValue(SemanticsProperties.Error, message)

        compose.awaitTag("createDebtDue").performScrollTo()
        save.performSemanticsAction(SemanticsActions.OnClick)
        amount.assertIsDisplayed().assert(fieldError(missingAmount))
        name.assert(fieldError(missingName))
        hint.assertIsDisplayed().assertTextEquals(missingAmount)
        assertTrue(hint.fetchSemanticsNode().boundsInWindow.top >= amount.fetchSemanticsNode().boundsInWindow.bottom)
        assertTrue(hint.fetchSemanticsNode().boundsInWindow.bottom <= name.fetchSemanticsNode().boundsInWindow.top)

        amount.performTextReplacement("0")
        save.performSemanticsAction(SemanticsActions.OnClick)
        amount.assert(fieldError(zero))
        hint.assertTextEquals(zero)
        capture("inline-amount-zero")

        amount.performTextReplacement("25")
        save.performSemanticsAction(SemanticsActions.OnClick)
        hint.assertDoesNotExist()
        name.assertIsDisplayed().assert(fieldError(missingName))
        assertEquals(peopleCount, dao.getAllHuman().size)

        name.performTextReplacement("Анна")
        name.assert(!fieldError(missingName))
        save.performSemanticsAction(SemanticsActions.OnClick)
        compose.awaitRoute("DebtPerson")
        assertEquals(peopleCount, dao.getAllHuman().size)
        assertEquals(2, dao.getAllDebtsById(anna).size)
    }

    @Test fun personHistoryScrollsBehindFooterAndRepaymentRemainsReachable() {
        repeat(8) { index ->
            dao.saveDebt(Debt(anna + 200 + index, 100.toBigDecimal(), anna, "Loan $index", today, recordedAsLoan = true))
        }
        person()
        val history = compose.awaitTag("personHistory")
        val add = compose.awaitTag("addDebtButton")
        assertTrue(history.fetchSemanticsNode().boundsInWindow.bottom > add.fetchSemanticsNode().boundsInWindow.bottom)

        history.performTouchInput { swipeUp() }
        capture("person-history-behind-footer")
        val repay = compose.onNodeWithTag("repay-$anna")
        history.performScrollToNode(hasTestTag("repay-$anna"))
        val overlap = repay.fetchSemanticsNode().boundsInWindow.bottom - add.fetchSemanticsNode().boundsInWindow.top
        if (overlap > 0f) history.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 16f) }
        assertTrue(repay.fetchSemanticsNode().boundsInWindow.bottom <= add.fetchSemanticsNode().boundsInWindow.top)
        repay.performClick()
        compose.awaitTag("repaymentAmountInput").assertIsDisplayed()
    }

    @Test fun personActionsAndHistoryFiltersStayAvailableAcrossNewDebt() {
        val borrowed = anna + 100
        val settled = anna + 101
        dao.saveDebt(Debt(borrowed, (-40).toBigDecimal(), anna, "Borrowed", today, recordedAsLoan = true))
        dao.saveDebt(Debt(settled, 50.toBigDecimal(), anna, "Settled", today, recordedAsLoan = true))
        dao.saveDebt(Debt(0, (-50).toBigDecimal(), anna, null, today, repaymentOfId = settled, operationId = "details-polish-payment"))
        person()
        fun control(tag: String): SemanticsNodeInteraction {
            compose.awaitTag("personHistory").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag)
        }
        val add = compose.awaitTag("addDebtButton").assertIsDisplayed()
        val manage = compose.onNodeWithContentDescription(context.getString(R.string.debt_manage)).assertIsDisplayed()
        val share = compose.awaitTag("shareHumanButton").assertIsDisplayed()
        assertEquals(manage.fetchSemanticsNode().boundsInWindow.center.y, share.fetchSemanticsNode().boundsInWindow.center.y, 2f)
        assertTrue(share.fetchSemanticsNode().boundsInWindow.center.x < manage.fetchSemanticsNode().boundsInWindow.center.x)
        assertTrue(add.fetchSemanticsNode().boundsInWindow.top > manage.fetchSemanticsNode().boundsInWindow.bottom)
        manage.performClick()
        text(context.getString(R.string.edit)).assertIsDisplayed()
        text(context.getString(R.string.debt_choose_photo)).assertDoesNotExist()
        text(context.getString(R.string.person_delete_action)).assertIsDisplayed()
        pressBack()

        val tabs = control("debtHistoryTabs").fetchSemanticsNode().boundsInWindow
        val sort = compose.onNodeWithTag("sortButton").fetchSemanticsNode().boundsInWindow
        assertTrue(tabs.right <= sort.left)
        assertEquals(tabs.center.y, sort.center.y, 2f)
        capture("history-tabs")
        control("settledDebtsTab").performClick().assertIsSelected()
        compose.record(settled).assertTextContains("Settled")
        add.performClick()
        compose.awaitRoute("DebtForm")
        pressBack()
        compose.awaitRoute("DebtPerson")
        control("settledDebtsTab").assertIsSelected()
        compose.record(settled).assertTextContains("Settled")
        compose.onNodeWithTag("personHistoryLoading").assertDoesNotExist()

        control("openDebtsTab").performClick().assertIsSelected()
        control("historyFilter-NEGATIVE").performClick()
        compose.record(borrowed).assertTextContains("Borrowed")
        compose.onNodeWithTag("record-$anna").assertDoesNotExist()
        control("sortButton").performClick()
        text(context.getString(R.string.debt_history_order)).assertIsDisplayed()
        val choice = text(context.getString(R.string.debt_order_amount_lowest)).scrollIntoViewIfNeeded()
        choice.performClick()
        text(context.getString(R.string.debt_history_order)).assertDoesNotExist()
        control("sortButton").performClick()
        text(context.getString(R.string.debt_order_amount_lowest)).scrollIntoViewIfNeeded().assertIsSelected()
        pressBack()

        add.performClick()
        val amount = compose.awaitTag("debtSumEditText")
        amount.performTextReplacement("25")
        amount.assertTextContains("25")
        compose.awaitTag("setFinanceButton").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        compose.awaitRoute("DebtPerson")
        val newId = dao.getAllDebtsById(anna).single { it.sum.compareTo(25.toBigDecimal()) == 0 }.id
        control("openDebtsTab").assertIsSelected()
        compose.record(newId).assertExists()
        assertEquals(0, dao.getHumanSumDebt(anna).compareTo(12385.toBigDecimal()))
    }

    @Test fun debtFormScrollDrawsBehindTheSaveButtonWhileTheKeyboardIsOpen() {
        compose.awaitTag("addHumanButton").performClick()
        val amount = compose.awaitTag("debtSumEditText").performClick()
        compose.waitUntil(10_000) {
            var imeVisible = false
            onActivity { imeVisible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
            imeVisible
        }
        val save = compose.awaitTag("setFinanceButton").assertIsDisplayed()
        val form = compose.awaitTag("debtFormScroll")
        assertTrue(form.fetchSemanticsNode().boundsInWindow.bottom > save.fetchSemanticsNode().boundsInWindow.bottom)
        val originalSaveBounds = save.fetchSemanticsNode().boundsInWindow
        form.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 160f) }
        assertEquals(originalSaveBounds, save.fetchSemanticsNode().boundsInWindow)
        capture("form-ime-edge")
        amount.performScrollTo().assertIsDisplayed()
        pressBack()
    }

    @Test fun earliestDeadlineUsesIndividualOpenLoansAcrossFilters() {
        val yesterday = com.breckneck.debtbook.debt.reminders.testDay(-1)
        val before = com.breckneck.debtbook.debt.reminders.testDay(-2)
        val opposite = other + 10
        dao.saveDebt(Debt(opposite, (-5900).toBigDecimal(), other, "Opposite", before, dueDay = yesterday))
        dao.saveDebt(Debt(other + 11, 10.toBigDecimal(), other, "Settled", before, dueDay = before))
        dao.saveDebt(Debt(0, (-10).toBigDecimal(), other, null, today, repaymentOfId = other + 11,
            operationId = "settled-deadline-test"))
        // Return from a real destination to refresh the list.
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitTag("setFinanceButton")
        pressBack()
        val list = compose.awaitTag("peopleList")
        for (label in listOf(R.string.show_negative, R.string.show_positive)) {
            val choice = hasText(context.getString(label)) and hasClickAction()
            list.performScrollToNode(choice)
            compose.onNode(choice).performClick()
            list.performScrollToNode(hasTestTag("person-$other"))
            compose.onNodeWithTag("person-$other").assertTextContains(0.toBigDecimal().financeMoney("RUB"))
                .assertTextContains(context.getString(R.string.debt_overdue, LedgerDate.display(yesterday)))
            list.performScrollToNode(hasText(12400.toBigDecimal().financeMoney("RUB", signed = true)))
        }
        list.performScrollToIndex(0)
        compose.onNodeWithContentDescription(context.getString(R.string.find_person)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Бор")
        compose.waitUntil(8000) { compose.onAllNodesWithTag("person-$anna").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("debtBalance").assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.clear_currency_search)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.close_currency_search)).performClick()
        balance(12400.toBigDecimal(), signed = true)
    }

    @Test fun orderSheetAppliesEachChoiceAndCanRememberIt() {
        balance(18300.toBigDecimal(), signed = true)
        val list = compose.awaitTag("peopleList")
        val orderButton = compose.onNodeWithTag("filterHumanButton")
        val sheetHeading = hasText(context.getString(R.string.people_order_title)) and hasAnyAncestor(isDialog())
        val sheetTitle = compose.onNode(sheetHeading)
        val older = compose.onNodeWithTag("person-$anna")
        val newer = compose.onNodeWithTag("person-$other")
        val rememberChoice = text(context.getString(R.string.remember_choice))
        val originalOrder = prefs.all.filterKeys { it.startsWith("human_order_") }
        for ((label, annaFirst) in listOf(
            R.string.people_order_newest to false,
            R.string.people_order_oldest to true,
            R.string.people_order_lowest_balance to false,
            R.string.people_order_highest_balance to true,
        )) {
            list.performScrollToIndex(0)
            orderButton.performClick()
            sheetTitle.assertIsDisplayed()
            if (label == R.string.people_order_highest_balance) rememberChoice.performClick()
            text(context.getString(label)).performClick()
            compose.waitUntil(8000) {
                compose.onAllNodes(sheetHeading).fetchSemanticsNodes(false).isEmpty()
            }
            list.performScrollToIndex(3)
            assertEquals(annaFirst, older.fetchSemanticsNode().boundsInWindow.top < newer.fetchSemanticsNode().boundsInWindow.top)
            if (label != R.string.people_order_highest_balance) {
                assertEquals(originalOrder, prefs.all.filterKeys { it.startsWith("human_order_") })
            }
        }
        assertEquals(false, prefs.all["human_order_by_increase"])
        list.performScrollToIndex(0)
        orderButton.performClick()
        text(context.getString(R.string.people_order_highest_balance)).assertIsSelected()
        capture("people-order")
        pressBack()
        sheetTitle.assertDoesNotExist()
    }

    @Test fun peopleAndCurrencySearchExpandAndCollapseAtTheTappedIcon() {
        balance(18300.toBigDecimal(), signed = true)
        fun checkSearch(label: Int, name: String) {
            val button = compose.onNode(hasContentDescription(context.getString(label)) and hasClickAction() and !hasSetTextAction())
            val origin = button.fetchSemanticsNode().boundsInWindow.center
            val field = compose.onNode(hasSetTextAction())
            val close = compose.onNodeWithContentDescription(context.getString(R.string.close_currency_search))
            fun checkAnchor(icon: SemanticsNodeInteraction = close) {
                val center = icon.fetchSemanticsNode().boundsInWindow.center
                assertEquals(origin.x, center.x, 1f)
                assertEquals(origin.y, center.y, 1f)
            }

            val animate = context.screenAnimationsEnabled()
            compose.mainClock.autoAdvance = false
            try {
                button.performSemanticsAction(SemanticsActions.OnClick)
                compose.mainClock.advanceTimeBy(128)
                field.assertIsFocused()
                checkAnchor()
                val opening = field.fetchSemanticsNode().boundsInWindow.center.x
                capture("$name-opening")
                compose.mainClock.advanceTimeBy(240)
                val expanded = field.fetchSemanticsNode().boundsInWindow.center.x
                if (animate) assertTrue(kotlin.math.abs(opening - origin.x) < kotlin.math.abs(expanded - origin.x))
                checkAnchor()
                capture("$name-open")
                close.performSemanticsAction(SemanticsActions.OnClick)
                compose.mainClock.advanceTimeBy(128)
                if (animate) {
                    checkAnchor(button)
                    val closing = field.fetchSemanticsNode().boundsInWindow.center.x
                    assertTrue(kotlin.math.abs(closing - origin.x) < kotlin.math.abs(expanded - origin.x))
                    capture("$name-closing")
                }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            fun tapIcon() = compose.onRoot().performTouchInput { click(origin) }
            repeat(2) {
                button.assertIsDisplayed()
                compose.mainClock.autoAdvance = false
                try {
                    tapIcon()
                    compose.mainClock.advanceTimeBy(80)
                    field.assertIsFocused().performTextInput("Mi")
                } finally {
                    compose.mainClock.autoAdvance = true
                }
                field.assertTextContains("Mi")
                tapIcon()
                field.assertTextEquals("")
                tapIcon()
            }
            button.assertIsDisplayed()
        }
        checkSearch(R.string.find_person, "people-search")
        compose.onNode(hasText("RUB") and hasClickAction()).performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        checkSearch(R.string.search_currency, "currency-search")
    }

    @Test fun searchReplacesTheHeaderAndRestoresTheBalanceOnBack() {
        balance(18300.toBigDecimal(), signed = true)
        val search = compose.onNodeWithContentDescription(context.getString(R.string.find_person))
        val searchCenter = search.fetchSemanticsNode().boundsInWindow.center
        val balanceCard = compose.onNodeWithTag("debtBalance")
        val originalHeight = balanceCard.fetchSemanticsNode().boundsInWindow.height
        search.performClick()
        val field = compose.onNode(hasContentDescription(context.getString(R.string.find_person)) and hasSetTextAction())
        field.assertIsFocused()
        val close = compose.onNodeWithContentDescription(context.getString(R.string.close_currency_search))
        val closeCenter = close.fetchSemanticsNode().boundsInWindow.center
        assertEquals(searchCenter.x, closeCenter.x, 1f)
        assertEquals(searchCenter.y, closeCenter.y, 1f)
        balanceCard.assertDoesNotExist()
        val tabs = compose.onNodeWithTag("bubbleBottomBar-debts")
        tabs.assertDoesNotExist()

        field.performTextReplacement("бОр")
        compose.waitUntil(8000) { compose.onAllNodesWithTag("person-$anna").fetchSemanticsNodes(false).isEmpty() }
        text("Борис").assertIsDisplayed()
        compose.onNodeWithTag("person-$other").assertHasClickAction()
            .assert(!SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        capture("people-search")

        fun imeVisible(): Boolean {
            var visible = false
            onActivity {
                visible = ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            return visible
        }
        compose.waitUntil(8000, ::imeVisible)
        pressBack()
        compose.waitUntil(8000) { !imeVisible() }
        field.assertTextContains("бОр")
        pressBack()
        search.assertIsDisplayed()
        tabs.assertIsDisplayed()
        assertEquals(originalHeight, balanceCard.fetchSemanticsNode().boundsInWindow.height, 1f)
        balance(18300.toBigDecimal(), signed = true)
    }

    @Test fun searchFindsPeopleAcrossCurrenciesAndOpensTheirHistory() {
        balance(18300.toBigDecimal(), signed = true)
        val negative = hasText(context.getString(R.string.show_negative)) and isSelectable()
        compose.awaitTag("peopleList").performScrollToNode(negative)
        compose.onNode(negative).performClick().assertIsSelected()
        text("Claire").assertDoesNotExist()

        compose.onNodeWithContentDescription(context.getString(R.string.find_person)).performClick()
        text(context.getString(R.string.show_all)).assertIsSelected()
        val claire = compose.awaitTag("person-$euro").assertTextContains(810.toBigDecimal().financeMoney("EUR", signed = true))
        text("Борис").assertIsDisplayed()

        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement(" cLaI ")
        compose.waitUntil(8000) { compose.onAllNodesWithText("Борис").fetchSemanticsNodes(false).isEmpty() }
        claire.assertIsDisplayed().performClick()
        compose.awaitRoute("DebtPerson")
        compose.awaitTag("personBalanceCard")
        compose.onNode(hasAnyAncestor(hasTestTag("personBalanceCard")) and hasText("EUR", substring = true))
            .assertIsDisplayed()
        pressBack()
        compose.awaitRoute("Debts")
        field.assertTextContains(" cLaI ")
        claire.assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.clear_currency_search)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.close_currency_search)).performClick()
        compose.onNode(hasText("RUB") and hasClickAction()).assertIsDisplayed()
        compose.onNode(negative).assertIsSelected()
        text("Claire").assertDoesNotExist()
    }

    @Test fun annaRepaymentAndUndoUpdateWholeCurrency() {
        balance(18300.toBigDecimal(), signed = true)
        capture("list")
        person()
        remainingAmount(anna, 12400.toBigDecimal())
        text(context.getString(R.string.debt_today)).performClick()
        compose.onNodeWithTag("dueSaveButton").assertExists()
        compose.onNodeWithTag("dueCancelButton").performClick()
        compose.onNodeWithTag("debtDueSheet").assertDoesNotExist()
        compose.onNodeWithTag("personHistory").performScrollToNode(hasTestTag("repay-$anna"))
        compose.onNodeWithTag("repay-$anna").performClick()
        compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("2400")
        text(context.getString(R.string.debt_after_repayment, 10000.toBigDecimal().financeMoney("RUB"))).assertExists()
        compose.onNodeWithTag("repaymentSaveButton").performClick()
        compose.waitUntil(8000) { dao.getAllDebtsById(anna).size == 2 }
        remainingAmount(anna, 10000.toBigDecimal())
        capture("partial")
        pressBack()
        compose.awaitRoute("Debts")
        compose.awaitTag("peopleList").performScrollToIndex(0)
        balance(15900.toBigDecimal(), signed = true)
        person()
        val payment = dao.getAllDebtsById(anna).single { it.repaymentOfId == anna }
        compose.record(payment.id).performClick()
        compose.awaitTag("deleteButton").performClick()
        compose.onNode(hasText(context.getString(R.string.repayment_delete)) and hasClickAction()).performClick()
        compose.waitUntil(8000) { dao.getAllDebtsById(anna).any { it.cancelled } }
        remainingAmount(anna, 12400.toBigDecimal())
        compose.onNodeWithTag("record-${payment.id}").assertDoesNotExist()
        capture("undone")
        pressBack()
        compose.awaitRoute("Debts")
        compose.awaitTag("peopleList").performScrollToIndex(0)
        balance(18300.toBigDecimal(), signed = true)
        compose.onNode(hasText("RUB") and hasClickAction()).performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        text(context.getString(R.string.eur)).performClick()
        compose.awaitTag("peopleList").performScrollToNode(hasText("Claire"))
        compose.onNodeWithTag("person-$euro").assertTextContains("Claire")
        compose.onNodeWithTag("person-$anna").assertDoesNotExist()
        assertEquals(0, dao.getHumanSumDebt(euro).compareTo(810.toBigDecimal()))
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitTag("setFinanceButton")
        text("RUB").assertIsDisplayed()
    }

    @Test fun balanceAndLoanColorsFollowTheirOwnDirections() {
        val dark = InstrumentationRegistry.getArguments().getString("theme") == "dark"
        val incoming = if (dark) 0xFF314E39.toInt() else 0xFFDBEDCD.toInt()
        val outgoing = if (dark) 0xFF333234.toInt() else 0xFFF6ECE8.toInt()
        val neutral = if (dark) 0xFF29343B.toInt() else 0xFFE7EBEE.toInt()
        fun checkFill(tag: String, expected: Int) {
            val node = compose.onNodeWithTag(tag, useUnmergedTree = true)
            node.performScrollTo().assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInWindow
            val screen = IntArray(2)
            val window = IntArray(2)
            onActivity {
                it.window.decorView.getLocationOnScreen(screen)
                it.window.decorView.getLocationInWindow(window)
            }
            val x = (bounds.left + bounds.width * .8f).toInt() + screen[0] - window[0]
            val y = bounds.center.y.toInt() + screen[1] - window[1]
            // UiAutomation can sample the visible screen on API 23 as well.
            val screenshot = inst.uiAutomation.takeScreenshot()
            try {
                assertEquals(tag, expected, screenshot.getPixel(x, y))
            } finally {
                screenshot.recycle()
            }
        }
        fun checkBalance(label: Int, amount: BigDecimal, expectedColor: Int) {
            // A longer history can open with its first loan visible and the balance offscreen.
            compose.awaitTag("addDebtButton")
            compose.awaitTag("personHistory").performScrollToIndex(0)
            compose.awaitTag("personBalanceCard").assertIsDisplayed()
            val panel = hasAnyAncestor(hasTestTag("personBalanceCard"))
            compose.onNode(panel and hasText(context.getString(label) + " · RUB"), useUnmergedTree = true).assertExists()
            compose.onNode(panel and hasText(amount.financeMoney("RUB")) and
                !SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).assertExists()
            checkFill("personBalanceCard", expectedColor)
        }

        person()
        checkBalance(R.string.show_positive, 12400.toBigDecimal(), incoming)
        pressBack()
        val borrowed = anna + 100
        dao.saveDebt(Debt(borrowed, (-12400).toBigDecimal(), anna, "Borrowed", today, recordedAsLoan = true))
        person()
        checkBalance(R.string.debt_person_balance, 0.toBigDecimal(), neutral)
        pressBack()
        dao.saveDebt(Debt(borrowed + 1, (-2500).toBigDecimal(), anna, null, today, recordedAsLoan = true))
        person()
        checkBalance(R.string.show_negative, 2500.toBigDecimal(), outgoing)
        capture("balance-debit")
        remainingAmount(anna, 12400.toBigDecimal())
        checkFill("loanRemaining-$anna", incoming)
        capture("remaining-credit")
        remainingAmount(borrowed, 12400.toBigDecimal(), R.string.debt_remaining_to_repay)
        checkFill("loanRemaining-$borrowed", outgoing)
        capture("remaining-debit")
    }

    @Test fun earlyOnlyCardKeepsItsCommentAndBalanceUntilDeletionIsConfirmed() {
        val note = "Earlier transfer"
        val opening = BigDecimal("7.89")
        val entry = dao.getAllDebtsById(euro).single().copy(recordedAsLoan = false, dueDay = null, info = note)
        dao.updateDebt(entry)
        dao.updateHuman(requireNotNull(dao.getHuman(euro)).copy(openingAdjustment = opening, sumDebt = opening + entry.sum))

        text("RUB").performClick()
        compose.awaitRoute("Currencies")
        awaitCurrencyScreen()
        text(context.getString(R.string.eur)).performClick()
        compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$euro"))
        compose.onNodeWithTag("person-$euro").performClick()
        compose.awaitTag("journalTab").assertIsSelected()
        val adjustment = context.getString(R.string.opening_adjustment, opening.financeMoney("EUR", signed = true))
        text(adjustment).assertExists()
        compose.record(entry.id).assertTextContains(note).assertTextContains(LedgerDate.display(today)).performClick()
        compose.awaitTag("editButton").performClick()
        compose.awaitTag("debtInfoEditText").performScrollTo().performTextReplacement("Receipt")
        compose.awaitTag("setFinanceButton").performClick()
        compose.record(entry.id).assertTextContains("Receipt").performClick()
        compose.onNodeWithTag("deleteButton").performClick()
        text(context.getString(R.string.journal_entry_delete_question)).assertExists()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.cancel))).performClick()
        compose.awaitTag("debtActionsCancel").performClick()
        compose.record(entry.id).assertTextContains("Receipt").performClick()
        compose.onNodeWithTag("deleteButton").performClick()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.delete))).performClick()
        compose.awaitTag("emptyDebtsLayout").assertTextContains(context.getString(R.string.no_open_debts))
        compose.onNodeWithTag("journalTab").assertDoesNotExist()
        assertEquals(0, dao.getHumanSumDebt(euro).compareTo(opening))
    }

    @Test fun exactLegacyBalanceSurvivesFullRepaymentAndRename() {
        val principal = BigDecimal("12.3456")
        val opening = BigDecimal("7.89")
        dao.updateDebt(dao.getAllDebtsById(anna).single().copy(sum = principal))
        dao.updateHuman(requireNotNull(dao.getHuman(anna)).copy(openingAdjustment = opening, sumDebt = opening + principal))
        person()
        balance(opening + principal)
        remainingAmount(anna, principal)
        compose.onNodeWithTag("personHistory").performScrollToNode(hasTestTag("repay-$anna"))
        compose.onNodeWithTag("repay-$anna").assertIsDisplayed().performClick()
        compose.awaitTag("repaymentFullButton").scrollIntoViewIfNeeded().performClick()
        compose.onNodeWithTag("repaymentAmountInput").assertTextContains(DecimalInput.format(principal, currency = "RUB"))
        compose.onNodeWithTag("repaymentSaveButton").performClick()
        compose.waitUntil(8000) { dao.getAllDebtsById(anna).size == 2 }
        compose.awaitTag("personHistory").performScrollToIndex(0)
        balance(opening)
        assertEquals(0, dao.getAllDebtsById(anna).single { it.repaymentOfId == anna }.sum.compareTo(-principal))
        fun manage(action: Int) {
            val trigger = hasContentDescription(context.getString(R.string.debt_manage)) and hasClickAction()
            compose.waitUntil(8000) { compose.onAllNodes(trigger).fetchSemanticsNodes(false).size == 1 }
            compose.onNode(trigger).performClick()
            text(context.getString(action)).performClick()
        }
        manage(R.string.edit)
        compose.awaitRoute("EditDebtPerson")
        compose.awaitTag("editDebtPersonName").performTextReplacement("Cancel this change")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("DebtPerson")
        assertEquals("Анна", dao.getHuman(anna)?.name)
        manage(R.string.edit)
        val nameField = compose.awaitTag("editDebtPersonName")
        capture("person-edit")
        nameField.performTextReplacement("Anna QA")
        compose.onNodeWithText("AQ", useUnmergedTree = true).assertExists()
        compose.awaitTag("saveDebtPerson").performSemanticsAction(SemanticsActions.OnClick)
        compose.awaitRoute("DebtPerson")
        compose.waitUntil(8000) { dao.getHuman(anna)?.name == "Anna QA" }
        val renamedTitle = compose.onNode(hasText("Anna QA") and !hasSetTextAction())
        compose.waitUntil(8000) { renamedTitle.isDisplayed() }
        compose.onNodeWithText("AQ", useUnmergedTree = true).assertIsDisplayed()
        manage(R.string.person_delete_action)
        compose.awaitTag("personDeleteSheet").assertIsDisplayed()
        text(context.getString(R.string.person_delete_title, "Anna QA")).assertIsDisplayed()
        capture("person-delete")
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.cancel))).performClick()
        compose.waitUntil(8000) { compose.onAllNodesWithTag("personDeleteSheet").fetchSemanticsNodes(false).isEmpty() }
        assertNotNull(dao.getHuman(anna))
        manage(R.string.person_delete_action)
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.delete))).performClick()
        compose.awaitTag("addHumanButton")
        assertNull(dao.getHuman(anna))
        assertTrue(dao.getAllDebtsById(anna).isEmpty())
    }

    @Test fun deletesLoanAndItsPaymentsAfterConfirmation() {
        val sibling = anna + 200
        dao.saveDebt(Debt(sibling, 500.toBigDecimal(), anna, "Other loan", today, recordedAsLoan = true))
        dao.saveDebt(Debt(0, (-400).toBigDecimal(), anna, null, today,
            repaymentOfId = anna, operationId = "cascade-current-payment"))
        dao.saveDebt(Debt(0, (-100).toBigDecimal(), anna, null, today,
            repaymentOfId = anna, operationId = "cascade-cancelled"))
        dao.removeDebt(dao.getAllDebtsById(anna).first { it.operationId == "cascade-cancelled" })
        person()
        fun confirmation() {
            compose.record(anna).performClick()
            compose.awaitTag("deleteButton").performScrollTo().performClick()
            text(context.getString(R.string.debt_delete_with_repayments_question)).assertIsDisplayed()
        }
        confirmation()
        capture("delete-with-repayments")
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.cancel))).performClick()
        compose.awaitTag("debtActionsCancel").performClick()
        assertEquals(4, dao.getAllDebtsById(anna).size)
        confirmation()
        compose.onNode(hasClickAction() and hasText(context.getString(R.string.delete))).performClick()
        compose.waitUntil(8000) { dao.getAllDebtsById(anna).map { it.id } == listOf(sibling) }
        compose.record(sibling).assertTextContains("Other loan")
        assertEquals(0, 500.toBigDecimal().compareTo(dao.getHumanSumDebt(anna)))
    }

    @Test fun rootTabIndicatorSlidesAndActionsKeepTheirBottomEndAnchor() {
        if (dao.getAllFinances().isEmpty()) {
            val id = dao.insertFinanceCategory(entity.FinanceCategoryData(
                0, "Tab alignment", util.FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
            )).toInt()
            fixtureCategory = id
            dao.insertFinance(entity.FinanceData(0, BigDecimal.TEN, java.util.Date(), null, id, "RUB", today))
        }
        fun indicator(destination: String) = compose.onNode(
            hasTestTag("bottomTabIndicator") and hasAnyAncestor(hasTestTag("bubbleBottomBar-$destination")),
            useUnmergedTree = true,
        )
        val originalIndicator = indicator("debts").fetchSemanticsNode()
        val original = originalIndicator.boundsInWindow.center.x
        val debtTabCenter = compose.awaitTag("bottomTab-debts").fetchSemanticsNode().boundsInWindow.center.x
        val financeTabCenter = compose.awaitTag("bottomTab-finances").fetchSemanticsNode().boundsInWindow.center.x
        assertEquals(debtTabCenter, original, 2f)
        val debt = compose.awaitTag("addHumanButton").fetchSemanticsNode().boundsInWindow
        fun title(label: Int): SemanticsNodeInteraction {
            val title = hasTestTag("bubbleRootTitle") and hasText(context.getString(label))
            compose.waitUntil(8000) { compose.onAllNodes(title).fetchSemanticsNodes(false).size == 1 }
            return compose.onNode(title).assertIsDisplayed()
        }
        val debtTitle = title(R.string.debts).fetchSemanticsNode().boundsInWindow
        val debtBalance = compose.awaitTag("debtBalance").fetchSemanticsNode().boundsInWindow
        capture("root-title-debts")
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("bottomTab-finances").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(80)
            compose.awaitTag("bubbleBottomBar-finances")
            val movingIndicator = indicator("finances").fetchSemanticsNode()
            assertEquals("The same indicator should move between tabs", originalIndicator.id, movingIndicator.id)
            val halfway = movingIndicator.boundsInWindow.center.x
            compose.mainClock.advanceTimeBy(320)
            val end = indicator("finances").fetchSemanticsNode().boundsInWindow.center.x
            assertEquals(financeTabCenter, end, 2f)
            assertTrue("Indicator position $original → $halfway → $end",
                minOf(original, end) < halfway && halfway < maxOf(original, end))
        } finally {
            compose.mainClock.autoAdvance = true
        }
        val finance = compose.awaitTag("addFinanceButton").fetchSemanticsNode().boundsInWindow
        val financeTitle = title(R.string.finances).fetchSemanticsNode().boundsInWindow
        val financeBalance = compose.awaitTag("financeBalance").fetchSemanticsNode().boundsInWindow
        assertEquals(debtBalance.top, financeBalance.top, 2f)
        capture("root-title-finance")
        compose.awaitTag("bottomTab-goals").performClick()
        compose.awaitRoute("Goals")
        val goal = compose.awaitTag("addGoalButton").fetchSemanticsNode().boundsInWindow
        val goalsTitle = title(R.string.goals).fetchSemanticsNode().boundsInWindow
        capture("root-title-goals")
        for (bounds in listOf(finance, goal)) {
            assertEquals(debt.right, bounds.right, 2f)
            assertEquals(debt.bottom, bounds.bottom, 2f)
        }
        compose.awaitTag("bottomTab-settings").performClick()
        compose.awaitRoute("Settings")
        val settingsTitle = title(R.string.settings).fetchSemanticsNode().boundsInWindow
        capture("root-title-settings")
        for (bounds in listOf(financeTitle, goalsTitle, settingsTitle)) {
            assertEquals(debtTitle.left, bounds.left, 2f)
            assertEquals(debtTitle.top, bounds.top, 2f)
            assertEquals(debtTitle.height, bounds.height, 2f)
        }
    }

    @Test fun talkBackCanFocusDebtActions() {
        Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 24)
        val configured = android.provider.Settings.Secure.getString(context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        Assume.assumeTrue(configured.contains("talkback", ignoreCase = true))
        val reader = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        compose.waitUntil(10000) {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .any { it.id.contains("talkback", ignoreCase = true) }
        }
        fun accessibleButton(label: String): AccessibilityNodeInfo {
            var target: AccessibilityNodeInfo? = null
            compose.waitUntil(8000) {
                fun AccessibilityNodeInfo.findLabel(): AccessibilityNodeInfo? {
                    if (isVisibleToUser && (text?.contains(label) == true || contentDescription?.contains(label) == true)) return this
                    for (index in 0 until childCount) getChild(index)?.findLabel()?.let { return it }
                    return null
                }
                val match = reader.rootInActiveWindow?.findLabel()
                target = generateSequence(match) { it.parent }.firstOrNull { it.isClickable }
                target != null
            }
            return requireNotNull(target)
        }
        fun focus(label: String) {
            val button = accessibleButton(label)
            assertTrue(button.isAccessibilityFocused || button.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS))
            compose.waitUntil(5000) {
                button.refresh() && button.isAccessibilityFocused
            }
        }

        compose.awaitTag("peopleList").performScrollToNode(hasTestTag("person-$anna"))
        assertTrue(accessibleButton("Анна").performAction(AccessibilityNodeInfo.ACTION_CLICK))
        compose.awaitTag("personHistory").performScrollToNode(hasTestTag("repay-$anna"))
        focus(context.getString(R.string.debt_repay))
        assertTrue(accessibleButton(context.getString(R.string.newdebt)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        compose.awaitTag("setFinanceButton")
        focus(context.getString(R.string.debt_save))
    }

    @Test fun formKeyboardAndFourTabs() {
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitTag("debtSumEditText").performClick().performTextReplacement("42")
        var keyboardTop = 0
        compose.waitUntil(8000) {
            onActivity {
                val decor = it.window.decorView
                val insets = ViewCompat.getRootWindowInsets(decor)!!
                if (insets.isVisible(WindowInsetsCompat.Type.ime())) keyboardTop = decor.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
            keyboardTop > 0
        }
        SystemClock.sleep(350)
        val save = compose.onNodeWithTag("setFinanceButton").assertIsDisplayed()
        assertTrue(save.fetchSemanticsNode().boundsInWindow.bottom <= keyboardTop + 1)
        capture("keyboard")
        pressBack()
        pressBack()
        compose.awaitTag("addHumanButton")
        compose.awaitTag("bottomTab-finances").performClick()
        compose.awaitRoute("Finances")
        compose.onNode(hasText(context.getString(R.string.expenses)) and hasClickAction()).performClick()
        compose.awaitTag("addFinanceButton").performClick()
        compose.awaitRoute("FinanceForm")
        returnFromForm()
        compose.awaitRoute("Finances")

        compose.awaitTag("bottomTab-goals").performClick()
        compose.awaitRoute("Goals")
        compose.awaitTag("addGoalButton").performClick()
        compose.awaitRoute("GoalForm")
        returnFromForm()
        compose.awaitRoute("Goals")

        compose.awaitTag("bottomTab-settings").performClick()
        compose.awaitRoute("Settings")
        // Scroll the next tile into view so the floating tab bar cannot intercept the tap.
        compose.onNode(hasText(context.getString(R.string.pin_code_lock)) and hasClickAction()).performScrollTo()
        compose.onNode(hasText(context.getString(R.string.synchronization)) and hasClickAction())
            .performScrollTo().performClick()
        compose.awaitRoute("Backup")
        returnFromForm()
        compose.awaitRoute("Settings")
        compose.openDebts()
        compose.awaitTag("addHumanButton").assertIsDisplayed()
    }

    private fun returnFromForm() {
        compose.hideKeyboardBeforeBack(main.window)
        pressBack()
    }

    @Test fun repeatedFinanceTapDuringFormEntryOpensOneForm() {
        compose.awaitTag("bottomTab-finances").performClick()
        compose.awaitRoute("Finances")
        compose.onNode(hasText(context.getString(R.string.expenses)) and hasClickAction()).performClick()
        val center = compose.awaitTag("addFinanceButton").assertIsDisplayed().fetchSemanticsNode().boundsInWindow.center
        onActivity { activity ->
            val decor = activity.window.decorView
            val origin = IntArray(2).also(decor::getLocationInWindow)
            fun tap() {
                val down = SystemClock.uptimeMillis()
                for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                        center.x - origin[0], center.y - origin[1], 0)
                    try {
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        decor.dispatchTouchEvent(event)
                    } finally {
                        event.recycle()
                    }
                }
            }
            tap()
            tap()
        }
        compose.awaitRoute("FinanceForm")
        returnFromForm()
        compose.awaitRoute("Finances")
    }

    @Test fun debtAndFinanceFormsDrawDuringPushAndPop() {
        Assume.assumeTrue("System animator scale is disabled", context.screenAnimationsEnabled())

        fun checkForm(form: String, previous: String, open: () -> Unit) {
            val width = compose.onNodeWithTag(previous).fetchSemanticsNode().boundsInRoot.width
            compose.mainClock.autoAdvance = false
            try {
                open()
                compose.mainClock.advanceTimeBy(112)
                val incoming = compose.onNodeWithTag(form).fetchSemanticsNode().boundsInRoot.left
                assertTrue("Incoming form is between its start and end positions",
                    incoming > 0f && incoming < width * .3f)
                compose.mainClock.advanceTimeBy(80)
                val entering = compose.onNodeWithTag(form).fetchSemanticsNode().boundsInRoot.left
                assertTrue("The form keeps moving towards the origin", entering > 0f && entering < incoming)
                compose.mainClock.advanceTimeBy(270)
                returnFromForm()
                compose.mainClock.advanceTimeBy(120)
                val leaving = compose.onNodeWithTag(form).fetchSemanticsNode().boundsInRoot.left
                assertTrue("Outgoing form has a horizontal offset", leaving > 0f)
                compose.mainClock.advanceTimeBy(80)
                val outgoing = compose.onNodeWithTag(form).fetchSemanticsNode().boundsInRoot.left
                assertTrue("The form slides across the screen", outgoing > leaving && outgoing > width * .3f)
                assertTrue(compose.routeIsVisible(previous))
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.awaitRoute(previous)
        }

        checkForm("DebtForm", "Debts") { compose.awaitTag("addHumanButton").performClick() }
        person()
        checkForm("DebtForm", "DebtPerson") { compose.awaitTag("addDebtButton").performClick() }
        pressBack()
        compose.awaitRoute("Debts")
        compose.awaitTag("bottomTab-finances").performClick()
        compose.awaitRoute("Finances")
        compose.onNode(hasText(context.getString(R.string.expenses)) and hasClickAction()).performClick()
        checkForm("FinanceForm", "Finances") { compose.awaitTag("addFinanceButton").performClick() }
    }

    @Test fun bottomTabsStayWithTheMainScreenDuringPushAndPop() {
        Assume.assumeTrue("System animator scale is disabled", context.screenAnimationsEnabled())
        compose.awaitRoute("Debts")
        val bar = hasTestTag("bubbleBottomBar-debts")
        val originalBar = compose.onNode(bar).fetchSemanticsNode().boundsInWindow
        val originalAction = compose.onNodeWithTag("addHumanButton").fetchSemanticsNode().boundsInWindow

        fun assertPanelInRootLayer() {
            compose.onAllNodes(bar, useUnmergedTree = true).assertCountEquals(1)
            val panel = compose.onNode(bar and hasAnyAncestor(hasTestTag("Debts")), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInWindow
            val action = compose.onNodeWithTag("addHumanButton").fetchSemanticsNode().boundsInWindow
            assertEquals(originalBar.top, panel.top, 2f)
            assertEquals(originalBar.bottom, panel.bottom, 2f)
            assertEquals(originalAction.bottom, action.bottom, 2f)
        }

        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("addHumanButton").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(112)
            assertTrue(compose.onNodeWithTag("DebtForm").fetchSemanticsNode().boundsInRoot.left > 0f)
            assertPanelInRootLayer()

            compose.mainClock.advanceTimeBy(350)
            compose.onNode(bar).assertDoesNotExist()
            pressBack()
            compose.mainClock.advanceTimeBy(112)
            assertTrue(compose.onNodeWithTag("DebtForm").fetchSemanticsNode().boundsInRoot.left > 0f)
            assertPanelInRootLayer()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.awaitRoute("Debts")
        compose.onNode(bar).assertIsDisplayed()
    }

    @Test fun personTransitionFinishesWhileHistoryIsStillLoading() {
        Assume.assumeTrue("System animator scale is disabled", context.screenAnimationsEnabled())
        compose.awaitRoute("Debts")
        val row = compose.awaitTag("person-$anna")
        val openHistory = requireNotNull(row.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        val width = compose.onNodeWithTag("Debts").fetchSemanticsNode().boundsInRoot.width
        val database = AppDataBase(context).openHelper.writableDatabase
        database.beginTransactionNonExclusive()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { openHistory() }
            val history = compose.onNodeWithTag("DebtPerson")
            compose.waitUntil(5_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.onAllNodesWithTag("DebtPerson").fetchSemanticsNodes(false).isNotEmpty()
            }
            compose.mainClock.advanceTimeBy(80)
            val moving = history.fetchSemanticsNode().boundsInRoot.left
            assertTrue("History starts moving without waiting for the database", moving > 0f && moving < width * .3f)
            compose.onNodeWithTag("personHistoryLoading").assertDoesNotExist()

            compose.mainClock.advanceTimeBy(288)
            compose.onNode(hasTestTag("DebtPerson") and SemanticsMatcher.expectValue(RouteResumed, true))
                .assertIsDisplayed()
            compose.onNodeWithTag("personHistoryLoading").assertIsDisplayed()
            compose.onNodeWithTag("personBalanceCard").assertDoesNotExist()
        } finally {
            database.endTransaction()
            compose.mainClock.autoAdvance = true
        }
        compose.awaitRoute("DebtPerson")
        compose.awaitTag("personBalanceCard").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("Debts")
    }

    @Test fun predictiveFormBackToPersonListAndLauncher() {
        requirePredictiveGestures(context)
        person()
        compose.awaitTag("addDebtButton").performClick()
        compose.awaitTag("debtSumEditText").performTextReplacement("123")
        compose.onNodeWithTag("debtInfoEditText").performScrollTo().performTextReplacement("Draft")
        compose.hideKeyboardBeforeBack(main.window)
        compose.awaitRoute("DebtForm")
        fun swipe(cancel: Boolean, previous: String) {
            inst.edgeSwipe(cancel) {
                capture("gesture-$previous-$cancel")
                assertTrue("Back preview", compose.routeIsVisible(previous))
            }
            SystemClock.sleep(450)
        }
        swipe(true, "DebtPerson")
        compose.awaitRoute("DebtForm")
        compose.awaitTag("debtSumEditText").assertTextContains("123")
        compose.onNodeWithTag("debtInfoEditText").assertTextContains("Draft")
        assertEquals(1, dao.getAllDebtsById(anna).size)
        swipe(false, "DebtPerson")
        compose.awaitRoute("DebtPerson")
        compose.onNode(hasText("Анна") and hasClickAction().not()).assertExists()
        swipe(false, "Debts")
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitRoute("DebtForm")
        swipe(false, "Debts")
        compose.awaitRoute("Debts")
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            inst.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
        val launcher = shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
            .trim().lineSequence().last().substringBefore('/')
        SystemClock.sleep(600)
        inst.edgeSwipe(false) { capture("gesture-home") }
        compose.waitUntil(10000) { inst.uiAutomation.rootInActiveWindow?.packageName?.toString() == launcher }
    }
}
