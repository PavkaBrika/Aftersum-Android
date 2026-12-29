package com.breckneck.debtbook.finance

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.LocaleManager
import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.app.EntryAction
import com.breckneck.debtbook.app.EntryAnalytics
import com.breckneck.debtbook.app.EntrySource
import com.breckneck.debtbook.app.EntryType
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.InterstitialPolicy
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.onboarding.FirstEntrySection
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.hideKeyboardBeforeBack
import com.breckneck.debtbook.core.ui.routeIsVisible
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.finance.main.ExpenseShortcut
import com.breckneck.debtbook.finance.main.FINANCE_FEED_INTERVAL
import com.breckneck.debtbook.finance.main.FinancePeriod
import com.breckneck.debtbook.finance.main.LAST_FINANCE_ENTRY_DIRECTION
import com.breckneck.debtbook.finance.main.label
import com.breckneck.debtbook.finance.main.weekPickerLabel
import com.breckneck.debtbook.settings.edgeSwipe
import com.breckneck.debtbook.settings.requirePredictiveGestures
import com.breckneck.debtbook.testing.recreateLauncherActivity
import com.breckneck.deptbook.domain.util.FinanceInterval
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.ExpenseLimitData
import entity.FinanceCategoryData
import entity.FinanceData
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Assume.assumeFalse
import util.FinanceCategoryStateData

class FinanceFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val books = "Книги"
    private val note = "Finance QA"
    private val prefsBefore = prefs.all
    private val existingCategories = dao.getAllFinanceCategories().map { it.id }
    private val originalEntries = dao.getAllFinances().map { it.id }
    private var baselineEntries = originalEntries

    @Before fun openFinance() {
        (context.applicationContext as App).onboarding.recordCreated(FirstEntrySection.FINANCES)
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, "Past expenses fixture", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA, archived = true,
        )).toInt()
        val day = "2000-01-01"
        dao.insertFinance(FinanceData(
            0, 1.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)), null, category, "RUB", day,
        ))
        baselineEntries = dao.getAllFinances().map { it.id }
        val theme = if (InstrumentationRegistry.getArguments().getString("theme") == "dark") "DARK" else "LIGHT"
        prefs.edit().putBoolean("ads_disabled", true).putBoolean("pin_code_is_enabled", false)
            .putString("app_theme", theme).putString("finance_currency", "RUB")
            .putString(FINANCE_FEED_INTERVAL, FinanceInterval.DAY.name).remove(LAST_FINANCE_ENTRY_DIRECTION)
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val tab = hasTestTag("bottomTab-finances") and hasClickAction()
        compose.waitUntil(20000) {
            compose.onAllNodes(hasTestTag("Finances") or tab)
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        if (!compose.routeIsVisible("Finances")) node(tab).performClick()
        compose.awaitRoute("Finances")
        awaitText("0".toBigDecimal().financeMoney("RUB"))
        node(hasText(str(R.string.finance_all)) and isSelected())
    }

    @After fun cleanup() {
        com.breckneck.debtbook.testing.finishLauncherActivities()
        dao.getAllFinanceCategories().filter { it.id !in existingCategories }.forEach(dao::deleteFinanceCategory)
        kotlinx.coroutines.runBlocking {
            dao.getAllFinances().filter { it.id !in originalEntries }.forEach { dao.deleteFinance(it) }
        }
        val editor = prefs.edit()
        for (key in listOf(
            "ads_disabled", "pin_code_is_enabled", "app_theme", "finance_currency", "debts_quantity_for_app_rate_dialog_show",
            FINANCE_FEED_INTERVAL, LAST_FINANCE_ENTRY_DIRECTION,
        )) {
            when (val old = prefsBefore[key]) {
                is String -> editor.putString(key, old)
                is Boolean -> editor.putBoolean(key, old)
                is Int -> editor.putInt(key, old)
                null -> editor.remove(key)
            }
        }
        editor.commit()
    }

    private fun addSearchEntry(name: String, icon: Int, day: String, amount: Int, currency: String, note: String,
            archived: Boolean = false, type: FinanceCategoryStateData = FinanceCategoryStateData.EXPENSE) {
        val id = dao.insertFinanceCategory(FinanceCategoryData(
            0, name, type, if (archived) "#F3D4BA" else "#BFE4D7", icon, archived = archived,
        )).toInt()
        dao.insertFinance(FinanceData(0, amount.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
            note, id, currency, day))
    }

    private fun searchShot(name: String) {
        compose.waitForIdle()
        instrumentation.waitForIdleSync()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("search-$name")
    }

    private fun searchButton(): SemanticsNodeInteraction {
        val button = node(hasContentDescription(str(R.string.operation_search)))
        // A reminder offer can collapse the header on a short display.
        if (!button.isDisplayed()) compose.onNodeWithTag("Finances").performTouchInput { swipeDown() }
        return button.assertIsDisplayed()
    }

    private val searchList get() = node(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("EntrySearch")))
    private val allCurrencies get() = hasText(str(R.string.operation_all_currencies))
    private fun showCount(count: Int) {
        node(hasText(context.resources.getQuantityString(R.plurals.operation_matches, count, count))).assertIsDisplayed()
    }

    private fun chooseSearchCurrency(label: String, count: Int) {
        val option = hasText(label, substring = true) and hasText(count.toString()) and isSelectable()
        val list = hasScrollToIndexAction() and hasAnyDescendant(isSelectable())
        // Compact sheets expose the choices directly, without a scroll action.
        if (!compose.onNode(option).isDisplayed()) node(list).performScrollToNode(option)
        node(option).assertIsDisplayed().performClick()
        compose.waitUntil(8000) { compose.onAllNodes(option).fetchSemanticsNodes().isEmpty() }
    }

    private fun addSearchExamples() {
        val today = LedgerDate.today()
        val week = FinancePeriod(FinanceInterval.DAY, today)
        addSearchEntry("Кафе", 0x2615, week.shifted(-30).day, 590, "RUB", "Обед с коллегами", archived = true)
        addSearchEntry("Транспорт", 0x1F695, week.shifted(-10).day, 420, "RUB", "Такси в студию")
        addSearchEntry("Транспорт", 0x1F695, week.shifted(-7).day, 780, "RUB", "Такси домой")
        addSearchEntry("Заказы", 0x1F4BC, today, 25000, "RUB", "Съёмка в студии", type = FinanceCategoryStateData.INCOME)
        addSearchEntry("Продукты", 0x1F951, today, 1850, "RUB", "На неделю")
        addSearchEntry("Кафе", 0x2615, today, 960, "RUB", "Обед в студии")
    }

    @Test fun quickWordsFindOlderMatchesAndRecentEntriesRefreshAfterEditing() {
        addSearchExamples()
        val search = searchButton()
        val tap = search.fetchSemanticsNode().boundsInRoot.center
        search.performTouchInput { click() }
        compose.awaitRoute("EntrySearch")
        compose.onNodeWithText(str(R.string.operation_search)).assertDoesNotExist()
        node(hasText(str(R.string.operation_scope))).assertIsDisplayed()
        val close = node(hasContentDescription(str(R.string.close_currency_search))).fetchSemanticsNode().boundsInRoot
        if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            assertEquals(tap.x, close.center.x, 1f)
            assertTrue(close.contains(tap))
        }
        val field = hasSetTextAction()
        node(field and isFocused())
        node(hasText("Обед") and hasClickAction()).assertIsDisplayed()
        searchShot("words-ime")
        compose.hideKeyboardBeforeBack(activity { it.window })
        node(hasText(str(R.string.operation_recent))).assertIsDisplayed()
        node(hasText("Обед в студии") and hasClickAction()).assertIsDisplayed()
        node(hasText("Съёмка") and hasClickAction()).assertIsDisplayed()
        val fifth = hasText("Такси в студию") and hasClickAction()
        if (!compose.onNode(fifth).isDisplayed()) {
            searchList.performScrollToNode(fifth)
            node(fifth).assertIsDisplayed()
            searchList.performScrollToIndex(0)
        }
        compose.onNodeWithText("Обед с коллегами").assertDoesNotExist()
        searchShot("words")
        node(hasText("Обед") and hasClickAction()).performClick()
        showCount(2)
        node(field and hasText("Обед")).assertIsNotFocused()
        compose.onNodeWithText(str(R.string.operation_recent)).assertDoesNotExist()
        val older = hasText("Обед с коллегами") and hasClickAction()
        node(older and hasText(str(R.string.csv_archived_category), substring = true)).assertIsDisplayed()
        val text = node(older).fetchSemanticsNode().config[SemanticsProperties.Text]
            .single { it.text == "Обед с коллегами" }
        assertTrue(text.spanStyles.any { it.start == 0 && it.end == 4 && it.item.background.isSpecified })
        searchShot("word-matches")
        desc(R.string.clear_currency_search)
        node(field and isFocused()).performTextReplacement("без совпадений")
        awaitText(str(R.string.operation_no_match))
        node(hasText("Такси") and hasClickAction()).performClick()
        showCount(2)
        node(field and hasText("Такси")).assertIsNotFocused()
        compose.waitUntil(8000) {
            activity { ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == false }
        }
        desc(R.string.clear_currency_search)
        compose.hideKeyboardBeforeBack(activity { it.window })
        node(hasText("Съёмка в студии") and hasClickAction()).performClick()
        act(R.string.finance_edit_entry)
        compose.awaitRoute("FinanceForm")
        input(R.string.comment, "Фотосессия на выезде")
        act(R.string.finance_save_entry)
        compose.awaitRoute("EntrySearch")
        node(hasText("Фотосессия на выезде") and hasClickAction()).assertIsDisplayed()
        node(field).assertTextEquals("")
        compose.onNodeWithText("Съёмка в студии").assertDoesNotExist()
        desc(R.string.close_currency_search)
        compose.awaitRoute("Finances")
    }

    @Test fun searchReportsOnlyVisibleActionsAndNeverIncludesUserText() {
        addSearchExamples()
        val app = context.applicationContext as App
        val original = app.entryAnalytics
        val events = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        app.entryAnalytics = EntryAnalytics(true) { name, parameters -> events.add(name to parameters) }
        try {
            searchButton().performClick()
            compose.awaitRoute("EntrySearch")
            compose.hideKeyboardBeforeBack(activity { it.window })
            fun inspectEntry(comment: String) {
                node(hasText(comment) and hasClickAction()).performClick()
                val detail = hasText(comment) and !hasClickAction()
                node(detail).assertIsDisplayed()
                // The sheet can appear before the keyboard has handed off window focus.
                compose.waitUntil(8000) { !activity { it.hasWindowFocus() } }
                instrumentation.uiAutomation.waitForIdle(300, 4000)
                back()
                // Back starts an asynchronous sheet dismissal. Wait for the specific sheet to leave.
                compose.waitUntil(8000) { compose.onAllNodes(detail).fetchSemanticsNodes().isEmpty() }
            }
            inspectEntry("Обед в студии")
            node(hasText("Обед") and hasClickAction()).performClick()
            showCount(2)
            inspectEntry("Обед с коллегами")
            compose.recreateLauncherActivity()
            compose.awaitRoute("EntrySearch")
            showCount(2)
            desc(R.string.clear_currency_search)
            node(hasText("Обед") and hasClickAction())
            desc(R.string.close_currency_search)
            compose.awaitRoute("Finances")
            val screen = mapOf("screen" to "finance_search")
            val actions = listOf("close", "select_search_word", "open_recent_entry", "clear_search", "open_search_result")
            val expected = listOf("screen_shown" to screen) + actions.map {
                "action_shown" to screen + ("action" to it)
            }
            val presses = listOf("open_recent_entry", "select_search_word", "open_search_result", "clear_search", "close")
                .map { "action_pressed" to screen + ("action" to it) }
            val observed = events.filter { it.second["screen"] == "finance_search" }
            assertEquals((expected + presses).groupingBy { it }.eachCount(), observed.groupingBy { it }.eachCount())
            assertEquals(presses, observed.filter { it.first == "action_pressed" })
            assertEquals(1, events.count { it == "action_pressed" to mapOf("screen" to "finances", "action" to "open_search") })
            searchButton().performClick()
            compose.awaitRoute("EntrySearch")
            node(hasText("Обед") and hasClickAction())
            compose.waitForIdle()
            assertEquals(2, events.count { it == "screen_shown" to screen })
        } finally {
            app.entryAnalytics = original
        }
    }

    @Test fun searchCollapsesInPlaceAndKeepsMatchesAfterACancelledBackGesture() {
        requirePredictiveGestures(context)
        addSearchExamples()
        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        node(hasText("Обед") and hasClickAction()).performClick()
        showCount(2)
        compose.waitUntil(8000) {
            activity { ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == false }
        }
        val field = hasSetTextAction() and hasText("Обед")
        val expanded = node(field).fetchSemanticsNode().boundsInRoot
        for (cancel in listOf(true, false)) {
            instrumentation.edgeSwipe(cancel) {
                capture("search-gesture-$cancel")
                assertTrue(compose.routeIsVisible("Finances"))
                val screen = compose.onNodeWithTag("EntrySearch").fetchSemanticsNode().boundsInRoot
                assertEquals(0f, screen.left, 1f)
                assertTrue(compose.onNode(field).fetchSemanticsNode().boundsInRoot.left > expanded.left)
            }
            if (cancel) {
                compose.waitUntil(8000) { !compose.routeIsVisible("Finances") }
                compose.awaitRoute("EntrySearch")
                showCount(2)
                assertEquals(expanded.left, node(field).fetchSemanticsNode().boundsInRoot.left, 1f)
            }
        }
        compose.awaitRoute("Finances")
        searchButton()
    }

    @Test fun searchFromIncomeFindsArchivedExpensesAndKeepsTheQueryAfterChanges() {
        val service = "Чистка кофемашины — сервис Бодро"
        val filter = "Фильтр для кофемашины"
        val revised = "$service, гарантия до апреля 2027"
        val keyword = "КОФЕМАШИН"
        addSearchEntry("Ремонт", 0x1F527, "2025-04-18", 3900, "RUB", service, archived = true)
        addSearchEntry("Дом", 0x1F3E0, "2026-01-21", 12, "EUR", filter)
        addSearchEntry("Зарплата", 0x1F4BC, "2026-12-10", 74000, "RUB", "Аванс", type = FinanceCategoryStateData.INCOME)
        act(R.string.debts)
        act(R.string.finances)
        compose.awaitRoute("Finances")
        act(LedgerDate.display(LedgerDate.today()))
        act(R.string.month)
        act(R.string.finance_period_month_day)
        chooseCalendarDay("2026-12-15")
        act(R.string.finance_apply_period)
        direction(R.string.revenues)
        val december = FinancePeriod(FinanceInterval.MONTH, "2026-12-15").label(context.regionalDateLocale())
        fun assertIncome() {
            node(hasText(str(R.string.revenues)) and isSelected()).assertIsDisplayed()
            node(hasText(december) and hasClickAction()).assertIsDisplayed()
            node(hasText("RUB") and hasClickAction()).assertIsDisplayed()
            node(hasText("Аванс") and hasClickAction()).assertIsDisplayed()
        }
        assertIncome()
        searchButton()
        searchShot("entry")
        desc(R.string.csv_finance_menu)
        node(hasText(str(R.string.csv_title))).assertIsDisplayed()
        back()
        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        node(hasText(str(R.string.operation_scope))).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.operation_search)).assertDoesNotExist()
        node(hasSetTextAction()).performTextReplacement("нет такой покупки")
        awaitText(str(R.string.operation_no_match))
        desc(R.string.clear_currency_search)
        node(hasSetTextAction()).assertTextEquals("").performTextReplacement(keyword)
        compose.hideKeyboardBeforeBack(activity { it.window })
        showCount(2)
        node(allCurrencies and hasClickAction()).assertIsDisplayed()
        searchShot("results")
        searchList.performScrollToNode(hasText(filter) and hasText((-12).toBigDecimal().financeMoney("EUR")))
        searchList.performScrollToNode(hasText(service) and hasClickAction())
        node(hasText(service) and hasClickAction()).assertIsDisplayed()
        searchList.performScrollToIndex(0)
        node(allCurrencies and hasClickAction()).performClick()
        node(allCurrencies and isSelected() and hasText("2")).assertIsDisplayed()
        chooseSearchCurrency("RUB", 1)
        showCount(1)
        val rub = hasText("RUB") and hasClickAction()
        node(rub).assertIsDisplayed()
        node(hasTestTag("dayTotal-2025-04-18") and hasText((-3900).toBigDecimal().financeMoney("RUB")))
        compose.onNodeWithText(filter).assertDoesNotExist()
        val second = node(hasText(service) and hasText((-3900).toBigDecimal().financeMoney("RUB"))
            and hasText(str(R.string.csv_archived_category), substring = true))
        searchShot("rub")
        second.performClick()
        act(R.string.finance_edit_entry)
        compose.awaitRoute("FinanceForm")
        input(R.string.comment, revised)
        act(R.string.finance_save_entry)
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction() and hasText(keyword))
        node(rub).assertIsDisplayed()
        node(hasText(revised) and hasClickAction()).performClick()
        node(hasText(revised) and !hasClickAction()).assertIsDisplayed()
        awaitText(3900.toBigDecimal().financeMoney("RUB"))
        searchShot("saved")
        act(R.string.delete)
        act(R.string.delete)
        compose.waitUntil(8000) { dao.getAllFinances().none { it.info == revised } }
        compose.waitUntil(8000) { compose.onAllNodesWithText(revised).fetchSemanticsNodes().isEmpty() }
        node(hasSetTextAction() and hasText(keyword))
        node(hasText(filter) and hasClickAction()).assertIsDisplayed()
        showCount(1)
        compose.onNode(rub).assertDoesNotExist()
        compose.onNode(allCurrencies).assertDoesNotExist()
        compose.onNodeWithText("EUR ·", substring = true).assertDoesNotExist()
        searchShot("single")
        back()
        compose.awaitRoute("Finances")
        assertIncome()
    }

    @Test fun searchWaitsForTypingAndGroupsMatchingAmountsPerDayAndCurrency() {
        val day = "2026-11-14"
        val earlier = "2026-11-13"
        addSearchEntry("Дом", 0x1F3E0, day, 5000, "RUB", "Продукты")
        addSearchEntry("Транспорт", 0x1F685, earlier, 45, "EUR", "Поездка в Прагу")
        addSearchEntry("Транспорт", 0x1F695, earlier, 820, "RUB", "Поездка — такси до вокзала")
        addSearchEntry("Кафе", 0x2615, day, 650, "RUB", "Поездка — завтрак")
        addSearchEntry("Возврат", 0x1F4B3, day, 200, "RUB", "Поездка — возврат за билет",
            type = FinanceCategoryStateData.INCOME)

        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        val field = node(hasSetTextAction())
        compose.mainClock.autoAdvance = false
        try {
            field.performTextReplacement("Про")
            compose.mainClock.advanceTimeBy(180)
            field.performTextReplacement("Поездка")
            compose.mainClock.advanceTimeBy(180)
            compose.onNodeWithText("Продукты").assertDoesNotExist()
            compose.onNodeWithText("Поездка — завтрак").assertDoesNotExist()
            field.performImeAction()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.hideKeyboardBeforeBack(activity { it.window })
        showCount(4)
        node(allCurrencies and hasClickAction()).assertIsDisplayed()
        node(hasTestTag("dayTotal-$day") and hasText((-450).toBigDecimal().financeMoney("RUB"))).assertIsDisplayed()
        compose.onNodeWithText("Продукты").assertDoesNotExist()
        searchShot("grouped")
        searchList.performScrollToNode(hasTestTag("dayTotal-$earlier") and hasText((-820).toBigDecimal().financeMoney("RUB")))
        searchList.performScrollToNode(hasTestTag("dayTotal-$earlier") and hasText((-45).toBigDecimal().financeMoney("EUR")))
        searchList.performScrollToNode(hasText("Поездка в Прагу"))
        node(hasText("Поездка в Прагу")).assertIsDisplayed()
    }

    @Test fun searchFiltersTenCurrenciesOnTheSameDayAndReturnsToAll() {
        val day = "2026-10-18"
        val cities = listOf("JPY" to "Токио", "CAD" to "Монреаль", "GBP" to "Лондон", "CHF" to "Цюрих",
            "CZK" to "Прага", "THB" to "Бангкок", "VND" to "Ханой", "USD" to "Бостон",
            "EUR" to "Париж", "RUB" to "Москва", "RUB" to "Казань")
        cities.forEachIndexed { index, (code, city) ->
            addSearchEntry("Путешествия", 0x1F3E8, day, 1000 + index, code, "Отель · $city")
        }
        addSearchEntry("Такси", 0x1F695, day, 120, "CNY", "До вокзала")
        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction()).performTextReplacement("Отель")
        compose.hideKeyboardBeforeBack(activity { it.window })
        showCount(11)
        searchShot("many")
        val tokyo = hasText("Отель · Токио") and hasClickAction()
        searchList.performScrollToNode(tokyo)
        node(tokyo).assertIsDisplayed()
        searchList.performScrollToIndex(0)
        node(allCurrencies and hasClickAction()).performClick()
        node(allCurrencies and isSelected() and hasText("11")).assertIsDisplayed()
        node(hasText("RUB", substring = true) and hasText("2") and isSelectable()).assertIsDisplayed()
        compose.onNode(hasText("CNY", substring = true) and isSelectable()).assertDoesNotExist()
        searchShot("picker")
        chooseSearchCurrency("JPY", 1)
        node(hasText("JPY") and hasClickAction()).assertIsDisplayed()
        showCount(1)
        node(tokyo).assertIsDisplayed()
        compose.onNodeWithText("Отель · Казань").assertDoesNotExist()
        searchShot("chosen")
        node(hasText("JPY") and hasClickAction()).performClick()
        val allOption = allCurrencies and isSelectable()
        node(allOption).assertIsDisplayed()
        compose.waitUntil(8000) { !activity { it.hasWindowFocus() } }
        instrumentation.uiAutomation.waitForIdle(300, 4000)
        desc(R.string.cancel)
        compose.waitUntil(8000) { compose.onAllNodes(allOption).fetchSemanticsNodes().isEmpty() }
        node(hasText("JPY") and hasClickAction()).assertIsDisplayed()
        node(hasText("JPY") and hasClickAction()).performClick()
        chooseSearchCurrency(str(R.string.operation_all_currencies), 11)
        showCount(11)
        node(hasText("Отель · Казань") and hasClickAction()).assertIsDisplayed()
        searchList.performScrollToNode(tokyo)
        node(tokyo).assertIsDisplayed()
    }

    @Test fun searchKeepsPositionAcrossRecreationAndDropsAnEditedMatch() {
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, "Работа", FinanceCategoryStateData.INCOME, "#BFE4D7", 0x1F4BC,
        )).toInt()
        repeat(24) {
            dao.insertFinance(FinanceData(0, 100.toBigDecimal(), Date(), "Проект №$it", category, "RUB", LedgerDate.today()))
        }
        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction()).performTextReplacement("проект")
        compose.hideKeyboardBeforeBack(activity { it.window })
        val first = hasText("Проект №23") and hasClickAction()
        val last = hasText("Проект №0") and hasClickAction()
        node(first).assertIsDisplayed()
        val list = hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("EntrySearch"))
        node(list).performScrollToNode(last)
        node(list).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5000f) }
        node(last).assertIsDisplayed()
        compose.recreateLauncherActivity()
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction() and hasText("проект"))
        // The viewport can change during recreation. We should still be near the end.
        node(hasText("Проект №1") and hasClickAction()).assertIsDisplayed()
        node(list).performScrollToNode(last)
        node(last).assertIsDisplayed().performClick()
        act(R.string.finance_edit_entry)
        compose.awaitRoute("FinanceForm")
        input(R.string.comment, "Аванс")
        act(R.string.finance_save_entry)
        compose.awaitRoute("EntrySearch")
        node(hasText("Проект №1") and hasClickAction()).assertIsDisplayed()
        compose.waitUntil(8000) { compose.onAllNodes(last).fetchSemanticsNodes().isEmpty() }
        node(hasSetTextAction()).performTextReplacement("аванс")
        node(hasText("Аванс") and hasClickAction()).assertIsDisplayed()
        searchShot("keyboard")
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
    }

    @Test fun quickEntryReportsOnlyVisibleActionsOncePerOpening() {
        act(R.string.debts)
        compose.awaitRoute("Debts")
        val app = context.applicationContext as App
        val original = app.entryAnalytics
        val events = java.util.concurrent.CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        app.entryAnalytics = EntryAnalytics(true) { name, parameters -> events.add(name to parameters) }
        val feed = mapOf("screen" to "finances")
        val sheet = mapOf("screen" to "finance_quick_entry")
        fun shown(screen: Map<String, String>, action: String) = "action_shown" to screen + ("action" to action)
        fun press(screen: Map<String, String>, action: String) = "action_pressed" to screen + ("action" to action)
        val offerShortcut = ExpenseShortcut.canPin(context) && !app.onboarding.expenseShortcutAdded.value
        val header = listOf(
            "screen_shown" to feed, shown(feed, "open_search"),
            shown(feed, "compare_expenses"), shown(feed, "open_limits"),
        )
        val expected = header.toMutableList()
        if (offerShortcut) expected += shown(feed, "open_quick_menu")
        fun checkEvents() {
            compose.waitForIdle()
            // Sibling controls can become visible in the same frame in either order.
            assertEquals(expected.groupingBy { it }.eachCount(), events.groupingBy { it }.eachCount())
            assertEquals(expected.filter { it.first == "action_pressed" }, events.filter { it.first == "action_pressed" })
        }
        try {
            act(R.string.finances)
            compose.awaitRoute("Finances")
            searchButton()
            if (offerShortcut) node(hasContentDescription(str(R.string.finance_quick_entry))).assertIsDisplayed()
            checkEvents()
            act(R.string.debts)
            compose.awaitRoute("Debts")
            addSearchEntry(books, 0x1F4DA, LedgerDate.today(), 250, "RUB", note)
            val category = dao.getAllFinances().single { it.info == note }.financeCategoryId
            repeat(12) {
                dao.insertFinance(FinanceData(0, 250.toBigDecimal(), Date(), "Item $it", category, "RUB", LedgerDate.today()))
            }
            act(R.string.finances)
            compose.awaitRoute("Finances")
            val bolt = hasContentDescription(str(R.string.finance_quick_entry))
            node(bolt).assertIsDisplayed()
            searchButton()
            expected += header
            expected += shown(feed, "open_quick_menu")
            checkEvents()
            summaryList().performScrollToIndex(10).performScrollToIndex(0)
            checkEvents()
            fun openMenu() {
                node(bolt).performClick()
                expected += press(feed, "open_quick_menu")
                expected += shown(feed, "close_quick_menu")
                expected += shown(feed, "select_quick_category")
                if (offerShortcut) expected += shown(feed, "pin_expense")
                checkEvents()
            }
            openMenu()
            back()
            checkEvents()
            openMenu()
            node(hasText(books) and hasAnyAncestor(hasTestTag("quickMenu"))).performClick()
            expected += press(feed, "select_quick_category")
            expected += "screen_shown" to sheet
            expected += shown(sheet, "select_suggested_amount")
            node(hasSetTextAction() and isFocused())
            checkEvents()
            node(hasText(250.toBigDecimal().financeMoney("RUB")) and hasAnyAncestor(isDialog())).performClick()
            expected += press(sheet, "select_suggested_amount")
            expected += shown(sheet, "save")
            checkEvents()
            act(R.string.finance_quick_details)
            expected += press(sheet, "show_details")
            for (action in listOf("hide_details", "pick_date", "previous_day", "next_day")) {
                expected += shown(sheet, action)
            }
            checkEvents()
            desc(R.string.finance_previous_day)
            expected += press(sheet, "previous_day")
            act(R.string.finance_quick_collapse)
            expected += press(sheet, "hide_details")
            act(R.string.finance_quick_details)
            expected += press(sheet, "show_details")
            checkEvents()
            val orientation = activity { it.requestedOrientation }
            try {
                activity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                compose.waitUntil(10_000) {
                    onActivity { it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE } == true
                }
                // The configuration can change before placement. A short keyboard viewport may fit just one field.
                val fields = listOf(str(R.string.comment), "250").map { label ->
                    node(hasSetTextAction() and hasText(label))
                }
                compose.waitUntil(8000) { fields.any { it.isDisplayed() } }
                fields.forEach { it.scrollIntoViewIfNeeded() }
                checkEvents()
            } finally {
                activity { it.requestedOrientation = orientation }
            }
            compose.waitUntil(10_000) {
                onActivity { it.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT } == true
            }
            node(hasText(str(R.string.finance_quick_collapse)))
            checkEvents()
            node(hasContentDescription(str(R.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
            expected += press(sheet, "close")
            node(bolt).assertIsDisplayed()
            checkEvents()
            activity { it.moveTaskToBack(true) }
            compose.waitUntil(10_000) { onActivity { true } == null }
            context.startActivity(requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)))
            compose.awaitRoute("Finances")
            node(bolt).assertIsDisplayed()
            checkEvents()
        } finally {
            app.entryAnalytics = original
        }
    }

    @Test fun analyticsKeepsCategoryAmountsOnOneLine() {
        val name = "Mercado Central Internacional San Sebastian"
        val day = LedgerDate.today()
        fun category(label: String) = dao.insertFinanceCategory(FinanceCategoryData(
            0, label, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        fun expense(id: Int, amount: String, comment: String? = null) {
            dao.insertFinance(FinanceData(0, amount.toBigDecimal(), Date(), comment, id, "EUR", day))
        }
        val food = category("Comida")
        expense(food, "125.40")
        expense(food, "64.60")
        val market = category(name)
        val amount = "1234567890.98"
        expense(market, amount, "Ticket 430")
        act(R.string.debts)
        act(R.string.finances)
        currency("RUB", R.string.eur)
        act(LedgerDate.display(day))
        act(R.string.month)
        act(R.string.finance_apply_period)
        act(R.string.finance_analytics)
        compose.awaitRoute("FinanceAnalytics")
        val row = hasText(name) and hasClickAction()
        summaryList().performScrollToNode(row)
        node(row).performScrollTo()
        capture("list")
        val layouts = mutableListOf<TextLayoutResult>()
        fun collectLines(matcher: SemanticsMatcher) {
            val texts = compose.onAllNodes(
                matcher and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
                useUnmergedTree = true,
            )
            val count = texts.fetchSemanticsNodes().size
            assertTrue("No text layout for $matcher", count > 0)
            repeat(count) { index ->
                texts[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            }
        }
        val price = hasText(amount.toBigDecimal().financeMoney("EUR"))
        collectLines(price and hasAnyAncestor(hasClickAction()))
        node(row).performClick()
        compose.awaitRoute("FinanceHistory")
        total(amount, "EUR")
        awaitText("Ticket 430")
        capture("details")
        collectLines(hasAnyAncestor(price))
        desc(R.string.finance_previous)
        total("0", "EUR")
        act(R.string.finance_current_period)
        total(amount, "EUR")
        back()
        compose.awaitRoute("FinanceAnalytics")
        back()
        compose.awaitRoute("Finances")
        kotlinx.coroutines.runBlocking { dao.deleteFinance(dao.getAllFinances().single { it.financeCategoryId == market }) }
        val limit = "1234567890.99".toBigDecimal()
        dao.saveExpenseLimit(ExpenseLimitData(market, "EUR", limit))
        act(R.string.limits_title)
        compose.awaitRoute("FinanceLimits")
        node(hasTestTag("monthlyLimits")).performScrollToNode(hasText(name))
        act(name)
        awaitText(str(R.string.limit_remaining))
        awaitText(limit.financeMoney("EUR"))
        capture("limit")
        collectLines(hasAnyAncestor(hasText(limit.financeMoney("EUR"))))
        layouts.forEach {
            assertEquals(it.layoutInput.text.text, 1, it.lineCount)
            assertFalse(it.layoutInput.text.text, it.hasVisualOverflow)
        }
    }

    @Test fun monthlyLimitsFollowTheSelectedMonthThroughDetailsAndNewExpense() {
        val today = LedgerDate.today()
        val current = FinancePeriod(FinanceInterval.MONTH, today)
        val next = current.shifted(1)
        val locale = context.regionalDateLocale()
        val name = "Bistro"
        val category = dao.insertFinanceCategory(
            FinanceCategoryData(0, name, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F37D)
        ).toInt()
        fun expense(day: String, sum: String) {
            dao.insertFinance(FinanceData(0, sum.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
                null, category, "EUR", day))
        }
        expense(today, "125.40")
        expense(today, "64.60")
        expense(today, "309.99")
        expense(next.day, "500.01")
        dao.saveExpenseLimit(entity.ExpenseLimitData(category, "EUR", 500.toBigDecimal()))
        val cent = "0.01".toBigDecimal().financeMoney("EUR")

        act(LedgerDate.display(today, locale))
        act(R.string.month)
        act(R.string.finance_apply_period)
        awaitText(current.label(locale))
        currency("RUB", R.string.eur)
        desc(R.string.finance_next)
        awaitText(next.label(locale))
        total("500.01", "EUR")
        act(R.string.limits_title)
        compose.awaitRoute("FinanceLimits")
        awaitText(str(R.string.limits_available) + " · EUR")
        node(hasTestTag("monthlyLimits")).assert(hasAnyDescendant(hasText(next.label(locale))))
        awaitText(context.getString(R.string.limit_over, cent))
        act(name)
        awaitText(str(R.string.limit_excess))
        awaitText(next.label(locale))
        node(hasTestTag("monthlyLimits")).performScrollToNode(hasTestTag("dayTotal-${next.day}"))
        compose.onNodeWithText(str(R.string.finance_today)).assertDoesNotExist()
        act(R.string.finance_add_expense)
        compose.awaitRoute("FinanceForm")
        awaitText(context.getString(R.string.limit_already_over, cent))
        compose.hideKeyboardBeforeBack(activity { it.window })
        node(hasText(str(R.string.finance_entry_date)) and hasClickAction())
            .performScrollTo().assert(hasText(LedgerDate.display(next.day, locale)))
        back()
        compose.awaitRoute("FinanceLimits")
        awaitText(str(R.string.limit_excess))
        back()
        awaitText(context.getString(R.string.limit_over, cent))
        back()
        compose.awaitRoute("Finances")
        awaitText(next.label(locale))
        desc(R.string.finance_previous)
        awaitText(current.label(locale))
        act(R.string.limits_title)
        compose.awaitRoute("FinanceLimits")
        awaitText(context.getString(R.string.limit_left, cent))
    }

    @Test fun monthlyLimitSurvivesNavigationAndWarnsBeforeRecording() {
        val name = "Маршрут"
        addSearchEntry(name, 0x1F68C, LedgerDate.today(), 1850, "RUB", note)
        val category = dao.getAllFinances().single { it.info == note }.financeCategoryId
        fun amount(resource: Int, sum: Int) = context.getString(resource, sum.toBigDecimal().financeMoney("RUB"))
        act(R.string.limits_title)
        compose.awaitRoute("FinanceLimits")
        awaitText(str(R.string.limits_available) + " · RUB")
        node(hasTestTag("monthlyLimits")).performScrollToNode(hasText(name))
        act(name)
        node(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("3000")
        node(hasText(str(R.string.limit_new)) and hasAnyAncestor(isDialog())).performClick()
        awaitText(amount(R.string.limit_left, 1150))
        assertEquals(0, dao.expenseLimit(category, "RUB")!!.amount.compareTo(3000.toBigDecimal()))
        act(name)
        awaitText(str(R.string.limit_remaining))
        act(R.string.finance_add_expense)
        compose.awaitRoute("FinanceForm")
        input(R.string.sum, "1500")
        awaitText(amount(R.string.limit_will_exceed, 350))
        assertEquals(1, dao.getAllFinances().count { it.financeCategoryId == category })
        act(R.string.finance_save_entry)
        compose.awaitRoute("FinanceLimits")
        awaitText(str(R.string.limit_excess))
        back()
        awaitText(amount(R.string.limit_over, 350))
        back()
        compose.awaitRoute("Finances")
        act(R.string.overview_title)
        compose.awaitRoute("Overview")
        node(hasTestTag("overviewList")).performScrollToNode(hasText(str(R.string.limits_short)))
        act(R.string.limits_short)
        compose.awaitRoute("FinanceLimits")
        act(name)
        act(R.string.limit_delete)
        node(hasText(str(R.string.delete)) and hasAnyAncestor(isDialog())).performClick()
        awaitText(str(R.string.limits_available) + " · RUB")
        assertNull(dao.expenseLimit(category, "RUB"))
        assertEquals(2, dao.getAllFinances().count { it.financeCategoryId == category })
    }

    @Test fun quickEntryWarnsWhenLimitIsAlreadyExceeded() {
        val name = "Завтраки"
        addSearchEntry(name, 0x2615, LedgerDate.today(), 960, "RUB", note)
        val category = dao.getAllFinances().single { it.info == note }.financeCategoryId
        dao.saveExpenseLimit(entity.ExpenseLimitData(category, "RUB", 800.toBigDecimal()))
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        desc(R.string.finance_quick_entry)
        node(hasText(name) and hasAnyAncestor(hasTestTag("quickMenu"))).performClick()
        awaitText(context.getString(R.string.limit_already_over, 160.toBigDecimal().financeMoney("RUB")))
        node(hasSetTextAction() and isFocused()).performTextInput("350")
        node(hasText("510", substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        node(hasContentDescription(str(R.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, dao.getAllFinances().count { it.financeCategoryId == category })
    }

    @Test fun quickExpenseSavesTodayAndEditsDateAndCommentInline() {
        val today = LedgerDate.today()
        val yesterday = FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day
        addSearchEntry(books, 0x1F4DA, yesterday, 250, "RUB", note)
        val earlier = FinancePeriod(FinanceInterval.DAY, today).shifted(-2).day
        val booksId = dao.getAllFinances().single { it.info == note }.financeCategoryId
        for (value in listOf(470, 600, 250)) {
            dao.insertFinance(FinanceData(0, value.toBigDecimal(), requireNotNull(LedgerDate.localDate(earlier)),
                null, booksId, "RUB", earlier))
        }
        addSearchEntry("Кафе", 0x2615, today, 10, "RUB", "Coffee")
        addSearchEntry("Такси", 0x1F695, today, 25, "RUB", "Ride")
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        direction(R.string.expenses)
        desc(R.string.finance_previous)
        total("250")
        val quickButton = hasContentDescription(str(R.string.finance_quick_entry))
        val quickBounds = node(quickButton).fetchSemanticsNode().boundsInRoot
        val addBounds = node(hasTestTag("addFinanceButton")).fetchSemanticsNode().boundsInRoot
        assertTrue(quickBounds.bottom < addBounds.top)
        assertEquals(addBounds.right, quickBounds.right, 1f)
        capture("quick-closed")
        desc(R.string.finance_quick_entry)
        val shortcut = hasText(books) and hasClickAction() and hasAnyAncestor(hasTestTag("quickMenu"))
        node(shortcut).assertIsDisplayed()
        compose.waitForIdle()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("quick-menu")
        back()
        compose.onNode(hasTestTag("quickMenu")).assertDoesNotExist()
        desc(R.string.finance_quick_entry)
        node(shortcut).performClick()
        node(hasSetTextAction() and isFocused()).assertIsFocused().performTextInput("350")
        compose.waitForIdle()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        val saveButton = hasText(str(R.string.finance_add_expense)) and hasAnyAncestor(isDialog())
        val save = node(saveButton).assertIsEnabled().assertIsDisplayed()
        capture("quick-sheet")
        save.performClick()
        total("385")
        val created = dao.getAllFinances().single { it.calendarDay == today && it.sum.compareTo(350.toBigDecimal()) == 0 }
        assertEquals(dao.getAllFinances().single { it.info == note }.financeCategoryId, created.financeCategoryId)
        assertEquals("RUB", created.currency)
        val bolt = node(quickButton)
        val origin = bolt.fetchSemanticsNode().boundsInRoot.center
        bolt.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(800)
        val target = node(shortcut).fetchSemanticsNode().boundsInRoot.center
        compose.onNode(hasContentDescription(str(R.string.cancel))).performTouchInput {
            moveTo(center + target - origin)
            up()
        }
        node(hasSetTextAction() and isFocused()).assertIsFocused().performTextInput("125")
        val date = hasText(str(R.string.finance_entry_date))
        val comment = hasSetTextAction() and hasText(str(R.string.comment))
        compose.onNode(date).assertDoesNotExist()
        compose.onNode(comment).assertDoesNotExist()
        node(hasText(250.toBigDecimal().financeMoney("RUB")) and hasAnyAncestor(isDialog())).performClick()
        val amount = node(hasSetTextAction() and hasText("250")).assertIsFocused()
        val automation = instrumentation.uiAutomation
        val flags = automation.serviceInfo.flags
        try {
            automation.serviceInfo = automation.serviceInfo.apply {
                this.flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            fun keyboardVisible() = automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            compose.waitUntil(5_000) { keyboardVisible() }
            val savePosition = node(saveButton).fetchSemanticsNode().positionOnScreen
            node(hasText(str(R.string.finance_quick_details))).performTouchInput { click() }
            compose.waitForIdle()
            amount.assertIsFocused()
            assertTrue("Opening details dismissed the keyboard", keyboardVisible())
            val after = node(saveButton).fetchSemanticsNode().positionOnScreen
            assertEquals(savePosition.x, after.x, 2f)
            assertEquals(savePosition.y, after.y, 2f)
            val field = node(comment).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("Save overlaps the comment", field.positionOnScreen.y + field.size.height <= after.y + 1f)
            capture("quick-keyboard-details")
        } finally {
            automation.serviceInfo = automation.serviceInfo.apply { this.flags = flags }
        }
        compose.onNodeWithTag("FinanceForm").assertDoesNotExist()
        node(date).assertIsDisplayed()
        desc(R.string.finance_previous_day)
        node(comment).assertIsDisplayed().performTextInput("New book")
        act(R.string.finance_quick_collapse)
        compose.onNode(comment).assertDoesNotExist()
        act(R.string.finance_quick_details)
        node(comment and hasText("New book")).assertIsDisplayed()
        capture("quick-details")
        act(R.string.finance_quick_collapse)
        node(saveButton).performClick()
        total("500")
        val second = dao.getAllFinances().single { it.info == "New book" }
        assertEquals(yesterday, second.calendarDay)
        assertEquals(0, second.sum.compareTo(250.toBigDecimal()))
        desc(R.string.finance_quick_entry)
        node(shortcut).performClick()
        act(R.string.finance_quick_details)
        node(comment).assert(!hasText("New book"))
    }

    @Test fun shortcutMenuFollowsTheCurrentLauncherWithoutRecentCategories() {
        val bolt = hasContentDescription(str(R.string.finance_quick_entry))
        val pin = hasText(str(R.string.expense_shortcut_pin)) and hasClickAction()
        val supported = ExpenseShortcut.canPin(context)
        val added = (context.applicationContext as App).onboarding.expenseShortcutAdded.value
        desc(R.string.csv_finance_menu)
        node(hasText(str(R.string.csv_title))).assertIsDisplayed()
        if (supported) node(pin).assertIsDisplayed() else compose.onNode(pin).assertDoesNotExist()
        back()
        for (filter in listOf(R.string.expenses, R.string.revenues)) {
            direction(filter)
            node(hasText(str(filter)) and isSelected())
            if (supported && !added) {
                node(bolt).assertIsDisplayed().performClick()
                val shortcut = node(pin and hasAnyAncestor(hasTestTag("quickMenu")))
                shortcut.assertIsEnabled().assertIsDisplayed().assert(hasText(str(R.string.expense_shortcut_pin_hint)))
                back()
                compose.onNode(hasTestTag("quickMenu")).assertDoesNotExist()
            } else {
                compose.onNode(bolt).assertDoesNotExist()
            }
        }
        assertEquals(baselineEntries, dao.getAllFinances().map { it.id })
    }

    @Test fun confirmedShortcutLeavesOnlyCategoriesInQuickEntry() {
        val app = context.applicationContext as App
        assumeTrue(ExpenseShortcut.canPin(context))
        assumeTrue(app.onboarding.expenseShortcutAdded.value)
        addSearchEntry(books, 0x1F4DA, LedgerDate.today(), 250, "RUB", note)
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        desc(R.string.finance_quick_entry)
        node(hasText(books) and hasAnyAncestor(hasTestTag("quickMenu"))).assertIsDisplayed()
        compose.onNode(hasText(str(R.string.expense_shortcut_pin))).assertDoesNotExist()
        back()
        desc(R.string.csv_finance_menu)
        node(hasText(str(R.string.csv_title))).assertIsDisplayed()
        node(hasText(str(R.string.expense_shortcut_pin))).assertIsDisplayed().assertHasClickAction()
        back()
    }

    @Test fun shortcutRowIsSeparateFromDragTargetsAndKeepsAQuickDraft() {
        assumeTrue(ExpenseShortcut.canPin(context))
        assumeFalse((context.applicationContext as App).onboarding.expenseShortcutAdded.value)
        addSearchEntry(books, 0x1F4DA, LedgerDate.today(), 250, "RUB", note)
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        total("250")
        val bolt = node(hasContentDescription(str(R.string.finance_quick_entry)))
        val origin = bolt.fetchSemanticsNode().boundsInRoot.center
        val menu = hasAnyAncestor(hasTestTag("quickMenu"))
        val category = hasText(books) and hasClickAction() and menu
        bolt.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(800)
        val pin = node(hasText(str(R.string.expense_shortcut_pin)) and menu).assertIsDisplayed()
        val target = pin.fetchSemanticsNode().boundsInRoot
        assertTrue(target.bottom < node(category).fetchSemanticsNode().boundsInRoot.top)
        compose.onNode(hasContentDescription(str(R.string.cancel))).performTouchInput {
            moveTo(center + target.center - origin)
            up()
        }
        compose.onNode(hasTestTag("quickMenu")).assertDoesNotExist()
        compose.onNode(isDialog()).assertDoesNotExist()
        bolt.performClick()
        node(category).performClick()
        node(hasSetTextAction() and isFocused()).performTextInput("420")
        instrumentation.startActivitySync(ExpenseShortcut.intent(context))
        compose.awaitRoute("Finances")
        node(hasAnyAncestor(isDialog()) and hasSetTextAction() and hasText("420"))
        compose.onNodeWithTag("FinanceForm").assertDoesNotExist()
        assertEquals(1, dao.getAllFinances().count { it.info == note })
    }

    private fun launchExpense() {
        val intent = ExpenseShortcut.intent(context)
        assertNull(intent.data)
        assertNull(intent.extras)
        instrumentation.startActivitySync(intent)
        compose.awaitRoute("FinanceForm")
    }

    @Test fun expenseShortcutUsesTodayAndPreservesBothTheOldReportAndDraft() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 26)
        val today = LedgerDate.today()
        val yesterday = FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day
        addSearchEntry(books, 0x1F4DA, today, 120, "RUB", "Ранее")
        addSearchEntry("Аванс", 0x1F4BC, yesterday, 7000, "RUB", "Оплата", type = FinanceCategoryStateData.INCOME)
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        direction(R.string.revenues)
        desc(R.string.finance_previous)
        total("7000")
        val before = dao.getAllFinances().size
        launchExpense()
        awaitText(str(R.string.finance_new_expense))
        node(hasText(str(R.string.expenses)) and isSelected())
        categoryField()
        awaitText(LedgerDate.display(today))
        act(R.string.finance_save_entry)
        awaitText(str(R.string.repayment_invalid))
        compose.awaitRoute("FinanceForm")
        assertEquals(before, dao.getAllFinances().size)
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
        node(hasText(str(R.string.revenues)) and isSelected())
        total("7000")
        assertEquals(before, dao.getAllFinances().size)

        launchExpense()
        input(R.string.sum, "180")
        input(R.string.comment, "На обеде")
        pickCategory(books)
        compose.hideKeyboardBeforeBack(activity { it.window })
        launchExpense()
        categoryField(books)
        node(hasSetTextAction() and hasText("180"))
        node(hasSetTextAction() and hasText("На обеде"))
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("shortcut-draft")
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        node(hasText(str(R.string.expenses)) and isSelected())
        total("300")
        assertEquals(before + 1, dao.getAllFinances().size)
        val saved = dao.getAllFinances().single { it.info == "На обеде" }
        assertEquals(today, saved.calendarDay)
        assertEquals("RUB", saved.currency)
    }

    @Test fun shortcutDoesNotReplaceAnUnfinishedIncomeFromYesterday() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 26)
        val yesterday = FinancePeriod(FinanceInterval.DAY, LedgerDate.today()).shifted(-1).day
        direction(R.string.revenues)
        desc(R.string.finance_previous)
        awaitText(LedgerDate.display(yesterday))
        node(hasTestTag("addFinanceButton")).performClick()
        compose.awaitRoute("FinanceForm")
        input(R.string.sum, "970")
        input(R.string.comment, "Предоплата")
        launchExpense()
        awaitText(str(R.string.finance_new_income))
        awaitText(LedgerDate.display(yesterday))
        node(hasSetTextAction() and hasText("970"))
        node(hasSetTextAction() and hasText("Предоплата"))
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
        assertEquals(baselineEntries, dao.getAllFinances().map { it.id })
    }

    @Test fun repeatYesterdayExpenseFromFeedCreatesOnlyTheEditedCopyToday() {
        val today = LedgerDate.today()
        val yesterday = FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day
        addSearchEntry(books, 0x1F4DA, yesterday, 250, "RUB", note)
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        direction(R.string.expenses)
        desc(R.string.finance_previous)
        total("250")
        val original = dao.getAllFinances().single { it.info == note }
        act(note)
        act(R.string.finance_repeat_today)
        compose.awaitRoute("FinanceForm")
        awaitText(str(R.string.finance_new_expense))
        categoryField(books)
        node(hasSetTextAction() and hasText("250"))
        node(hasSetTextAction() and hasText(note))
        input(R.string.sum, "275")
        compose.recreateLauncherActivity()
        compose.awaitRoute("FinanceForm")
        node(hasSetTextAction() and hasText("275"))
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        total("275")
        val rows = dao.getAllFinances().filter { it.info == note }
        assertEquals(2, rows.size)
        assertEquals(original, rows.single { it.id == original.id })
        val copy = rows.single { it.id != original.id }
        assertEquals(today, copy.calendarDay)
        assertEquals(original.financeCategoryId, copy.financeCategoryId)
        assertEquals("RUB", copy.currency)
        assertEquals(0, copy.sum.compareTo(275.toBigDecimal()))
    }

    @Test fun repeatIncomeFromHistoryAllowsCancelAndSameDayCopy() {
        val name = "Consulting"
        addSearchEntry(name, 0x1F4BC, LedgerDate.today(), 700, "RUB", note, type = FinanceCategoryStateData.INCOME)
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        direction(R.string.revenues)
        total("700")
        openPeriod(name)
        fun repeatIncome() {
            act(note)
            act(R.string.finance_repeat_today)
            compose.awaitRoute("FinanceForm")
            awaitText(str(R.string.finance_new_income))
            categoryField(name)
        }
        repeatIncome()
        back()
        compose.awaitRoute("FinanceHistory")
        assertEquals(1, dao.getAllFinances().count { it.info == note })
        repeatIncome()
        act(R.string.finance_save_entry)
        compose.awaitRoute("FinanceHistory")
        total("1400")
        assertEquals(2, dao.getAllFinances().count { it.info == note })
    }

    @Test fun repeatArchivedSearchResultRequiresActiveCategory() {
        addSearchEntry("Archived", 0x1F527, "2025-04-18", 19, "EUR", note, archived = true)
        dao.insertFinanceCategory(FinanceCategoryData(0, books, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA))
        act(R.string.debts)
        compose.awaitRoute("Debts")
        act(R.string.finances)
        compose.awaitRoute("Finances")
        searchButton().performClick()
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction()).performTextReplacement(note)
        compose.hideKeyboardBeforeBack(activity { it.window })
        showCount(1)
        node(hasText(note) and hasClickAction() and !hasSetTextAction()).performClick()
        act(R.string.finance_repeat_today)
        compose.awaitRoute("FinanceForm")
        awaitText("EUR")
        act(R.string.finance_save_entry)
        awaitText(str(R.string.finance_category_not_selected))
        assertEquals(1, dao.getAllFinances().count { it.info == note })
        pickCategory(books)
        act(R.string.finance_save_entry)
        compose.awaitRoute("EntrySearch")
        node(hasSetTextAction() and hasText(note))
        showCount(2)
        val copy = dao.getAllFinances().single { it.info == note && it.calendarDay == LedgerDate.today() }
        assertEquals("EUR", copy.currency)
        assertEquals(books, dao.getAllFinanceCategories().single { it.id == copy.financeCategoryId }.name)
    }

    @Test fun dayTotalReflectsEditingToZeroAndDeletingAnExpense() {
        val day = LedgerDate.today()
        fun add(type: FinanceCategoryStateData, name: String, amount: Int) {
            val id = dao.insertFinanceCategory(FinanceCategoryData(0, name, type, "#C5E1A5", 65)).toInt()
            dao.insertFinance(FinanceData(0, amount.toBigDecimal(), Date(), name, id, "RUB", day))
        }
        add(FinanceCategoryStateData.INCOME, "Dividend", 6000)
        add(FinanceCategoryStateData.EXPENSE, "Market", 2820)
        add(FinanceCategoryStateData.EXPENSE, "Lunch", 1260)
        act(R.string.debts)
        act(R.string.finances)
        act(LedgerDate.display(day))
        act(R.string.month)
        act(R.string.finance_apply_period)
        fun checkDay(label: String) = node(hasTestTag("dayTotal-$day") and hasText(label)).assertIsDisplayed()
        checkDay(1920.toBigDecimal().financeMoney("RUB", signed = true))
        editEntry("Lunch")
        input(R.string.sum, "3180")
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        checkDay(0.toBigDecimal().financeMoney("RUB"))
        act("Lunch")
        act(R.string.delete)
        act(R.string.delete)
        checkDay(3180.toBigDecimal().financeMoney("RUB", signed = true))
    }

    @Test fun returningToCurrentMonthDatesFeedAndCategoryExpensesToday() {
        val today = LedgerDate.today()
        val month = FinancePeriod(FinanceInterval.MONTH, today)
        val locale = context.regionalDateLocale()
        val todayLabel = LedgerDate.display(today, locale)
        fun checkEntryDate() {
            val field = hasText(str(R.string.finance_entry_date)) and hasClickAction()
            node(field).performScrollTo().assertIsDisplayed().assert(hasText(todayLabel))
        }
        fun revisitMonth() {
            desc(R.string.finance_previous)
            awaitText(month.shifted(-1).label(locale))
            desc(R.string.finance_next)
            awaitText(month.label(locale))
        }

        direction(R.string.expenses)
        act(todayLabel)
        act(R.string.month)
        act(R.string.finance_apply_period)
        awaitText(month.label(locale))
        revisitMonth()
        act(R.string.finance_add_expense)
        compose.awaitRoute("FinanceForm")
        checkEntryDate()
        currency("RUB", R.string.usd, returnRoute = "FinanceForm")
        pickCategory(str(R.string.food))
        input(R.string.sum, "6.30")
        compose.waitForIdle()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("current-month-expense")
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        total("6.30", "USD")
        assertEquals(today, dao.getAllFinances().single { it.id !in baselineEntries }.calendarDay)

        openPeriod(str(R.string.food))
        revisitMonth()
        act(R.string.finance_add_entry)
        compose.awaitRoute("FinanceForm")
        categoryField(str(R.string.food))
        checkEntryDate()
        input(R.string.sum, "5.55")
        act(R.string.finance_save_entry)
        compose.awaitRoute("FinanceHistory")
        val dayTotal = "-11.85".toBigDecimal().financeMoney("USD")
        node(hasTestTag("dayTotal-$today") and hasText(dayTotal)).assertIsDisplayed()
        val saved = dao.getAllFinances().filter { it.id !in baselineEntries }
        assertEquals(listOf(today, today), saved.map { it.calendarDay })
        capture("current-month-history")

        returnToFeed()
        act(month.label(locale))
        act(R.string.day)
        act(R.string.finance_period_day)
        chooseCalendarDay(today)
        act(R.string.finance_apply_period)
        awaitText(todayLabel)
        total("11.85", "USD")
    }

    @Test fun relaunchUsesTheCurrentWeekButRecreationKeepsThePreviousWeek() {
        val today = LedgerDate.today()
        val week = FinancePeriod(FinanceInterval.WEEK, today)
        act(LedgerDate.display(today))
        act(R.string.week)
        act(R.string.finance_apply_period)
        desc(R.string.finance_previous)
        direction(R.string.revenues)
        awaitText(periodLabel(week.shifted(-1)))
        val before = activity { it.also { screen -> screen.recreate() } }
        compose.waitUntil(15000) { onActivity { it !== before } == true }
        compose.awaitRoute("Finances")
        node(hasText(periodLabel(week.shifted(-1))) and hasClickAction()).assertIsDisplayed()
        node(hasText(str(R.string.revenues)) and isSelected())
        assertEquals("WEEK", prefs.getString(FINANCE_FEED_INTERVAL, null))
        activity { it.finishAndRemoveTask() }
        compose.waitUntil(15000) { onActivity { true } == null }
        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        compose.awaitRoute("Finances")
        node(hasText(periodLabel(week)) and hasClickAction()).assertIsDisplayed()
        node(hasText(str(R.string.finance_all)) and isSelected())
        compose.onNodeWithContentDescription(str(R.string.finance_current_period)).assertDoesNotExist()
    }

    @Test fun chartModesKeepTabsAndOpenWeekHistory() {
        // Use real picker icons with the December amounts from design 03, including 0.01% for parking.
        fun record(name: String, glyph: String, color: String, vararg payments: Pair<Int, Int>, income: Boolean = false): Int {
            val type = if (income) FinanceCategoryStateData.INCOME else FinanceCategoryStateData.EXPENSE
            val id = dao.insertFinanceCategory(FinanceCategoryData(0, name, type, color, glyph.codePointAt(0))).toInt()
            for ((date, amount) in payments) {
                val day = "2026-12-" + date.toString().padStart(2, '0')
                dao.insertFinance(FinanceData(0, amount.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
                    null, id, "RUB", day))
            }
            return id
        }
        record("Жильё", "🏠", "#FFBF80", 3 to 31000, 19 to 4000)
        record("Продукты", "🛒", "#BADA93", 2 to 5300, 8 to 4200, 14 to 7200, 22 to 4900, 29 to 2400)
        record("Транспорт", "🚌", "#8EC9FC", 1 to 1350, 11 to 2450, 17 to 3900, 25 to 2350, 29 to 1950)
        record("Кафе", "🍽️", "#F89EB5", 5 to 1260, 9 to 2150, 16 to 1640, 23 to 1810, 28 to 1140)
        record("Досуг", "🎬", "#CEB0F8", 6 to 1650, 13 to 2350, 27 to 2000)
        record("Здоровье", "💊", "#7ED4C2", 4 to 2700)
        record("Одежда", "👕", "#7DC5F6", 15 to 1850)
        record("Спорт", "🏋️", "#93D690", 26 to 1600)
        record("Питомцы", "🐾", "#EAB189", 8 to 1400)
        record("Подарки", "🎁", "#F99FBA", 19 to 1200)
        record("Связь", "📱", "#FFCE61", 1 to 1100)
        record("Такси", "🚕", "#FFD268", 12 to 900)
        record("Обучение", "🎓", "#A7B7FF", 23 to 820)
        record("Дом", "🛋", "#B5DC83", 5 to 750)
        record("Кофе", "☕", "#DAB18D", 16 to 600)
        record("Игры", "🎮", "#AD9DF9", 27 to 500)
        record("Красота", "💅", "#EF9CDA", 9 to 450)
        record("Подписки", "🎵", "#A6AFFD", 20 to 350)
        record("Книги", "📚", "#F59180", 2 to 250)
        record("Цветы", "🌻", "#ACD68E", 13 to 190)
        record("Доставка", "📦", "#F5BA73", 24 to 140)
        record("Прачечная", "🧹", "#85D6CC", 6 to 90)
        record("Канцтовары", "✏️", "#FF938D", 17 to 60)
        record("Почта", "📝", "#ECCA79", 28 to 40)
        val parking = record("Парковка", "🅿️", "#67BDF9", 10 to 10)
        record("Зарплата", "💼", "#BADA93", 4 to 36000, 17 to 26500, 21 to 20000, income = true)
        record("Подработка", "💻", "#8EC9FC", 11 to 10000, 29 to 7000, income = true)
        record("Инвестиции", "📈", "#CEB0F8", 23 to 10300, income = true)
        record("Подарки", "🎁", "#F89EB5", 27 to 7700, income = true)
        record("Кешбэк", "💳", "#FFBF80", 24 to 2400, income = true)
        record("Проценты", "🏦", "#7ED4C2", 28 to 100, income = true)

        act(R.string.debts)
        act(R.string.finances)
        act(LedgerDate.display(LedgerDate.today()))
        act(R.string.month)
        act(R.string.finance_period_month_day)
        chooseCalendarDay("2026-12-03")
        act(R.string.finance_apply_period)
        direction(R.string.expenses)
        act(R.string.finance_analytics)
        compose.awaitRoute("FinanceAnalytics")
        val group = node(hasTestTag("financeSmallGroup"))
        val marker = hasTestTag("financeMarker-$parking")
        fun tabs() = listOf(R.string.expenses, R.string.revenues).map {
            compose.onNode(hasText(str(it)) and isSelectable()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        val initial = tabs()
        fun switchMode(label: Int) {
            val button = node(hasContentDescription(str(label)))
            compose.mainClock.autoAdvance = false
            try {
                button.performClick()
                compose.mainClock.advanceTimeBy(96)
                assertEquals(initial, tabs())
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.waitForIdle()
            assertEquals(initial, tabs())
        }
        fun shot(label: String) {
            compose.waitForIdle()
            instrumentation.uiAutomation.waitForIdle(400, 4000)
            capture("chart-$label")
        }

        compose.onNode(marker).assertDoesNotExist()
        shot("ring")
        group.performClick()
        node(marker).performScrollTo().performClick()
        node(marker).assertIsSelected()
        node(hasTestTag("financeGroupHistory")).scrollIntoViewIfNeeded()
        shot("parking")

        summaryList().performScrollToIndex(0)
        switchMode(R.string.finance_chart_weekly)
        val first = FinancePeriod(FinanceInterval.DATE_RANGE, "2026-12-01", "2026-12-06")
        val week = hasTestTag("financeWeek-${first.day}")
        node(week).assertIsNotSelected().assertIsDisplayed()
        shot("weekly")
        node(week).performClick()
        node(week).assertIsSelected()
        val housing = hasText("Жильё") and hasText(31000.toBigDecimal().financeMoney("RUB")) and hasClickAction()
        summaryList().performScrollToNode(housing)
        node(housing).performClick()
        compose.awaitRoute("FinanceHistory")
        node(hasText(first.label(context.regionalDateLocale())) and hasClickAction()).assertIsDisplayed()
        total("31000")
        node(hasTestTag("dayTotal-2026-12-03")).assertIsDisplayed()
        compose.onNodeWithTag("dayTotal-2026-12-19").assertDoesNotExist()
        back()
        compose.awaitRoute("FinanceAnalytics")
        summaryList().performScrollToIndex(0)
        node(week).assertIsSelected()
        node(hasTestTag("financeWeekReset")).assertIsDisplayed()
        switchMode(R.string.finance_chart_ring)
        node(marker).performScrollTo().assertIsSelected()
        group.performScrollTo().performClick()
        compose.onNode(marker).assertDoesNotExist()
        summaryList().performScrollToIndex(0)
        val ring = hasText(str(R.string.finance_category_shares))
        fun tapHousing() = compose.onNode(ring).performTouchInput {
            click(Offset(center.x + width * .39f, center.y))
        }
        tapHousing()
        compose.onNode(ring and hasText("Жильё")).assertIsDisplayed()
        shot("selected")
        tapHousing()
        compose.onNode(ring and hasText(str(R.string.expenses))).assertIsDisplayed()
        assertEquals(initial, tabs())
    }

    @Test fun octoberReportEditsStaySeparateFromNovemberFeed() {
        fun category(name: String, color: String, emoji: Int) = dao.insertFinanceCategory(
            FinanceCategoryData(0, name, FinanceCategoryStateData.EXPENSE, color, emoji)).toInt()
        fun add(id: Int, sum: Int, day: String, note: String) {
            dao.insertFinance(FinanceData(0, sum.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
                note, id, "RUB", day))
        }
        val cafe = category("Кафе", "#D5E7F0", 0x2615)
        add(cafe, 3600, "2026-10-15", "Обед")
        add(category("Продукты", "#F3D4BA", 0x1F37D), 6200, "2026-10-05", "Супермаркет")
        add(category("Дом", "#BFE4D7", 0x1F3E0), 5000, "2026-10-09", "Коммунальные услуги")
        repeat(12) { add(cafe, 100, "2026-11-12", "Чек $it") }
        act(R.string.debts)
        act(R.string.finances)
        act(LedgerDate.display(LedgerDate.today()))
        act(R.string.month)
        act(R.string.finance_period_month_day)
        chooseCalendarDay("2026-11-20")
        act(R.string.finance_apply_period)
        direction(R.string.expenses)
        val november = FinancePeriod(FinanceInterval.MONTH, "2026-11-20")
        val october = november.shifted(-1)
        val locale = context.regionalDateLocale()
        val row = node(hasText("Чек 11") and hasClickAction()).assertIsDisplayed()
        val before = row.fetchSemanticsNode().boundsInRoot
        act(R.string.finance_analytics)
        compose.awaitRoute("FinanceAnalytics")
        desc(R.string.finance_previous)
        val label = october.label(locale)
        node(hasText(str(R.string.finance_analytics)) and hasText("RUB")).assertIsDisplayed()
        val reportDate = node(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val cafeRow = hasText("Кафе") and hasClickAction()
        awaitText(14800.toBigDecimal().financeMoney("RUB"))
        summaryList().performScrollToNode(cafeRow)
        node(cafeRow).assertIsDisplayed()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("october")
        val expenseTab = node(hasText(str(R.string.expenses)) and hasClickAction())
        val initial = expenseTab.fetchSemanticsNode()
        fun assertSameTab() {
            val tab = expenseTab.fetchSemanticsNode()
            assertEquals(initial.id, tab.id)
            assertEquals(initial.boundsInRoot, tab.boundsInRoot)
        }
        compose.mainClock.autoAdvance = false
        try {
            summaryList().performTouchInput { swipeLeft() }
            compose.mainClock.advanceTimeBy(64)
            assertSameTab()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        node(hasText(str(R.string.revenues)) and isSelected())
        assertSameTab()
        node(hasText(str(R.string.finance_empty_period))).assertIsDisplayed()
        summaryList().performTouchInput { swipeRight() }
        node(cafeRow).performClick()
        compose.awaitRoute("FinanceHistory")
        node(hasText("Кафе") and hasText("RUB")).assertIsDisplayed()
        val historyDate = node(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(reportDate.top, historyDate.top, 1f)
        total("3600")
        desc(R.string.finance_previous)
        awaitText(str(R.string.finance_empty_period))
        total("0")
        desc(R.string.finance_next)
        total("3600")
        editEntry("Обед")
        input(R.string.sum, "3700")
        act(R.string.finance_save_entry)
        total("3700")
        desc(R.string.finance_next)
        total("1200")
        node(verticalList).performScrollToNode(hasText("Чек 0"))
        node(hasText("Чек 0") and hasClickAction()).assertIsDisplayed()
        node(hasText(november.label(locale)) and hasClickAction()).assertIsDisplayed()
        node(verticalList).performScrollToIndex(0)
        node(hasTestTag("dayTotal-2026-11-12") and hasText((-1200).toBigDecimal().financeMoney("RUB")))
            .assertIsDisplayed()
        act(november.label(locale))
        act(R.string.finance_date_range)
        act(R.string.finance_range_start)
        chooseCalendarDay("2026-10-15")
        act(R.string.finance_range_end)
        chooseCalendarDay("2026-11-12")
        act(R.string.finance_apply_period)
        total("4900")
        val previous = activity { it.also { screen -> screen.recreate() } }
        compose.waitUntil(15000) { onActivity { it !== previous } == true }
        compose.awaitRoute("FinanceHistory")
        total("4900")
        act(R.string.finance_add_entry)
        compose.awaitRoute("FinanceForm")
        val today = LedgerDate.today()
        awaitText(LedgerDate.display(if (today in "2026-10-15".."2026-11-12") today else "2026-10-15"))
        back()
        compose.awaitRoute("FinanceHistory")
        back()
        compose.awaitRoute("FinanceAnalytics")
        awaitText(label)
        awaitText(14900.toBigDecimal().financeMoney("RUB"))
        back()
        compose.awaitRoute("Finances")
        node(hasText(november.label(locale)) and hasClickAction()).assertIsDisplayed()
        node(hasText(str(R.string.expenses)) and isSelected())
        assertEquals(before, row.fetchSemanticsNode().boundsInRoot)
        assertEquals("MONTH", prefs.getString(FINANCE_FEED_INTERVAL, null))
    }

    @Test fun mixedFeedMatchesThePeriodAndCategoryHistory() {
        val today = LedgerDate.today()
        val month = FinancePeriod(FinanceInterval.MONTH, today)
        val first = month.days().start
        val previous = month.shifted(-1).day
        fun category(name: String, color: String, emoji: Int, income: Boolean = false) =
            dao.insertFinanceCategory(FinanceCategoryData(0, name,
                if (income) FinanceCategoryStateData.INCOME else FinanceCategoryStateData.EXPENSE, color, emoji)).toInt()
        fun add(id: Int, sum: Int, day: String, label: String? = null, currency: String = "RUB") {
            dao.insertFinance(FinanceData(0, sum.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
                label, id, currency, day))
        }
        val cafe = category("Кафе", "#D5E7F0", 0x2615)
        val food = category("Продукты", "#F3D4BA", 0x1F6D2)
        add(cafe, 900, previous, "Прошлый месяц")
        add(food, 100, today, currency = "USD")
        add(category("Оклад", "#C1E2CD", 0x1F4B5, true), 42000, first)
        fun earlier(days: Int) = FinancePeriod(FinanceInterval.DAY, today).shifted(-days).day.coerceAtLeast(first)
        add(cafe, 2340, earlier(7), "Ужин с друзьями")
        add(category("Другое", "#E4D5EF", 0x1F4E6), 180, earlier(2))
        add(category("Транспорт", "#D6E8BE", 0x1F68C), 2520, earlier(1))
        add(category("Дом", "#BFE4D7", 0x1F3E0), 4500, earlier(11))
        add(food, 4380, earlier(9))
        add(food, 2820, today, "Рынок")
        add(category("Инвестиции", "#E4D5EF", 0x1F4BC, true), 6000, today, "Дивиденды")
        add(cafe, 1260, today, "Обед")
        act(R.string.debts)
        act(R.string.finances)
        compose.awaitRoute("Finances")
        act(LedgerDate.display(today))
        act(R.string.month)
        act(R.string.finance_apply_period)
        val net = 30000.toBigDecimal().financeMoney("RUB", signed = true)
        awaitText(net)
        node(hasText(str(R.string.finance_all)) and isSelected())
        fun shot(name: String) {
            instrumentation.uiAutomation.waitForIdle(400, 4000)
            capture(name)
        }
        fun checkDay(sum: String) {
            node(hasTestTag("dayTotal-$today") and hasText(sum)).assertIsDisplayed()
        }
        if (today != first) checkDay(1920.toBigDecimal().financeMoney("RUB", signed = true))
        fun assertFeedReachesEdges() {
            val window = feedWindow().fetchSemanticsNode().boundsInRoot
            val feed = summaryList().fetchSemanticsNode().boundsInRoot
            assertEquals(window.top, feed.top, 1f)
            assertEquals(window.left, feed.left, 1f)
            assertEquals(window.right, feed.right, 1f)
            assertEquals(window.bottom, feed.bottom, 1f)
        }
        assertFeedReachesEdges()
        shot("feed")
        direction(R.string.expenses)
        if (today != first) checkDay((-4080).toBigDecimal().financeMoney("RUB"))
        direction(R.string.revenues)
        if (today != first) checkDay(6000.toBigDecimal().financeMoney("RUB", signed = true))
        direction(R.string.finance_all)
        val analytics = hasText(str(R.string.finance_analytics)) and hasClickAction()
        node(analytics).performClick()
        compose.awaitRoute("FinanceAnalytics")
        val chart = node(hasText(str(R.string.finance_category_shares)))
        chart.performTouchInput { click(Offset(center.x - height * .35f, center.y)) }
        node(hasText(str(R.string.finance_category_shares)) and hasText("Кафе"))
        shot("analytics")
        val cafeRow = hasText("Кафе") and hasText(context.getString(R.string.finance_share_of_total, 20))
        summaryList().performScrollToNode(cafeRow)
        node(cafeRow).performClick()
        compose.awaitRoute("FinanceHistory")
        total("3600")
        awaitText("Обед")
        awaitText("Ужин с друзьями")
        compose.onNodeWithText("Прошлый месяц").assertDoesNotExist()
        if (today != first) checkDay((-1260).toBigDecimal().financeMoney("RUB"))
        shot("cafe")
        desc(R.string.finance_previous)
        total("900")
        awaitText("Прошлый месяц")
        act(R.string.finance_current_period)
        total("3600")
        compose.onNodeWithText("Прошлый месяц").assertDoesNotExist()
        back()
        compose.awaitRoute("FinanceAnalytics")
        back()
        compose.awaitRoute("Finances")
        summaryList().performScrollToIndex(0)
        node(hasText(str(R.string.finance_all)) and isSelected())
        direction(R.string.revenues)
        awaitText(net)
        node(analytics).performClick()
        compose.awaitRoute("FinanceAnalytics")
        node(hasText(str(R.string.revenues)) and isSelected())
        back()
        compose.awaitRoute("Finances")
        node(hasText(str(R.string.revenues)) and isSelected())
        direction(R.string.finance_all)
        val last = hasText("Оклад") and hasClickAction()
        summaryList().performScrollToNode(last).performTouchInput { swipeUp() }
        val row = node(last).assertIsDisplayed()
        assertTrue(row.fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithTag("addFinanceButton").fetchSemanticsNode().boundsInRoot.top + 1f)
        shot("pinned")
        val tabsTop = node(hasText(str(R.string.finance_all)) and isSelected()).fetchSemanticsNode().boundsInRoot.top
        node(hasTestTag("financeBalance")).assertIsNotDisplayed()
        row.performTouchInput { click() }
        awaitText(str(R.string.finance_edit_entry))
        back()
        direction(R.string.revenues)
        val incomes = node(hasText(str(R.string.revenues)) and isSelected())
        assertEquals(tabsTop, incomes.fetchSemanticsNode().boundsInRoot.top, 1f)
        node(hasText("Дивиденды")).assertIsDisplayed()
        assertFeedReachesEdges()
        compose.onNode(analytics).assertIsNotDisplayed()
        shot("short")
        desc(R.string.finance_previous)
        node(hasText(str(R.string.finance_empty_period))).assertIsDisplayed()
        assertEquals(tabsTop, incomes.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertFeedReachesEdges()
        compose.onNode(analytics).assertIsNotDisplayed()
        shot("empty")
        act(R.string.finance_current_period)
        summaryList().performTouchInput { swipeRight() }
        node(hasText(str(R.string.expenses)) and isSelected())
        direction(R.string.finance_all)
        val addFromAll = hasTestTag("addFinanceButton") and hasText(str(R.string.finance_add_expense))
        node(addFromAll).performClick()
        compose.awaitRoute("FinanceForm")
        node(hasText(str(R.string.expenses)) and isSelected())
        direction(R.string.revenues)
        node(hasText(str(R.string.revenues)) and isSelected())
        input(R.string.sum, "2500")
        pickCategory(str(R.string.salary))
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        awaitText(32500.toBigDecimal().financeMoney("RUB", signed = true))
        node(hasText(str(R.string.finance_all)) and isSelected())
        // Even after recording income, All defaults to expense.
        node(addFromAll).performClick()
        compose.awaitRoute("FinanceForm")
        node(hasText(str(R.string.expenses)) and isSelected())
        input(R.string.sum, "500")
        pickCategory("Кафе")
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        awaitText(32000.toBigDecimal().financeMoney("RUB", signed = true))
        node(hasText(str(R.string.finance_all)) and isSelected())
    }

    @Test fun tenthActionSaveLeavesTheFeedVisibleUntilUserNavigation() {
        val app = context.applicationContext as App
        val preview = app.debugInterstitialPaywallEnabled.value
        val counter = context.getSharedPreferences("interstitial_ads", Context.MODE_PRIVATE)
        val count = counter.all["action_count"] as? Int
        val legacy = counter.all["saved_records"] as? Int
        val threshold = InterstitialPolicy.ACTIONS_REQUIRED
        try {
            act(R.string.finance_add_expense)
            pickCategory(str(R.string.food))
            input(R.string.sum, "17")
            // Use the automatic panel as a deterministic stand-in for a loaded ad.
            instrumentation.runOnMainSync { app.setDebugInterstitialPaywallEnabled(true) }
            counter.edit { putInt("action_count", threshold - 1) }
            act(R.string.finance_save_entry)
            compose.awaitRoute("Finances")
            total("17")
            assertEquals(threshold, counter.getInt("action_count", -1))

            act(R.string.goals)
            compose.awaitRoute("RemoveAdsPaywall")
            compose.waitUntil(5_000) { counter.getInt("action_count", -1) == 0 }
            desc(R.string.remove_ads_promo_close)
            compose.awaitRoute("Goals")
        } finally {
            instrumentation.runOnMainSync { app.setDebugInterstitialPaywallEnabled(preview) }
            counter.edit {
                if (count == null) remove("action_count") else putInt("action_count", count)
                if (legacy == null) remove("saved_records") else putInt("saved_records", legacy)
            }
        }
    }

    @Test fun savingAnExpenseKeepsTheVisibleFeedInPlace() {
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, books, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        val today = LedgerDate.today()
        repeat(20) {
            dao.insertFinance(FinanceData(0, 10.toBigDecimal(), Date(), "Item $it", category, "RUB", today))
        }
        act(R.string.debts)
        act(R.string.finances)
        compose.awaitRoute("Finances")
        awaitText(200.toBigDecimal().financeMoney("RUB"))

        fun saveExpense() {
            act(R.string.finance_add_expense)
            pickCategory(str(R.string.food))
            input(R.string.sum, "17")
            act(R.string.finance_save_entry)
            compose.awaitRoute("Finances")
        }

        // total() scrolls to the top, which would hide a lost scroll position.
        saveExpense()
        awaitText(217.toBigDecimal().financeMoney("RUB"))
        val first = node(hasText((-17).toBigDecimal().financeMoney("RUB")) and hasClickAction())
        val filter = node(hasText(str(R.string.finance_all)) and isSelected())
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top >= filter.fetchSemanticsNode().boundsInRoot.bottom)

        summaryList().performScrollToIndex(8)
        val row = hasText("Item 11") and hasClickAction()
        val top = node(row).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top

        saveExpense()
        awaitText(234.toBigDecimal().financeMoney("RUB"))
        val updated = compose.onNode(row).assertIsDisplayed().fetchSemanticsNode()
        assertEquals(top, updated.boundsInRoot.top, 1f)
    }

    @Test fun longFeedKeepsLargeAmountsAndLastOperationAccessible() {
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, "Покупки", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4E6,
        )).toInt()
        val amount = "123456789.12".toBigDecimal()
        repeat(12) {
            dao.insertFinance(FinanceData(0, amount, Date(), "Заказ №$it", category, "RUB", LedgerDate.today()))
        }
        act(R.string.debts)
        act(R.string.finances)
        compose.awaitRoute("Finances")
        val inBalance = hasAnyAncestor(hasTestTag("financeBalance"))
        node(hasText((amount * 12.toBigDecimal()).financeMoney("RUB")) and inBalance)
        node(hasText(0.toBigDecimal().financeMoney("RUB")) and inBalance)
        val list = summaryList()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("large")
        if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            val action = node(hasText(str(R.string.finance_analytics)) and hasClickAction())
            val add = compose.onNodeWithTag("addFinanceButton").fetchSemanticsNode().boundsInRoot
            assertFalse(add.overlaps(action.fetchSemanticsNode().boundsInRoot))
        }
        val last = hasText("Заказ №0") and hasClickAction()
        // A large reminder can occupy the entire first viewport.
        feedWindow().performTouchInput { swipeUp() }
        list.performScrollToNode(last)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5000f) }
        val row = node(last).assertIsDisplayed()
        val bounds = row.fetchSemanticsNode().boundsInRoot
        val add = compose.onNodeWithTag("addFinanceButton").fetchSemanticsNode().boundsInRoot
        val bolt = node(hasContentDescription(str(R.string.finance_quick_entry))).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.bottom <= bolt.top + 1f || bounds.right <= bolt.left)
        assertFalse(bounds.overlaps(add))
        capture("last")
        row.performTouchInput { click() }
        node(hasText(str(R.string.finance_edit_entry)) and hasClickAction())
    }

    @Test fun frequentExpensePrecedesFoodAndLastPresetIsSelectable() {
        val categories = dao.getAllFinanceCategories().filter { it.preset }
        val transportLabel = str(R.string.preset_transport)
        val communicationsLabel = str(R.string.preset_communications)
        val transport = categories.single { it.name == "Transport" }
        dao.insertFinance(FinanceData(0, 1.toBigDecimal(), Date(), null, transport.id, "EUR", LedgerDate.today()))
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        openCategoryPicker()
        val first = node(hasText(transportLabel) and hasClickAction()).assertIsDisplayed()
        val food = node(hasText(str(R.string.food)) and hasClickAction()).assertIsDisplayed()
        assertTrue(first.fetchSemanticsNode().boundsInWindow.top < food.fetchSemanticsNode().boundsInWindow.top)
        // Scroll through the trailing padding as well, so the pinned action clears the last row.
        node(hasTestTag("categoryChoices")).performTouchInput {
            swipe(start = percentOffset(.5f, .72f), end = percentOffset(.5f, .18f), durationMillis = 180)
        }
        val last = node(hasText(communicationsLabel) and hasClickAction()).assertIsDisplayed()
        val create = node(hasText(str(R.string.create_new_category)) and hasClickAction()).assertIsDisplayed()
        assertTrue(last.fetchSemanticsNode().boundsInWindow.bottom <= create.fetchSemanticsNode().boundsInWindow.top)
        last.performClick()
        categoryField(communicationsLabel)
    }

    @Test fun categoryNeedsOnlyAName() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        openCategoryPicker()
        act(R.string.create_new_category)
        val name = "Утренний кофе"
        input(R.string.name, name)
        node(hasText("☕") and hasText(str(R.string.category_appearance))).assertIsDisplayed()
        capture("coffee-preview")
        act(R.string.finance_save_category)
        compose.awaitRoute("FinanceForm")
        val selectedCategory = categoryField(name)
        compose.waitUntil(5000) { selectedCategory.isDisplayed() }
        val saved = dao.getAllFinanceCategories().single { it.name == name }
        assertEquals(0x2615, saved.image)
        assertEquals("#BCAAA4", saved.color)
    }

    private fun selectIconGroup(label: Int) {
        val option = hasText(str(label)) and hasClickAction()
        compose.onNodeWithTag("emojiGroups").performScrollToNode(option)
        node(option).performClick()
        compose.waitForIdle()
    }

    @Test fun compactCategoryPickerSettlesAfterFastSwipe() {
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        for (duration in listOf(45L, 80L, 125L)) {
            openCategoryPicker()
            val list = node(hasTestTag("categoryChoices"))
            list.performTouchInput { swipeDown(durationMillis = duration) }
            compose.waitUntil(3000) { compose.onAllNodesWithTag("categoryChoices").fetchSemanticsNodes().isEmpty() }
            categoryField().assertIsDisplayed()
        }
    }

    @Test fun compactCategoryPickerStillClosesOnBack() {
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        openCategoryPicker()
        node(hasTestTag("categoryChoices")).assertIsDisplayed()
        back()
        compose.onNodeWithTag("categoryChoices").assertDoesNotExist()
        categoryField().assertIsDisplayed()
    }

    private fun assertSheetListFillsWindow(list: SemanticsNodeInteraction, label: String) {
        val bounds = list.fetchSemanticsNode().boundsInRoot
        val window = activity { it.window.decorView.height }
        assertEquals(0f, bounds.top, 1f)
        assertEquals(window.toFloat(), bounds.bottom, 1f)
        list.performTouchInput {
            swipe(start = percentOffset(.5f, .6f), end = percentOffset(.5f, .34f), durationMillis = 650)
        }
        compose.waitForIdle()
        capture(label)
        assertEquals(bounds, list.fetchSemanticsNode().boundsInRoot)
    }

    @Test fun fullSheetsKeepScrollGesturesAndCancelOnSystemBack() {
        repeat(24) { index ->
            dao.insertFinanceCategory(FinanceCategoryData(
                0, "Expense $index", FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F4DA,
            ))
        }
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        openCategoryPicker()
        val picker = node(hasTestTag("categoryChoices"))
        picker.performTouchInput { swipeDown() }
        picker.assertIsDisplayed()
        assertSheetListFillsWindow(picker, "category-list")
        back()
        picker.assertDoesNotExist()
        categoryField().assertIsDisplayed()
        openCategoryPicker()
        act(R.string.create_new_category)
        input(R.string.name, "Кофе")
        act(R.string.category_appearance)
        val icons = node(hasTestTag("categoryIcons"))
        icons.performTouchInput { swipeDown() }
        icons.assertIsDisplayed()
        assertSheetListFillsWindow(icons, "appearance-list")
        selectIconGroup(R.string.emoji_tab_sport)
        node(hasText("⚽") and hasClickAction()).assertIsDisplayed().performClick()
        selectIconGroup(R.string.emoji_tab_tech)
        node(hasText("📱") and hasClickAction()).assertIsDisplayed().performClick()
        selectIconGroup(R.string.emoji_tab_pets)
        node(hasText("🐶") and hasClickAction()).assertIsDisplayed().performClick()
        capture("appearance-pets")
        back()
        icons.assertDoesNotExist()
        node(hasText("☕") and hasText(str(R.string.category_appearance))).assertIsDisplayed()
        desc(R.string.back)
        compose.awaitRoute("FinanceForm")
        desc(R.string.cancel)
        categoryField().assertExists()
    }

    @Test fun manualOverridesSurviveNameChangesIndependently() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        openCategoryPicker()
        act(R.string.create_new_category)
        input(R.string.name, "Кофе")
        act(R.string.category_appearance)
        node(hasContentDescription(context.getString(R.string.finance_color, 6))).performScrollTo().performClick()
        node(hasText(str(R.string.category_appearance_done))).assertIsDisplayed().performClick()
        input(R.string.name, "Пицца")
        act(R.string.category_appearance)
        node(hasText("🍕") and isSelected()).assertIsDisplayed()
        node(hasText("🍔") and hasClickAction()).performClick()
        node(hasText(str(R.string.category_appearance_done))).assertIsDisplayed().performClick()
        input(R.string.name, "Такси")
        act(R.string.finance_save_category)
        compose.awaitRoute("FinanceForm")
        val saved = dao.getAllFinanceCategories().single { it.name == "Такси" }
        assertEquals(0x1F354, saved.image)
        assertEquals("#90CAF9", saved.color)
    }

    @Test fun pastingGroupedAmountReplacesSelectedExpenseAndSavesExactValue() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        pickCategory(str(R.string.food))
        val copied = "1 234.56"
        input(R.string.comment, copied)
        val comment = node(hasText(str(R.string.comment)) and hasSetTextAction())
        comment.performClick().performTextInputSelection(TextRange(0, copied.length))
        comment.performSemanticsAction(SemanticsActions.CopyText)

        input(R.string.sum, "5")
        val amount = node(hasText(str(R.string.sum)) and hasSetTextAction())
        amount.performClick().performTextInputSelection(TextRange(0, 1))
        amount.performSemanticsAction(SemanticsActions.PasteText)
        amount.assertTextContains(copied)
        capture("pasted-amount")
        act(R.string.finance_save_entry)
        total("1234.56")
        awaitText(copied)
        capture("pasted-feed")
        val saved = dao.getAllFinances().single { it.id !in baselineEntries }
        assertEquals(copied, saved.info)
        assertEquals("1234.56".toBigDecimal(), saved.sum)
    }

    @Test fun malformedAmountKeepsTheWholeDraftAndCannotSavePreviousValue() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        val amount = node(hasText(str(R.string.sum)) and hasSetTextAction())
        pickCategory(str(R.string.food))
        for (input in listOf("1234.56", "1\u00A0234", "1\u202F234\u202F567,89", "12 34", "12  345", "1.2 34",
            "1 234.567", "1 234 567 890 123 456 789", "1,216.52x")) {
            amount.performTextReplacement(input)
            amount.assertTextContains(input)
        }
        act(R.string.finance_save_entry)
        amount.assertTextContains("1,216.52x")
        assertTrue(dao.getAllFinances().none { it.id !in baselineEntries })
        amount.performTextReplacement("1 216.52")
        act(R.string.finance_save_entry)
        total("1216.52")
        assertEquals("1216.52".toBigDecimal(), dao.getAllFinances().single { it.id !in baselineEntries }.sum)
    }

    @Test fun saveAnotherAnalyticsCountsOpeningsAndAcceptedClicks() {
        val app = context.applicationContext as App
        val previous = app.entryAnalytics
        val events = mutableListOf<Pair<String, Map<String, String>>>()
        val action = mapOf("screen" to "finance_form", "action" to "save_and_add_another")
        val shown = "action_shown" to action
        val pressed = "action_pressed" to action
        app.entryAnalytics = EntryAnalytics(true) { name, parameters ->
            if (parameters["screen"] != "finances") events.add(name to parameters)
        }
        try {
            direction(R.string.expenses)
            assertTrue(events.isEmpty())
            act(R.string.finance_add_expense)
            val button = hasText(str(R.string.finance_save_another)) and hasClickAction()
            node(button).assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(shown), events) }
            val orientation = activity { it.requestedOrientation }
            activity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(10_000) {
                onActivity { it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE } == true
            }
            compose.awaitRoute("FinanceForm")
            node(hasSetTextAction() and hasText(str(R.string.comment))).performScrollTo()
            node(hasSetTextAction() and hasText(str(R.string.sum))).performScrollTo()
            activity { it.requestedOrientation = orientation }
            compose.waitUntil(10_000) {
                onActivity { it.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT } == true
            }
            compose.awaitRoute("FinanceForm")
            val task = requireNotNull(context.getSystemService(ActivityManager::class.java)).appTasks.first()
            activity { it.moveTaskToBack(true) }
            compose.waitUntil(10_000) { onActivity { true } == null }
            task.moveToFront()
            compose.awaitRoute("FinanceForm")
            currency("RUB", R.string.eur, returnRoute = "FinanceForm")
            act(R.string.finance_save_another) // Validation fails, but the click counts.
            awaitText(str(R.string.repayment_invalid))
            compose.runOnIdle { assertEquals(listOf(shown, pressed), events) }
            pickCategory(str(R.string.food))
            input(R.string.sum, "42")
            input(R.string.comment, note)
            node(button).performSemanticsAction(SemanticsActions.OnClick) { click ->
                click()
                click() // Same frame, before Compose disables the button.
            }
            categoryField()
            desc(R.string.back)
            compose.awaitRoute("Finances")
            awaitText(note)
            editEntry(note)
            compose.awaitRoute("FinanceForm")
            compose.onNode(button).assertDoesNotExist()
            desc(R.string.back)
            compose.awaitRoute("Finances")
            compose.runOnIdle { assertEquals(listOf(shown, pressed, pressed), events) }
            act(R.string.finance_add_expense)
            node(button).assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(shown, pressed, pressed, shown), events) }
        } finally {
            app.entryAnalytics = previous
        }
    }

    @Test fun saveAnotherAnalyticsDoesNotRequireAWorkingSdk() {
        val disabled = EntryAnalytics(false) { _, _ -> fail("Disabled analytics called the sender") }
        val failing = EntryAnalytics(true) { _, _ -> error("Unavailable SDK") }
        for (analytics in listOf(disabled, failing)) {
            analytics.saveAnotherShown()
            analytics.saveAnotherPressed()
            analytics.entrySaved(
                EntryType.INCOME,
                EntrySource.MAIN,
                action = EntryAction.SAVE_ANOTHER,
            )
        }
    }

    @Test fun saveAnotherExpenseClearsFieldsAndFinishesWithBothPurchases() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        pickCategory(str(R.string.food))
        input(R.string.sum, "42")
        input(R.string.comment, note)
        node(hasText(str(R.string.finance_save_another))).assertIsDisplayed().performClick()

        categoryField()
        node(hasSetTextAction() and hasText(str(R.string.sum)) and isFocused()).assertIsDisplayed()
        compose.onNodeWithText("42").assertDoesNotExist()
        compose.onNodeWithText(note).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.repayment_invalid)).assertDoesNotExist()
        val message = context.getString(R.string.finance_expense_saved, 42.toBigDecimal().financeMoney("RUB"))
        val confirmation = node(hasText(message)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val amount = node(hasSetTextAction() and hasText(str(R.string.sum))).fetchSemanticsNode().boundsInRoot
        assertEquals(amount.left, confirmation.left, 1f)
        assertEquals(amount.right, confirmation.right, 1f)
        node(hasContentDescription(str(R.string.back))).assertIsEnabled()
        capture("next-expense")
        val title = node(hasText(str(R.string.finance_new_expense))).assertIsDisplayed()
        assertTrue(title.fetchSemanticsNode().boundsInRoot.width < confirmation.width)
        compose.onNodeWithText(message).assertDoesNotExist()
        input(R.string.sum, "15")
        pickCategory(str(R.string.food))
        act(R.string.finance_save_entry)
        total("57")
        val created = dao.getAllFinances().filter { it.id !in baselineEntries }
        assertEquals(2, created.size)
        assertEquals(note, created.single { it.sum.toInt() == 42 }.info)
        assertTrue(created.single { it.sum.toInt() == 15 }.info.isNullOrEmpty())
    }

    @Test fun backAfterSaveAnotherShowsIncomeInItsCurrencyAndDay() {
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        currency("RUB", R.string.eur, returnRoute = "FinanceForm")
        desc(R.string.finance_previous_day)
        pickCategory(str(R.string.salary))
        input(R.string.sum, "17,50")
        act(R.string.finance_save_another)
        categoryField()
        node(hasText(str(R.string.revenues)) and isSelected())
        awaitText("EUR")
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
        total("17.5", "EUR")
        val entry = dao.getAllFinances().single { it.id !in baselineEntries }
        assertEquals(FinancePeriod(FinanceInterval.DAY, LedgerDate.today()).shifted(-1).day, entry.calendarDay)
    }

    @Test fun expenseRoundTripAndExactPeriodBalances() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "255,75")
        input(R.string.comment, note)
        openCategoryPicker()
        act(R.string.create_new_category)
        node(hasSetTextAction() and hasText(str(R.string.name))).performTextReplacement(books)
        act(R.string.category_appearance)
        node(hasText("📚") and isSelected()).assertIsDisplayed()
        selectIconGroup(R.string.emoji_tab_food)
        node(hasText("☕") and hasClickAction()).performClick()
        desc(R.string.cancel)
        act(R.string.category_appearance)
        node(hasText("📚") and isSelected()).assertIsDisplayed()
        node(hasContentDescription(context.getString(R.string.finance_color, 10))).performScrollTo().performClick()
        node(hasText(str(R.string.category_appearance_done))).assertIsDisplayed().performClick()
        act(R.string.finance_save_category)
        compose.awaitRoute("FinanceForm")
        categoryField(books)
        compose.onNodeWithText(str(R.string.create_new_category)).assertDoesNotExist()
        awaitText("255,75")
        awaitText(note)
        act(R.string.finance_save_entry)
        total("255.75")
        capture("summary")
        val id = dao.getAllFinances().single { it.info == note }.id
        val entryRow = node(hasText(note) and hasClickAction()).assertIsDisplayed()
        instrumentation.uiAutomation.waitForIdle(260, 4000)
        capture("feed-entry")
        entryRow.performTouchInput {
            click(Offset(width - 12.dp.toPx(), center.y))
        }
        node(hasText(str(R.string.finance_edit_entry)) and hasClickAction()).assertIsDisplayed()
        capture("entry-actions")
        act(R.string.finance_edit_entry)
        input(R.string.sum, "300")
        act(R.string.finance_save_entry)
        awaitText(note)
        assertEquals(id, dao.getAllFinances().single { it.info == note }.id)
        total("300")
        act(note)
        act(R.string.delete)
        act(R.string.delete)
        awaitText(str(R.string.finance_empty_period))
        total("0")
    }

    @Test fun reclassifiesAnExpenseWithoutDuplicatingIt() {
        reclassifyEntry(FinanceCategoryStateData.EXPENSE, R.string.expenses, R.string.finance_add_expense,
            "Taxi", "Groceries", screenshot = true)
    }

    @Test fun reclassifiesAnIncomeWithoutDuplicatingIt() {
        reclassifyEntry(FinanceCategoryStateData.INCOME, R.string.revenues, R.string.finance_add_income,
            "Paycheck", "Bonus", screenshot = false)
    }

    private fun reclassifyEntry(
        type: FinanceCategoryStateData,
        tab: Int,
        add: Int,
        source: String,
        destination: String,
        screenshot: Boolean,
    ) {
        dao.insertFinanceCategory(FinanceCategoryData(0, source, type, "#C5E1A5", 0x1F4DA))
        val targetId = dao.insertFinanceCategory(
            FinanceCategoryData(0, destination, type, "#FFCCBC", 0x1F4DA),
        ).toInt()
        dao.insertFinanceCategory(
            FinanceCategoryData(0, "Archived target", type, "#FFCCBC", 0x1F4DA, archived = true),
        )
        val otherType = if (type == FinanceCategoryStateData.INCOME)
            FinanceCategoryStateData.EXPENSE else FinanceCategoryStateData.INCOME
        dao.insertFinanceCategory(FinanceCategoryData(0, "Other type", otherType, "#FFCCBC", 0x1F4DA))

        direction(tab)
        act(add)
        input(R.string.sum, "128")
        input(R.string.comment, note)
        pickCategory(source)
        act(R.string.finance_save_entry)
        total("128")
        val original = dao.getAllFinances().single { it.info == note }
        openPeriod(source)
        editEntry(note)
        categoryField(source).assertExists()
        openCategoryPicker()
        node(hasText(source) and isSelected()).assertExists()
        compose.onNodeWithContentDescription(categoryActionsDescription(source)).assertDoesNotExist()
        compose.onNodeWithText("Archived target").assertDoesNotExist()
        compose.onNodeWithText("Other type").assertDoesNotExist()
        desc(R.string.cancel)
        categoryField(source).assertExists()

        pickCategory(destination)
        back()
        compose.awaitRoute("FinanceHistory")
        awaitText(note)
        assertEquals(original, dao.getAllFinances().single { it.info == note })

        editEntry(note)
        pickCategory(destination)
        val save = node(hasText(str(R.string.finance_save_entry)) and hasClickAction())
        if (screenshot) capture("reclassify-expense")
        save.performClick()
        compose.awaitRoute("FinanceHistory")
        awaitText(str(R.string.finance_empty_period))
        assertEquals(original.copy(financeCategoryId = targetId), dao.getAllFinances().single { it.info == note })
        returnToFeed()
        total("128")
        compose.onNodeWithText(source).assertDoesNotExist()
        openPeriod(destination)
        awaitText(note)
    }

    @Test fun overviewAndPagesFollowTheSelectedPeriod() {
        val today = LedgerDate.today()
        val previous = FinancePeriod(FinanceInterval.DAY, today).shifted(-8).day
        fun entry(name: String, direction: FinanceCategoryStateData, day: String, amount: Int, color: String = "#C5E1A5") {
            val category = dao.insertFinanceCategory(FinanceCategoryData(0, name, direction, color, 0x1F4DA)).toInt()
            dao.insertFinance(FinanceData(0, amount.toBigDecimal(), Date(), null, category, "RUB", day))
        }
        entry("Expense today", FinanceCategoryStateData.EXPENSE, today, 36)
        entry("Other expense", FinanceCategoryStateData.EXPENSE, today, 9, "#FFCCBC")
        entry("Income today", FinanceCategoryStateData.INCOME, today, 60)
        entry("Other income", FinanceCategoryStateData.INCOME, today, 30, "#B3E5FC")
        repeat(16) { entry("Earlier expense $it", FinanceCategoryStateData.EXPENSE, previous, 16 - it) }
        act(R.string.debts)
        act(R.string.finances)
        direction(R.string.expenses)
        val incomeTab = node(hasText(str(R.string.revenues)) and hasClickAction())
        val expenseTab = node(hasText(str(R.string.expenses)) and isSelected()).assertIsDisplayed()
        val overviewTitle = node(hasText(str(R.string.finance_period_total))).assertIsDisplayed()
        val expenseTabBounds = expenseTab.fetchSemanticsNode().boundsInRoot
        val incomeTabBounds = incomeTab.fetchSemanticsNode().boundsInRoot
        assertTrue(expenseTabBounds.left < incomeTabBounds.left)
        assertTrue(overviewTitle.fetchSemanticsNode().boundsInRoot.bottom <= expenseTabBounds.top)
        fun overviewLabel(id: Int) = compose.onAllNodesWithText(str(id)).fetchSemanticsNodes()
            .firstOrNull { it.boundsInRoot.bottom <= expenseTabBounds.top }?.boundsInRoot
        val overviewIncome = overviewLabel(R.string.revenues)
        val overviewExpenses = overviewLabel(R.string.expenses)
        if (overviewIncome == null) {
            assertNull(overviewExpenses)
        } else {
            assertTrue(overviewIncome.left < requireNotNull(overviewExpenses).left)
        }
        direction(R.string.revenues)
        incomeTab.assertIsSelected()
        total("90")
        awaitText(45.toBigDecimal().financeMoney("RUB", signed = true))
        act(R.string.finance_analytics)
        compose.awaitRoute("FinanceAnalytics")
        val share = java.text.NumberFormat.getInstance(context.regionalDateLocale()).format(66.7)
        val incomeCategory = hasText("Income today") and hasText(context.getString(R.string.finance_share_of_total, share))
        val shares = node(hasText(str(R.string.finance_category_shares)))
        val bounds = shares.fetchSemanticsNode().boundsInRoot
        shares.performTouchInput { click(center) }
        assertEquals(bounds, shares.fetchSemanticsNode().boundsInRoot)
        shares.performTouchInput { click(Offset(center.x + height * .35f, center.y)) }
        node(hasText(str(R.string.finance_category_shares)) and hasText("Income today")).assertIsDisplayed()
        summaryList().performScrollToNode(incomeCategory)
        node(incomeCategory).performClick()
        compose.awaitRoute("FinanceHistory")
        awaitText("Income today")
        back()
        compose.awaitRoute("FinanceAnalytics")
        summaryList().performTouchInput { swipeRight() }
        node(hasText(str(R.string.expenses)) and isSelected()).assertIsDisplayed()
        node(hasText("Expense today") and hasText(context.getString(R.string.finance_share_of_total, 80))).assertIsDisplayed()
        compose.onNodeWithText("Income today").assertDoesNotExist()
        back()
        compose.awaitRoute("Finances")
        incomeTab.assertIsSelected()
        summaryList().performTouchInput { swipeRight() }
        total("45")

        act(LedgerDate.display(today))
        for (option in listOf(R.string.day, R.string.week, R.string.month, R.string.year_full, R.string.finance_date_range)) {
            node(hasText(str(option)) and hasClickAction()).assertIsDisplayed()
        }
        node(hasText(str(R.string.day)) and isSelected()).assertIsDisplayed()
        capture("inline-interval-day")
        act(R.string.week)
        node(hasText(str(R.string.week)) and isSelected()).assertIsDisplayed()
        capture("inline-interval-week")
        val week = FinancePeriod(FinanceInterval.WEEK, today)
        val previousWeek = week.shifted(-1)
        act(R.string.finance_choose_week)
        val month = FinancePeriod(FinanceInterval.MONTH, today).days()
        if (previousWeek.days().endInclusive < month.start) desc(R.string.finance_previous_month)
        val weekOption = node(hasText(previousWeek.days().weekPickerLabel(context)) and hasClickAction()).performScrollTo()
        instrumentation.uiAutomation.waitForIdle(260, 4000)
        capture("week-picker")
        weekOption.performClick()
        node(hasText(periodLabel(previousWeek)) and hasClickAction()).assertIsDisplayed()
        back()
        node(hasText(LedgerDate.display(today)) and hasClickAction()).assertIsDisplayed()
        repeat(8) { desc(R.string.finance_previous) }
        total("136")
        awaitText((-136).toBigDecimal().financeMoney("RUB"))
        val list = summaryList()
        list.performScrollToNode(hasText("Earlier expense 0"))
        overviewTitle.assertIsNotDisplayed()
        expenseTab.assertIsDisplayed()
        list.performScrollToIndex(0)
        val date = node(hasText(LedgerDate.display(previous)) and hasClickAction())
        val currentPeriod = (hasText(str(R.string.finance_current_period)) or
            hasContentDescription(str(R.string.finance_current_period))) and hasClickAction()
        val currentPeriodAction = node(currentPeriod).assertIsDisplayed()
        val returnBounds = currentPeriodAction.fetchSemanticsNode().boundsInRoot
        val previousArrow = node(hasContentDescription(str(R.string.finance_previous))).fetchSemanticsNode().boundsInRoot
        val nextArrow = node(hasContentDescription(str(R.string.finance_next))).fetchSemanticsNode().boundsInRoot
        assertTrue(returnBounds.left >= date.fetchSemanticsNode().boundsInRoot.right)
        assertTrue(returnBounds.right <= nextArrow.left)
        assertEquals(previousArrow.width, returnBounds.width, 1f)
        capture("current-period")
        currentPeriodAction.performTouchInput { click(Offset(8.dp.toPx(), center.y)) }
        awaitText(LedgerDate.display(today))
        total("45")
        awaitText(45.toBigDecimal().financeMoney("RUB", signed = true))
        compose.onNode(currentPeriod).assertDoesNotExist()

        desc(R.string.finance_previous)
        val returnAction = node(currentPeriod)
        val fabTop = compose.onNodeWithTag("addFinanceButton").fetchSemanticsNode().boundsInRoot.top
        val covered = returnAction.fetchSemanticsNode().boundsInRoot.bottom - fabTop
        if (covered > 0f) {
            val clearance = with(compose.density) { 8.dp.toPx() }
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, covered + clearance) }
        }
        assertTrue(returnAction.fetchSemanticsNode().boundsInRoot.bottom <= fabTop + 1f)
        returnAction.performTouchInput { click(Offset(width - 8.dp.toPx(), center.y)) }
        node(hasText(LedgerDate.display(today)) and hasClickAction()).assertIsDisplayed()
        compose.onNode(currentPeriod).assertDoesNotExist()
    }

    @Test fun emptyPeriodKeepsTheExpenseAndIncomeHeadingsCompact() {
        val today = LedgerDate.today()
        val yesterday = FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day
        val pages = listOf(
            R.string.expenses to FinanceCategoryStateData.EXPENSE,
            R.string.revenues to FinanceCategoryStateData.INCOME,
        )
        for ((_, direction) in pages) {
            val category = dao.insertFinanceCategory(
                FinanceCategoryData(0, "Layout ${direction.name}", direction, "#C5E1A5", 0x1F4DA),
            ).toInt()
            dao.insertFinance(FinanceData(0, 12.toBigDecimal(), Date(), null, category, "RUB", today))
        }
        act(R.string.debts)
        act(R.string.finances)

        for ((tab, page) in pages) {
            direction(tab)
            total("12")
            val heading = node(hasText(str(tab)) and isSelected())
            val balance = node(hasTestTag("financeBalance"))
            val height = balance.fetchSemanticsNode().boundsInRoot.height
            desc(R.string.finance_previous)
            awaitText(str(R.string.finance_empty_period))
            node(hasText(LedgerDate.display(yesterday)) and hasClickAction()).assertIsDisplayed()
            assertEquals(height, balance.fetchSemanticsNode().boundsInRoot.height, 1f)
            heading.assertIsSelected()
            act(R.string.finance_analytics)
            compose.awaitRoute("FinanceAnalytics")
            node(hasText(str(tab)) and isSelected())
            compose.onNodeWithText(str(R.string.finance_category_shares)).assertDoesNotExist()
            back()
            compose.awaitRoute("Finances")
            act(R.string.finance_current_period)
            node(hasText("Layout ${page.name}")).assertIsDisplayed()
            assertEquals(height, balance.fetchSemanticsNode().boundsInRoot.height, 1f)
        }
    }

    @Test fun addButtonsBelongToThePageAndOpenItsOperation() {
        val expense = hasText(str(R.string.finance_add_expense)) and hasClickAction()
        val income = hasText(str(R.string.finance_add_income)) and hasClickAction()
        val incomeTab = hasText(str(R.string.revenues)) and hasClickAction()
        val expenseTab = hasText(str(R.string.expenses)) and hasClickAction()
        direction(R.string.revenues)
        node(income and hasTestTag("addFinanceButton")).performClick()
        awaitText(str(R.string.finance_new_income))
        val incomeBounds = node(incomeTab).assertIsSelected().fetchSemanticsNode().boundsInRoot
        val expenseBounds = node(expenseTab).assertIsNotSelected().fetchSemanticsNode().boundsInRoot
        assertTrue(expenseBounds.left < incomeBounds.left)
        capture("income-form-accent")
        node(expenseTab).performClick()
        awaitText(str(R.string.finance_new_expense))
        node(expenseTab).assertIsSelected()
        capture("expense-form-accent")
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
        node(incomeTab).assertIsSelected()
        val previous = activity { it.also { activity -> activity.recreate() } }
        compose.waitUntil(15_000) { onActivity { it !== previous } == true }
        compose.awaitRoute("Finances")
        node(incomeTab).assertIsSelected()
        summaryList().performTouchInput { swipeRight() }
        node(expense and hasTestTag("addFinanceButton")).performClick()
        awaitText(str(R.string.finance_new_expense))
        node(expenseTab).assertIsSelected()
        node(incomeTab).performClick()
        awaitText(str(R.string.finance_new_income))
        node(incomeTab).assertIsSelected()
        input(R.string.sum, "35")
        pickCategory(str(R.string.salary))
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        total("35")
        node(incomeTab and isSelected()).assertIsDisplayed()
    }

    @Test fun dateRangeMovesTheFirstCalendarAndKeepsApplyInPlace() {
        act(LedgerDate.display(LedgerDate.today()))
        val range = node(hasText(str(R.string.finance_date_range)) and isSelectable())
        val day = node(hasText(str(R.string.day)) and isSelectable())
        val apply = node(hasText(str(R.string.finance_apply_period)))
        val end = compose.onNodeWithText(str(R.string.finance_range_end))
        fun top(label: Int) = compose.onNodeWithText(str(label)).fetchSemanticsNode().boundsInWindow.top
        val initial = top(R.string.finance_period_day)
        val button = apply.fetchSemanticsNode().boundsInWindow.bottom
        fun assertButtonAnchored() = assertEquals(button, apply.fetchSemanticsNode().boundsInWindow.bottom, 2f)

        val expanded: Float
        compose.mainClock.autoAdvance = false
        try {
            range.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(112)
            val opening = top(R.string.finance_range_start)
            assertButtonAnchored()
            compose.mainClock.advanceTimeBy(300)
            expanded = top(R.string.finance_range_start)
            assertTrue("Opening: $initial → $opening → $expanded", expanded < opening && opening < initial)
            end.assertIsDisplayed().assertIsEnabled()
            assertButtonAnchored()

            range.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(80)
            assertEquals(expanded, top(R.string.finance_range_start), 1f)
            day.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(112)
            val closing = top(R.string.finance_period_day)
            assertTrue("Closing: $expanded → $closing → $initial", expanded < closing && closing < initial)
            assertButtonAnchored()

            // Reverse while the second row is disappearing, then let Compose settle.
            range.performSemanticsAction(SemanticsActions.OnClick)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(expanded, top(R.string.finance_range_start), 1f)
        end.assertIsDisplayed().assertIsEnabled()
        day.performClick()
        end.assertDoesNotExist()
        assertEquals(initial, top(R.string.finance_period_day), 1f)
        assertButtonAnchored()
    }

    @Test fun switchingBetweenFixedPeriodsAndDateRangeMovesSheetInOneDirection() {
        act(LedgerDate.display(LedgerDate.today()))
        val header = compose.onNodeWithText(str(R.string.finance_period), useUnmergedTree = true)
        fun top() = header.fetchSemanticsNode().boundsInWindow.top
        fun select(label: Int) = node(hasText(str(label)) and isSelectable())
            .performSemanticsAction(SemanticsActions.OnClick)

        fun assertTransition(label: Int, direction: Int) {
            val initial = top()
            compose.mainClock.autoAdvance = false
            try {
                select(label)
                var previous = initial
                repeat(20) {
                    compose.mainClock.advanceTimeByFrame()
                    val current = top()
                    assertTrue("Sheet reversed direction: $previous → $current",
                        (current - previous) * direction >= -1f)
                    previous = current
                }
                assertTrue("Sheet did not move: $initial → $previous", (previous - initial) * direction > 1f)
            } finally {
                compose.mainClock.autoAdvance = true
            }
        }

        for (fixed in listOf(R.string.month, R.string.year_full)) {
            select(fixed)
            assertTransition(R.string.finance_date_range, direction = -1)
            assertTransition(fixed, direction = 1)
        }
    }

    @Test fun customDateRangeIncludesBothEndsAndStepsByItsLength() {
        direction(R.string.expenses)
        val first = "2026-01-31"
        val last = "2026-02-02"
        val period = FinancePeriod(FinanceInterval.DATE_RANGE, first, last)
        val category = dao.insertFinanceCategory(FinanceCategoryData(0, books,
            FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA)).toInt()
        for ((day, amount) in listOf("2026-01-30" to 7, first to 12, last to 13, "2026-02-03" to 19)) {
            dao.insertFinance(FinanceData(0, amount.toBigDecimal(), Date(), null, category, "RUB", day))
        }
        act(R.string.debts)
        act(R.string.finances)
        act(LedgerDate.display(LedgerDate.today()))
        act(R.string.finance_date_range)
        node(hasText(str(R.string.finance_date_range)) and isSelected()).assertIsDisplayed()
        act(R.string.finance_range_start)
        chooseCalendarDay("2026-02-04")
        act(R.string.finance_range_end)
        chooseCalendarDay(last)
        node(hasText(str(R.string.finance_range_invalid))).assertIsDisplayed()
        node(hasText(str(R.string.finance_apply_period))).assertIsNotEnabled()

        act(R.string.finance_range_start)
        chooseCalendarDay(first)
        capture("range-draft")
        act(R.string.finance_apply_period)
        node(hasText(periodLabel(period)) and hasClickAction()).assertIsDisplayed()
        total("25")
        awaitText((-25).toBigDecimal().financeMoney("RUB"))
        desc(R.string.finance_next)
        total("19")
        awaitText((-19).toBigDecimal().financeMoney("RUB"))
        node(hasText(periodLabel(period.shifted(1))) and hasClickAction()).assertIsDisplayed()
        act(R.string.finance_current_period)
        node(hasText(periodLabel(period.atToday(LedgerDate.today()))) and hasClickAction()).assertIsDisplayed()
    }

    @Test fun currencyPickerFollowsAddedAndDeletedRecords() {
        assertCurrencyUnavailable("RUB", "JPY")
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        currency("RUB", R.string.jpy, returnRoute = "FinanceForm")
        pickCategory(str(R.string.food))
        input(R.string.sum, "125")
        input(R.string.comment, note)
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        total("125", "JPY")

        currency("JPY", R.string.rub)
        currency("RUB", R.string.jpy)
        openPeriod(str(R.string.food))
        act(note)
        act(R.string.delete)
        act(R.string.delete)
        awaitText(str(R.string.finance_empty_period))
        returnToFeed()
        assertCurrencyUnavailable("RUB", "JPY")
    }

    @Test fun cancellingCurrencySelectionKeepsTheFinanceFilters() {
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, "Past expenses", FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        val day = "2000-01-01"
        dao.insertFinance(FinanceData(
            0, 1.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)), null, category, "EUR", day,
        ))
        act(R.string.debts)
        act(R.string.finances)
        val yesterday = FinancePeriod(FinanceInterval.DAY, LedgerDate.today()).shifted(-1).day
        desc(R.string.finance_previous)
        direction(R.string.revenues)
        val ruble = node(hasText("RUB") and hasClickAction())
        ruble.assert(hasAnyAncestor(hasTestTag("financeBalance"))).performClick()
        compose.awaitRoute("Currencies")
        desc(R.string.back)
        compose.awaitRoute("Finances")
        node(hasText(str(R.string.revenues)) and isSelected()).assertIsDisplayed()
        node(hasText(LedgerDate.display(yesterday)) and hasClickAction()).assertIsDisplayed()
        ruble.assertIsDisplayed()

        val defaultCurrency = prefs.getString("default_currency", null)
        currency("RUB", R.string.eur)
        node(hasText("EUR") and hasClickAction()).assert(hasAnyAncestor(hasTestTag("financeBalance")))
        node(hasText(str(R.string.revenues)) and isSelected()).assertIsDisplayed()
        node(hasText(LedgerDate.display(yesterday)) and hasClickAction()).assertIsDisplayed()
        assertEquals(defaultCurrency, prefs.getString("default_currency", null))
    }

    @Test fun categoryDayTotalsFollowTheSelectedCurrencyAndPeriod() {
        val category = dao.insertFinanceCategory(FinanceCategoryData(
            0, "Кафе", FinanceCategoryStateData.EXPENSE, "#D5E7F0", 0x2615,
        )).toInt()
        val today = FinancePeriod(FinanceInterval.DAY, LedgerDate.today())
        val yesterday = today.shifted(-1)
        fun add(day: String, sum: Int, note: String, currency: String = "RUB") {
            dao.insertFinance(FinanceData(0, sum.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
                note, category, currency, day))
        }
        add(yesterday.day, 2340, "Ужин с друзьями")
        add(today.day, 1260, "Обед")
        add(today.day, 270, "Капучино")
        add(today.day, 10, "Другая валюта", "USD")
        act(R.string.debts)
        act(R.string.finances)
        openPeriod("Кафе")
        total("1530")
        node(hasTestTag("dayTotal-${today.day}") and hasText((-1530).toBigDecimal().financeMoney("RUB")))
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("category-today")
        val previous = node(hasContentDescription(str(R.string.finance_previous)))
        compose.mainClock.autoAdvance = false
        try {
            previous.performClick()
            compose.mainClock.advanceTimeBy(128)
            if (android.provider.Settings.Global.getFloat(context.contentResolver,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f) {
                val old = 1530.toBigDecimal().financeMoney("RUB").substringBeforeLast('\u00a0')
                val new = 2340.toBigDecimal().financeMoney("RUB").substringBeforeLast('\u00a0')
                val layers = compose.onAllNodes(hasText(old) or hasText(new), useUnmergedTree = true)
                    .fetchSemanticsNodes()
                assertTrue(layers.any { it.config[SemanticsProperties.Text].first().text == old })
                assertTrue(layers.any { it.config[SemanticsProperties.Text].first().text == new })
                capture("category-amount-motion")
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        total("2340")
        act(R.string.finance_current_period)
        total("1530")
        showLastTwoDays()
        total("3870")
        compose.onNodeWithText("Другая валюта").assertDoesNotExist()
        instrumentation.uiAutomation.waitForIdle(400, 4000)
        capture("category-days")
        node(verticalList).performScrollToNode(hasText("Ужин с друзьями"))
        node(hasText("Ужин с друзьями") and hasClickAction()).performClick()
        act(R.string.delete)
        act(R.string.delete)
        total("1530")
        compose.onNodeWithTag("dayTotal-${yesterday.day}").assertDoesNotExist()
        val range = FinancePeriod(FinanceInterval.DATE_RANGE, yesterday.day, today.day)
        act(range.label(context.regionalDateLocale()))
        act(R.string.day)
        act(R.string.finance_apply_period)
        desc(R.string.finance_previous)
        awaitText(str(R.string.finance_empty_period))
        returnToFeed()
        total("1530")
    }

    @Test fun outsidePeriodHistoryAndIncomeEditing() {
        direction(R.string.expenses)
        dao.insertFinanceCategory(FinanceCategoryData(0, books,
            FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA))
        act(R.string.finance_add_expense)
        pickCategory(books)
        input(R.string.sum, "3")
        act(R.string.finance_save_entry)
        total("3")
        desc(R.string.finance_previous)
        total("0")
        act(R.string.finance_add_expense)
        pickCategory(books)
        input(R.string.sum, "2")
        input(R.string.comment, "Yesterday")
        act(R.string.finance_save_entry)
        total("2")
        act(R.string.finance_current_period)
        total("3")
        openPeriod(books)
        showLastTwoDays()
        awaitText("Yesterday")
        total("5")
        val today = LedgerDate.today()
        val yesterday = FinancePeriod(FinanceInterval.DAY, today).shifted(-1).day
        node(hasTestTag("dayTotal-$today") and hasText((-3).toBigDecimal().financeMoney("RUB")))
        node(hasTestTag("dayTotal-$yesterday") and hasText((-2).toBigDecimal().financeMoney("RUB")))
        awaitText(str(R.string.finance_today))
        awaitText(str(R.string.finance_yesterday))
        act(R.string.finance_add_entry)
        categoryField(books)
        awaitText("RUB")
        input(R.string.sum, "1,25")
        input(R.string.comment, "From history")
        act(R.string.finance_save_entry)
        awaitText("From history")
        total("6.25")
        compose.hideKeyboardBeforeBack(activity { it.window })
        returnToFeed()
        total("4.25")
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        currency("RUB", R.string.eur, returnRoute = "FinanceForm")
        pickCategory(str(R.string.salary))
        input(R.string.sum, "17,50")
        act(R.string.finance_save_entry)
        total("17.5", "EUR")
        openPeriod(str(R.string.salary))
        node(hasText(str(R.string.salary)) and hasText("EUR")).assertIsDisplayed()
        node(hasTestTag("dayTotal-$today") and hasText("17.50".toBigDecimal().financeMoney("EUR", signed = true)))
        editEntry(str(R.string.salary))
        awaitText(str(R.string.salary))
        input(R.string.sum, "18,75")
        act(R.string.finance_save_entry)
        total("18.75", "EUR")
        returnToFeed()
        total("18.75", "EUR")
    }

    @Test fun historyConfirmsIncomeAndExpenseSavedInOtherCategories() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        currency("RUB", R.string.usd, returnRoute = "FinanceForm")
        pickCategory(str(R.string.food))
        input(R.string.sum, "3.40")
        input(R.string.comment, "LastSnack")
        act(R.string.finance_save_entry)
        total("3.40", "USD")
        openPeriod(str(R.string.food))

        fun saveElsewhere(category: String, amount: String, comment: String, income: Boolean) {
            act(R.string.finance_add_entry)
            categoryField(str(R.string.food))
            if (income) direction(R.string.revenues)
            input(R.string.sum, amount)
            pickCategory(category)
            input(R.string.comment, comment)
            act(R.string.finance_save_entry)
            compose.awaitRoute("FinanceHistory")
            total("3.40", "USD")
            awaitText("LastSnack")
            val money = amount.toBigDecimal().financeMoney("USD")
            val message = if (income) R.string.finance_income_saved_in else R.string.finance_expense_saved_in
            node(hasText(context.getString(message, money, category))).assertIsDisplayed()
            capture("history-$comment")
            val saved = dao.getAllFinances().single { it.info == comment }
            assertEquals(0, saved.sum.compareTo(amount.toBigDecimal()))
            assertEquals("USD", saved.currency)
        }
        saveElsewhere(str(R.string.salary), "55.60", "SideShift", income = true)
        saveElsewhere(str(R.string.other), "2.25", "Taxi", income = false)
        act(R.string.finance_add_entry)
        categoryField(str(R.string.food))
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("FinanceHistory")
        compose.onNodeWithText("2.25".toBigDecimal().financeMoney("USD"), substring = true).assertDoesNotExist()
        returnToFeed()
        total("5.65", "USD")
        openPeriod(str(R.string.other))
        awaitText("Taxi")
        returnToFeed()
        direction(R.string.revenues)
        total("55.60", "USD")
        openPeriod(str(R.string.salary))
        awaitText("SideShift")
    }

    @Test fun doubleTapSaveAboveKeyboardReturnsToCategoryHistory() {
        val category = "Gift expenses"
        val categoryId = dao.insertFinanceCategory(FinanceCategoryData(
            0, category, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        val day = LedgerDate.today()
        dao.insertFinance(FinanceData(
            0, 29.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)), null, categoryId, "USD", day,
        ))
        act(R.string.debts)
        act(R.string.finances)
        currency("RUB", R.string.usd)
        openPeriod(category)
        act(R.string.finance_add_entry)
        categoryField(category)

        val amount = node(hasText(str(R.string.sum)) and hasSetTextAction())
        amount.performTouchInput { click() }
        compose.waitUntil(8000) {
            activity {
                ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
        }
        instrumentation.sendStringSync("5.55")
        awaitText("5.55")
        val save = node(hasText(str(R.string.finance_save_entry)) and hasClickAction()).assertIsDisplayed()
        val saveBounds = save.fetchSemanticsNode().boundsInWindow
        val history = compose.onNodeWithTag("FinanceHistory")
        val add = compose.onNodeWithText(str(R.string.finance_add_entry))
        compose.mainClock.autoAdvance = false
        try {
            save.performTouchInput { click() }
            compose.waitUntil(8000) {
                dao.getAllFinances().count { it.financeCategoryId == categoryId } == 2
            }
            // The history is visible during the return transition, but its button must wait.
            compose.mainClock.advanceTimeBy(160)
            add.assertIsDisplayed().assertIsNotEnabled()
            val historyOrigin = history.fetchSemanticsNode().positionInWindow
            history.performTouchInput { click(saveBounds.center - historyOrigin) }
        } finally {
            compose.mainClock.autoAdvance = true
        }

        compose.awaitRoute("FinanceHistory")
        total("34.55", "USD")
        awaitText("-5.55".toBigDecimal().financeMoney("USD"))
        val entries = dao.getAllFinances().filter { it.financeCategoryId == categoryId }
        assertEquals(2, entries.size)
        assertEquals(1, entries.count { it.sum.compareTo("5.55".toBigDecimal()) == 0 })
        compose.waitUntil(8000) {
            activity {
                ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == false
            }
        }
        add.assertIsEnabled().performClick()
        compose.awaitRoute("FinanceForm")
    }

    @Test fun categoryPickerArchivesUsedCategoriesAndDeletesEmptyOnes() {
        direction(R.string.expenses)
        val categoryId = dao.insertFinanceCategory(FinanceCategoryData(
            0, books, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        val day = LedgerDate.today()
        val date = requireNotNull(LedgerDate.localDate(day))
        val retainedNote = "Existing expense"
        dao.insertFinance(FinanceData(0, 4.toBigDecimal(), date, retainedNote, categoryId, "RUB", day))
        val earlierDay = "2001-01-01"
        dao.insertFinance(FinanceData(
            0, 5.toBigDecimal(), requireNotNull(LedgerDate.localDate(earlierDay)), null, categoryId, "EUR", earlierDay,
        ))
        val originalTransactions = dao.getAllFinances().filter { it.financeCategoryId == categoryId }.sortedBy { it.id }
        val unusedCategory = "Temporary category"
        dao.insertFinanceCategory(FinanceCategoryData(
            0, unusedCategory, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        ))
        act(R.string.finance_add_expense)
        pickCategory(books)
        input(R.string.sum, "9")
        input(R.string.comment, note)
        compose.onNodeWithText(str(R.string.delete_category)).assertDoesNotExist()
        openCategoryPicker()
        requestCategoryRemoval(unusedCategory)
        awaitText(str(R.string.delete_category))
        awaitText(context.getString(R.string.finance_delete_empty_category_message, unusedCategory))
        act(R.string.delete)
        awaitCategoryActionsRemoval(unusedCategory)
        node(hasText(books) and isSelected()).assertExists()
        assertTrue(dao.getAllFinanceCategories().none { it.name == unusedCategory })

        requestCategoryRemoval(books)
        awaitText(str(R.string.finance_archive_category))
        awaitText(context.getString(R.string.finance_archive_category_message, books))
        node(hasText(str(R.string.cancel)) and hasClickAction()).performClick()
        node(hasText(books) and isSelected()).assertExists()
        assertFalse(dao.getAllFinanceCategories().single { it.id == categoryId }.archived)

        requestCategoryRemoval(books)
        act(R.string.finance_archive)
        awaitCategoryActionsRemoval(books)
        assertTrue(dao.getAllFinanceCategories().single { it.id == categoryId }.archived)
        assertEquals(originalTransactions, dao.getAllFinances().filter { it.financeCategoryId == categoryId }.sortedBy { it.id })
        desc(R.string.cancel)
        categoryField().assertExists()
        node(hasSetTextAction() and hasText("9")).assertExists()
        node(hasSetTextAction() and hasText(note)).assertExists()
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("Finances")
        total("4")

        openPeriod(books)
        awaitText(retainedNote)
        compose.onNodeWithText(str(R.string.finance_add_entry)).assertDoesNotExist()
        editEntry(retainedNote)
        input(R.string.sum, "6")
        act(R.string.finance_save_entry)
        total("6")
        compose.hideKeyboardBeforeBack(activity { it.window })
        returnToFeed()
        total("6")

        act(R.string.finance_add_expense)
        openCategoryPicker()
        compose.onNodeWithContentDescription(categoryActionsDescription(books)).assertDoesNotExist()
        clickCategoryRow(hasText(str(R.string.finance_archived_categories)) and hasClickAction())
        clickCategoryRow(hasContentDescription(context.getString(R.string.finance_restore_category_named, books)))
        clickCategoryRow(hasText(books) and hasClickAction())
        categoryField(books).assertExists()
        assertFalse(dao.getAllFinanceCategories().single { it.id == categoryId }.archived)
    }

    @Test fun talkBackCanFocusSaveAndEdit() {
        Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 24)
        val configured = android.provider.Settings.Secure.getString(context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        Assume.assumeTrue(configured.contains("talkback", ignoreCase = true))
        val reader = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        compose.waitUntil(10000) {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .any { it.id.contains("talkback", ignoreCase = true) }
        }
        fun focus(label: String) {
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
            val button = requireNotNull(target)
            assertTrue(button.isAccessibilityFocused || button.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS))
            compose.waitUntil(5000) {
                button.refresh() && button.isAccessibilityFocused
            }
        }

        desc(R.string.finance_previous)
        focus(str(R.string.finance_current_period))
        act(R.string.finance_current_period)
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        focus(str(R.string.finance_save_entry))
        input(R.string.sum, "6")
        pickCategory(str(R.string.food))
        act(R.string.finance_save_entry)
        total("6")
        node(hasText(str(R.string.food)) and hasClickAction()).assertIsDisplayed()
        SystemClock.sleep(350)
        focus(str(R.string.food))
        act(R.string.food)
        focus(str(R.string.finance_edit_entry))
    }

    @Test fun cancellingNewExpenseCategoryReturnsToThePickerAndKeepsTheDraft() {
        val category = "Existing expense"
        dao.insertFinanceCategory(FinanceCategoryData(
            0, category, FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F4DA,
        ))
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "125")
        input(R.string.comment, note)
        pickCategory(category)
        openCategoryPicker()
        act(R.string.create_new_category)
        compose.awaitRoute("FinanceCategoryForm")
        desc(R.string.back)
        compose.awaitRoute("FinanceForm")
        val selection = node(hasText(category) and isSelected())
        compose.waitUntil(5000) { selection.isDisplayed() }

        desc(R.string.cancel)
        compose.onNodeWithText(str(R.string.create_new_category)).assertDoesNotExist()
        categoryField(category).assertIsDisplayed()
        awaitText("125")
        awaitText(note)
    }

    @Test fun matchingActiveExpenseCategoryKeepsTheEntireDraft() {
        val name = "Transit QA"
        val id = dao.insertFinanceCategory(FinanceCategoryData(
            0, name, FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F4DA,
        )).toInt()
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        currency("RUB", R.string.usd, returnRoute = "FinanceForm")
        val today = LedgerDate.today()
        val day = "2025-01-31"
        act(LedgerDate.display(today))
        chooseCalendarDay(day)
        input(R.string.sum, "12.34")
        input(R.string.comment, note)
        openCategoryPicker()
        act(R.string.create_new_category)
        compose.awaitRoute("FinanceCategoryForm")
        input(R.string.name, "  tRaNsIt   QA ")
        awaitText(str(R.string.finance_expense_name_taken))
        compose.onNodeWithText(str(R.string.finance_save_category)).assertDoesNotExist()
        node(hasText(context.getString(R.string.finance_use_matching_category, name)) and hasClickAction())
            .performScrollTo().assertIsDisplayed().performClick()
        compose.awaitRoute("FinanceForm")
        categoryField(name).assertIsDisplayed()
        awaitText("12.34")
        awaitText(LedgerDate.display(day))
        awaitText("USD")
        awaitText(note)
        act(R.string.finance_save_entry)
        compose.awaitRoute("Finances")
        val entry = dao.getAllFinances().single { it.id !in baselineEntries }
        assertEquals(id, entry.financeCategoryId)
        assertEquals(0, entry.sum.compareTo("12.34".toBigDecimal()))
        assertEquals(day, entry.calendarDay)
        assertEquals("USD", entry.currency)
        assertEquals(note, entry.info)
        assertEquals(listOf(id), dao.getAllFinanceCategories().filter { it.id !in existingCategories && !it.archived }.map { it.id })
    }

    @Test fun archiveMatchRestoresAndSelectsOnlyAfterExplicitAction() {
        val name = "Historic transit"
        val id = dao.insertFinanceCategory(FinanceCategoryData(
            0, name, FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F4DA, archived = true,
        )).toInt()
        val day = LedgerDate.today()
        dao.insertFinance(FinanceData(0, "18.65".toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
            "First ride", id, "USD", day))
        val first = dao.getAllFinances().single { it.financeCategoryId == id }
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "12,34")
        input(R.string.comment, note)
        openCategoryPicker()
        repeat(2) { attempt ->
            act(R.string.create_new_category)
            compose.awaitRoute("FinanceCategoryForm")
            input(R.string.name, name.uppercase())
            awaitText(context.getString(R.string.finance_name_match_archived, name))
            assertTrue(dao.getAllFinanceCategories().single { it.id == id }.archived)
            if (attempt == 0) {
                desc(R.string.back)
                compose.awaitRoute("FinanceForm")
                assertTrue(dao.getAllFinanceCategories().single { it.id == id }.archived)
            } else {
                act(R.string.finance_restore_and_use_category)
                compose.awaitRoute("FinanceForm")
            }
        }
        categoryField(name).assertIsDisplayed()
        awaitText("12,34")
        awaitText(note)
        assertFalse(dao.getAllFinanceCategories().single { it.id == id }.archived)
        assertEquals(first, dao.getAllFinances().single { it.financeCategoryId == id })
    }

    @Test fun editingCategoryKeepsTransactionsAndTheCurrentDraft() {
        val oldName = "Editing category"
        val newName = "Updated category"
        val categoryId = dao.insertFinanceCategory(FinanceCategoryData(
            0, oldName, FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F4DA,
        )).toInt()
        val day = "2025-01-01"
        dao.insertFinance(FinanceData(0, 12.toBigDecimal(), requireNotNull(LedgerDate.localDate(day)),
            "Existing transaction", categoryId, "RUB", day))
        val original = dao.getAllFinances().single { it.financeCategoryId == categoryId }

        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "125")
        input(R.string.comment, note)
        pickCategory(oldName)
        openCategoryPicker()
        node(hasContentDescription(categoryActionsDescription(oldName)) and hasClickAction()).performScrollTo().performClick()
        act(R.string.finance_edit_category)
        compose.awaitRoute("FinanceCategoryForm")
        input(R.string.name, "Discarded name")
        compose.hideKeyboardBeforeBack(activity { it.window })
        back()
        compose.awaitRoute("FinanceForm")
        node(hasText(oldName) and isSelected()).assertIsDisplayed()
        assertEquals(oldName, dao.getAllFinanceCategories().single { it.id == categoryId }.name)
        node(hasContentDescription(categoryActionsDescription(oldName)) and hasClickAction()).performScrollTo().performClick()
        act(R.string.finance_edit_category)
        compose.awaitRoute("FinanceCategoryForm")
        input(R.string.name, newName)
        act(R.string.category_appearance)
        node(hasText("📚") and isSelected()).assertIsDisplayed()
        node(hasText("🎓") and hasClickAction()).performScrollTo().performClick()
        node(hasContentDescription(context.getString(R.string.finance_color, 1)) and hasClickAction()).performScrollTo().performClick()
        node(hasText(str(R.string.category_appearance_done))).assertIsDisplayed().performClick()
        act(R.string.finance_save_category)
        compose.awaitRoute("FinanceForm")
        node(hasText(newName) and isSelected()).assertIsDisplayed()
        desc(R.string.cancel)
        categoryField(newName).assertIsDisplayed()
        awaitText("125")
        awaitText(note)
        val updated = dao.getAllFinanceCategories().single { it.id == categoryId }
        assertEquals(newName, updated.name)
        assertEquals(0x1F393, updated.image)
        assertEquals("#EF9A9A", updated.color)
        assertEquals(original, dao.getAllFinances().single { it.financeCategoryId == categoryId })
    }

    @Test fun duplicateCategoryHistoriesCanBeInspectedAndMergedWithoutLosingEntries() {
        val name = "Transit history QA"
        val category = FinanceCategoryData(0, name, FinanceCategoryStateData.EXPENSE, "#DBEDCD", 0x1F68C)
        val source = dao.insertFinanceCategory(category).toInt()
        val target = dao.insertFinanceCategory(category).toInt()
        val date = LedgerDate.today()
        val localDate = requireNotNull(LedgerDate.localDate(date))
        dao.insertFinance(FinanceData(0, "18.65".toBigDecimal(), localDate, "First ride", source, "USD", date))
        dao.insertFinance(FinanceData(0, "12.34".toBigDecimal(), localDate, "Second ride", target, "USD", date))
        val original = dao.getAllFinances().filter { it.financeCategoryId in listOf(source, target) }.sortedBy { it.id }
        val firstContext = context.getString(R.string.finance_duplicate_last_expense, "18.65".toBigDecimal().financeMoney("USD"), LedgerDate.display(date))
        val secondContext = context.getString(R.string.finance_duplicate_last_expense, "12.34".toBigDecimal().financeMoney("USD"), LedgerDate.display(date))
        val actionsLabel = context.getString(R.string.finance_duplicate_category_actions, name, firstContext)
        fun assertBothRides() {
            for (ride in listOf("First ride", "Second ride")) {
                val match = hasText(name) and hasText(ride) and hasClickAction()
                summaryList().performScrollToNode(match)
                node(match).assertIsDisplayed()
            }
            summaryList().performScrollToIndex(0)
        }
        fun sourceActions() = node(hasContentDescription(actionsLabel) and hasClickAction()).performScrollTo().performClick()

        act(R.string.debts)
        act(R.string.finances)
        currency("RUB", R.string.usd)
        total("30.99", "USD")
        assertBothRides()
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "5")
        input(R.string.comment, note)
        openCategoryPicker()
        node(hasText(firstContext) and hasClickAction()).performScrollTo().performClick()
        openCategoryPicker()
        node(hasText(secondContext) and hasClickAction()).performScrollTo().assertIsDisplayed()
        capture("duplicate-picker")
        sourceActions()
        act(R.string.finance_duplicate_view_entries)
        awaitText("First ride")
        compose.onNodeWithText("Second ride").assertDoesNotExist()
        act(R.string.finance_duplicate_close)

        repeat(2) { attempt ->
            sourceActions()
            act(R.string.finance_duplicate_merge_action)
            node(hasText(secondContext) and hasClickAction() and isEnabled() and hasAnyAncestor(isDialog())).performScrollTo().performClick()
            awaitText(context.resources.getQuantityString(R.plurals.finance_duplicate_merge_count, 1, 1))
            if (attempt == 0) {
                capture("duplicate-confirm")
                node(hasText(str(R.string.cancel)) and hasClickAction() and isEnabled()).performClick()
                assertEquals(original, dao.getAllFinances().filter { it.financeCategoryId in listOf(source, target) }.sortedBy { it.id })
            } else act(R.string.finance_duplicate_merge_confirm)
        }
        compose.waitUntil(8000) {
            dao.getAllFinanceCategories().none { it.id == source } &&
                compose.onAllNodes(hasText(firstContext) or hasText(secondContext)).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(secondContext).assertDoesNotExist()
        desc(R.string.cancel)
        categoryField(name).assertIsDisplayed()
        awaitText("5")
        awaitText(note)
        desc(R.string.back)
        compose.awaitRoute("Finances")
        total("30.99", "USD")
        assertBothRides()
        assertEquals(original.map { it.copy(financeCategoryId = target) },
            dao.getAllFinances().filter { it.financeCategoryId == target }.sortedBy { it.id })
        openPeriod(name)
        awaitText("First ride")
        awaitText("Second ride")
    }

    @Test fun categoryPickerScrollsToTheLastChoice() {
        repeat(24) { index ->
            dao.insertFinanceCategory(FinanceCategoryData(
                0, "Income category ${index + 1}", FinanceCategoryStateData.INCOME, "#DBEDCD", 0x1F4DA,
            ))
        }
        val archived = "Archived income"
        dao.insertFinanceCategory(FinanceCategoryData(
            0, archived, FinanceCategoryStateData.INCOME, "#DBEDCD", 0x1F4DA, archived = true,
        ))
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        openCategoryPicker()
        node(hasText(str(R.string.create_new_category)) and hasClickAction()).assertIsDisplayed()
        val last = "Income category 24"
        requestCategoryRemoval(last)
        awaitText(str(R.string.delete_category))
        awaitText(context.getString(R.string.finance_delete_empty_category_message, last))
        back()
        val lastChoice = node(hasText(last) and hasClickAction())
        lastChoice.assertIsDisplayed()
        val create = node(hasText(str(R.string.create_new_category)) and hasClickAction()).assertIsDisplayed()
        val archiveToggle = node(hasText(str(R.string.finance_archived_categories)) and hasClickAction())
        archiveToggle.performScrollTo().performClick()
        val archivedChoice = node(hasContentDescription(context.getString(R.string.finance_restore_category_named, archived)))
            .assertIsDisplayed()
        val archivedBounds = archivedChoice.fetchSemanticsNode().boundsInRoot
        create.assertIsDisplayed().performClick()
        compose.awaitRoute("FinanceCategoryForm")
        back()
        compose.awaitRoute("FinanceForm")
        archivedChoice.assertIsDisplayed()
        assertEquals(archivedBounds, archivedChoice.fetchSemanticsNode().boundsInRoot)
        create.assertIsDisplayed()
        archiveToggle.performScrollTo().performClick()
        lastChoice.performScrollTo().assertIsDisplayed().performClick()
        categoryField(last).assertIsDisplayed()
        node(hasText(str(R.string.finance_save_entry)) and hasClickAction()).assertIsDisplayed()
    }

    @Test fun categoryArchiveAnimatesWithTheCreateActionPinned() {
        repeat(3) { index ->
            dao.insertFinanceCategory(FinanceCategoryData(
                0, "Archived income ${index + 1}", FinanceCategoryStateData.INCOME, "#DBEDCD", 0x1F4DA,
                archived = true,
            ))
        }
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        openCategoryPicker()
        val archiveToggle = node(hasText(str(R.string.finance_archived_categories)) and hasClickAction())
            .assertIsDisplayed()
        val create = node(hasText(str(R.string.create_new_category)) and hasClickAction()).assertIsDisplayed()
        val archiveList = compose.onNodeWithTag("financeArchivedCategoryList")
        archiveList.assertDoesNotExist()
        val createBottom = create.fetchSemanticsNode().boundsInWindow.bottom

        compose.mainClock.autoAdvance = false
        try {
            archiveToggle.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(112)
            val openingHeight = archiveList.fetchSemanticsNode().size.height
            assertEquals(createBottom, create.fetchSemanticsNode().boundsInWindow.bottom, 2f)

            compose.mainClock.advanceTimeBy(300)
            val openHeight = archiveList.fetchSemanticsNode().size.height
            assertTrue("Archive opening height $openingHeight should be between 0 and $openHeight", openingHeight in 1 until openHeight)
            val expanded = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, str(R.string.finance_archive_expanded))
            archiveToggle.assert(expanded)

            archiveToggle.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(112)
            val closingHeight = archiveList.fetchSemanticsNode().size.height
            assertTrue("Archive closing height $closingHeight should be between 0 and $openHeight", closingHeight in 1 until openHeight)
            assertEquals(createBottom, create.fetchSemanticsNode().boundsInWindow.bottom, 2f)

            compose.mainClock.advanceTimeBy(300)
            archiveList.assertDoesNotExist()
            val collapsed = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, str(R.string.finance_archive_collapsed))
            archiveToggle.assert(collapsed)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun keyboardLeavesSaveActionVisibleOnTheForm() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        val amount = node(hasText(str(R.string.sum)) and hasSetTextAction()).performScrollTo()
        amount.performClick().performTextReplacement("12,34")
        compose.waitUntil(8000) {
            activity { androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true }
        }
        val save = node(hasText(str(R.string.finance_save_entry)) and hasClickAction()).assertIsDisplayed()
        val keyboardTop = activity {
            val decor = it.window.decorView
            decor.height - androidx.core.view.ViewCompat.getRootWindowInsets(decor)!!
                .getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom
        }
        assertTrue(save.fetchSemanticsNode().boundsInWindow.bottom <= keyboardTop + 1)
        val form = node(hasScrollAction() and hasAnyDescendant(hasText(str(R.string.comment))))
        assertTrue("The form should scroll behind the pinned actions while the keyboard is visible",
            form.fetchSemanticsNode().boundsInWindow.bottom >= save.fetchSemanticsNode().boundsInWindow.bottom)
        val category = categoryField().assertIsDisplayed()
        assertTrue(category.fetchSemanticsNode().boundsInWindow.bottom <= save.fetchSemanticsNode().boundsInWindow.top)
        val comment = node(hasText(str(R.string.comment)) and hasSetTextAction()).performScrollTo()
        comment.performClick().performTextReplacement(note)
        comment.assertIsFocused().assertIsDisplayed()
        assertTrue(comment.fetchSemanticsNode().boundsInWindow.bottom <= save.fetchSemanticsNode().boundsInWindow.top)
        capture("keyboard")
        back()
        awaitText("12,34")
        awaitText(note)
    }

    @Test fun landscapeExpenseKeepsAmountVisibleWhileTyping() {
        val category = "Landscape expenses"
        val categoryId = dao.insertFinanceCategory(FinanceCategoryData(
            0, category, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA,
        )).toInt()
        val originalOrientation = activity { it.requestedOrientation }
        activity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        try {
            compose.waitUntil(10_000) {
                onActivity { it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE } == true
            }
            compose.awaitRoute("Finances")
            direction(R.string.expenses)
            act(R.string.finance_add_expense)
            act("RUB")
            compose.awaitRoute("Currencies")
            node(verticalList).performScrollToNode(hasText(str(R.string.usd)))
            act(R.string.usd)
            compose.awaitRoute("FinanceForm")
            val amount = node(hasText(str(R.string.sum)) and hasSetTextAction())
            amount.performScrollTo().assertIsDisplayed()
                .performTouchInput { click(Offset(40.dp.toPx(), height * .7f)) }
            compose.waitUntil(8_000) {
                onActivity {
                    ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())
                } == true
            }
            amount.performTextInput("123.45")
            amount.assertTextContains("123.45")
            instrumentation.uiAutomation.waitForIdle(400, 5_000)
            capture("landscape-expense-typing")
            val card = amount.getUnclippedBoundsInRoot()
            val visible = amount.fetchSemanticsNode().boundsInRoot
            val cardHeight = card.bottom - card.top
            val (amountTop, amountBottom) = with(compose.density) {
                (card.top + cardHeight * .4f).toPx() to (card.top + cardHeight * .75f).toPx()
            }
            assertTrue("The amount is clipped with the keyboard open: card=$card, visible=$visible",
                visible.top <= amountTop && visible.bottom >= amountBottom)
            assertTrue(activity {
                ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            })

            compose.hideKeyboardBeforeBack(activity { it.window })
            amount.assertTextContains("123.45")
            // A row behind the pinned actions is still inside the scrollable viewport.
            val field = categoryField()
            val saveTop = node(hasText(str(R.string.finance_save_entry)) and hasClickAction())
                .fetchSemanticsNode().boundsInRoot.top
            val covered = field.fetchSemanticsNode().boundsInRoot.bottom - saveTop
            if (covered > 0f) {
                val clearance = with(compose.density) { 8.dp.toPx() }
                node(hasScrollAction() and hasAnyDescendant(hasText(str(R.string.category))))
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, covered + clearance) }
            }
            assertTrue(field.fetchSemanticsNode().boundsInRoot.bottom <= saveTop + 1f)
            pickCategory(category)
            act(R.string.finance_save_entry)
            compose.awaitRoute("Finances")
            total("123.45", "USD")
            val expense = dao.getAllFinances().single { it.id !in baselineEntries }
            assertEquals(0, "123.45".toBigDecimal().compareTo(expense.sum))
            assertEquals("USD", expense.currency)
            assertEquals(categoryId, expense.financeCategoryId)
        } finally {
            onActivity { it.requestedOrientation = originalOrientation }
        }
    }

    @Test fun savingWithKeyboardOpenMarksTheCategoryFieldAndPreservesTheAmount() {
        repeat(24) { index ->
            dao.insertFinanceCategory(FinanceCategoryData(
                0, "Income category ${index + 1}", FinanceCategoryStateData.INCOME, "#DBEDCD", 0x1F4DA,
            ))
        }
        direction(R.string.revenues)
        act(R.string.finance_add_income)
        currency("RUB", R.string.usd, returnRoute = "FinanceForm")
        val amount = node(hasText(str(R.string.sum)) and hasSetTextAction())
        amount.performTouchInput { click() }
        compose.waitUntil(8000) {
            activity {
                ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
        }
        instrumentation.sendStringSync("1.23")
        awaitText("1.23")
        val save = node(hasText(str(R.string.finance_save_entry)) and hasClickAction())
        val category = categoryField().assertIsDisplayed()
        val errorText = str(R.string.finance_category_not_selected)
        val categoryError = SemanticsMatcher.expectValue(SemanticsProperties.Error, errorText)
        category.assert(!categoryError)
        compose.onNodeWithText(errorText).assertDoesNotExist()
        save.performTouchInput { click() }

        category.assertIsDisplayed().assert(categoryError)
        val message = node(hasText(errorText)).assertIsDisplayed()
        val messageBounds = message.fetchSemanticsNode().boundsInWindow
        assertTrue(category.fetchSemanticsNode().boundsInWindow.bottom <= messageBounds.top)
        assertTrue(messageBounds.bottom <= save.fetchSemanticsNode().boundsInWindow.top)
        val messageRect = message.getUnclippedBoundsInRoot()
        val messageHeight = messageRect.bottom - messageRect.top
        assertEquals(with(compose.density) { messageHeight.toPx() }, messageBounds.height, 1f)
        assertTrue(activity { ViewCompat.getRootWindowInsets(it.window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true })
        assertEquals(baselineEntries, dao.getAllFinances().map { it.id })

        category.performTouchInput { click() }
        val salary = str(R.string.salary)
        node(hasText(salary) and hasClickAction()).performScrollTo().performTouchInput { click() }
        categoryField(salary).assert(!categoryError)
        compose.onNodeWithText(errorText).assertDoesNotExist()
        awaitText("1.23")
        save.performTouchInput { click() }
        compose.awaitRoute("Finances")
        val entry = dao.getAllFinances().single { it.id !in baselineEntries }
        assertEquals(0, "1.23".toBigDecimal().compareTo(entry.sum))
        assertEquals("USD", entry.currency)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @SdkSuppress(minSdkVersion = 33)
    @Test fun russianAppLanguageControlsTheFinanceCalendarAndDateInput() {
        val locales = context.getSystemService(LocaleManager::class.java)
        assumeTrue("Requires English (United States) as the system language",
            locales.systemLocales[0].toLanguageTag() == "en-US")
        val previous = locales.applicationLocales
        val russian = Locale.forLanguageTag("ru-RU")
        try {
            locales.applicationLocales = LocaleList(russian)
            compose.waitUntil(15_000) {
                onActivity { it.resources.configuration.locales[0] } == russian
            }
            act(activity { it.getString(R.string.finances) })
            compose.awaitRoute("Finances")

            val today = LedgerDate.today()
            node(hasClickAction() and (hasText(LedgerDate.display(today, russian)) or
                hasText(LedgerDate.display(today, Locale.US)))).performClick()
            act(activity { it.getString(R.string.finance_period_day) })

            val field = hasSetTextAction() and hasAnyAncestor(isDialog())
            val switchToInput = hasContentDescription(activity {
                it.getString(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode)
            })
            node(field or switchToInput)
            val calendarIsLocalized = if (compose.onAllNodes(switchToInput).fetchSemanticsNodes().isNotEmpty()) {
                val monthLabel = requireNotNull(DatePickerDefaults.dateFormatter().formatMonthYear(
                    LedgerDate.pickerMillis(today), russian,
                ))
                capture("app-language-calendar")
                val localized = compose.onAllNodesWithText(monthLabel).fetchSemanticsNodes().isNotEmpty()
                node(switchToInput).performClick()
                localized
            } else {
                true
            }

            node(field).performTouchInput { click() }
            node(field).performTextReplacement("04122026")
            compose.waitForIdle()
            instrumentation.uiAutomation.waitForIdle(250, 5_000)
            capture("app-language-input")
            act(activity { it.getString(android.R.string.ok) })
            act(activity { it.getString(R.string.finance_apply_period) })
            compose.waitForIdle()
            capture("app-language-summary")
            compose.onNode(hasClickAction() and hasText(LedgerDate.display("2026-12-04", russian)))
                .assertIsDisplayed()
            assertTrue("Calendar month must use the app language", calendarIsLocalized)
        } finally {
            locales.applicationLocales = previous
        }
    }

    @Test fun monthBoundaryUsesTheSelectedDayInTheForm() {
        direction(R.string.expenses)
        val day = LedgerDate.today()
        act(LedgerDate.display(day))
        act(R.string.finance_period_day)
        val january = "2026-01-31"
        chooseCalendarDay(january)
        act(R.string.finance_apply_period)
        act(LedgerDate.display(january))
        act(R.string.month)
        node(hasText(str(R.string.month)) and isSelected()).assertIsDisplayed()
        node(hasText(str(R.string.finance_period_month_day)) and hasClickAction()).assertIsDisplayed()
        act(R.string.finance_apply_period)
        desc(R.string.finance_next)
        total("0")
        act(R.string.finance_add_expense)
        awaitText(LedgerDate.display("2026-02-01"))
        input(R.string.sum, "8")
        pickCategory(str(R.string.food))
        act(R.string.finance_save_entry)
        total("8")
        desc(R.string.finance_previous)
        total("0")
    }

    @Test fun fractionalExpenseAndIncomeWarnBeforeSavingInYen() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "9.25")
        currency("RUB", R.string.jpy, returnRoute = "FinanceForm")
        val message = context.getString(R.string.currency_precision_amount, "JPY")
        val save = node(hasText(str(R.string.finance_save_entry)))
        node(hasText(message)).assertIsDisplayed()
        save.assertIsNotEnabled()
        capture("expense-currency-warning")

        direction(R.string.revenues)
        awaitText(str(R.string.finance_new_income))
        node(hasText(message)).assertIsDisplayed()
        save.assertIsNotEnabled()
        capture("income-currency-warning")
        currency("JPY", R.string.usd, returnRoute = "FinanceForm")
        compose.onNodeWithText(message).assertDoesNotExist()
        node(hasSetTextAction() and hasText("9.25")).assertIsDisplayed()
        save.assertIsEnabled()
    }

    @Test fun fractionalYenCannotBeSaved() {
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        currency("RUB", R.string.jpy, returnRoute = "FinanceForm")
        pickCategory(str(R.string.food))
        input(R.string.sum, "9,25")
        act(R.string.finance_save_entry)
        awaitText(str(R.string.repayment_invalid))
        input(R.string.sum, "9")
        act(R.string.finance_save_entry)
        total("9", "JPY")
    }

    @Test fun calendarDateSurvivesDeviceZoneChange() {
        Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 35)
        direction(R.string.expenses)
        val zone = TimeZone.getDefault().id
        fun changeZone(id: String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("cmd alarm set-timezone $id")
            ).use { it.readBytes() }
            compose.waitUntil(5000) { TimeZone.getDefault().id == id }
        }
        try {
            changeZone("Pacific/Kiritimati")
            act(R.string.finance_add_expense)
            input(R.string.sum, "5")
            input(R.string.comment, note)
            pickCategory(str(R.string.food))
            act(R.string.finance_save_entry)
            total("5")
            val day = requireNotNull(dao.getAllFinances().single { it.info == note }.calendarDay)
            changeZone("America/Adak")
            openPeriod(str(R.string.food))
            node(hasTestTag("dayTotal-$day")).assertIsDisplayed()
            editEntry(note)
            awaitText(LedgerDate.display(day))
            act(R.string.finance_save_entry)
            awaitText(note)
            assertEquals(day, dao.getAllFinances().single { it.info == note }.calendarDay)
        } finally {
            changeZone(zone)
        }
    }

    @Test fun predictiveBackRestoresDraftAndReturnsToHistoryAndSummary() {
        requirePredictiveGestures(context)
        direction(R.string.expenses)
        act(R.string.finance_add_expense)
        input(R.string.sum, "255,75")
        input(R.string.comment, note)
        pickCategory(str(R.string.food))
        openCategoryPicker()
        act(R.string.create_new_category)
        node(hasSetTextAction() and hasText(str(R.string.name))).performTextReplacement("Draft category")
        gesture("FinanceCategoryForm", "FinanceForm", "255,75", cancel = true)
        awaitText("Draft category")
        gesture("FinanceCategoryForm", "FinanceForm", note, cancel = false)
        categoryField(str(R.string.food))
        awaitText("255,75")
        act(R.string.finance_save_entry)
        total("255.75")
        openPeriod(str(R.string.food))
        editEntry(note)
        input(R.string.sum, "301")
        gesture("FinanceForm", "FinanceHistory", note, cancel = true)
        awaitText("301")
        gesture("FinanceForm", "FinanceHistory", note, cancel = false)
        awaitText(note)
        for (cancel in listOf(true, false)) {
            gesture("FinanceHistory", "FinanceAnalytics", str(R.string.finance_categories), cancel)
            if (cancel) awaitText(note)
        }
        back()
        total("255.75")
    }

    private fun periodLabel(period: FinancePeriod): String {
        val days = period.days()
        return "${LedgerDate.display(days.start)} – ${LedgerDate.display(days.endInclusive)}"
    }

    private fun chooseCalendarDay(day: String) {
        val field = hasSetTextAction() and hasAnyAncestor(isDialog())
        val switchToInput = hasContentDescription(str(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode))
        node(field or switchToInput)
        if (compose.onAllNodes(field).fetchSemanticsNodes().isEmpty()) {
            node(switchToInput).performClick()
        }
        val (year, month, date) = day.split('-')
        // The compact date picker uses the device's numeric date order.
        val digits = android.text.format.DateFormat.getDateFormatOrder(context).joinToString("") {
            when (it) { 'd' -> date; 'M' -> month; else -> year }
        }
        node(field).performTextReplacement(digits)
        act(str(android.R.string.ok))
    }

    private fun str(id: Int) = context.getString(id)
    private fun node(match: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(20000) { compose.onAllNodes(match).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        return compose.onNode(match)
    }
    private fun awaitText(text: String) { node(hasText(text)) }
    private fun act(id: Int) = act(str(id))
    private fun act(text: String) {
        node((hasText(text) or hasContentDescription(text)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }
    private fun desc(id: Int) = node(hasContentDescription(str(id))).performClick()
    private fun direction(id: Int) = act(id)
    private fun categoryField(value: String? = null) = node(
        hasText(str(R.string.category)) and hasClickAction() and
            (value?.let(::hasText) ?: hasText(str(R.string.you_must_select_category))),
    )
    private fun openCategoryPicker() {
        node(hasText(str(R.string.category)) and hasClickAction()).performScrollTo().performClick()
    }
    private fun categoryActionsDescription(label: String) = context.getString(R.string.finance_category_actions, label)
    private fun requestCategoryRemoval(label: String) {
        clickCategoryRow(hasContentDescription(categoryActionsDescription(label)) and hasClickAction())
        val remove = node(hasText(str(R.string.finance_remove_category)) and hasClickAction())
        compose.onNodeWithText(str(R.string.delete_category)).assertDoesNotExist()
        compose.onNodeWithText(str(R.string.finance_archive_category)).assertDoesNotExist()
        remove.performClick()
    }
    private fun awaitCategoryActionsRemoval(label: String) {
        val actions = compose.onAllNodesWithContentDescription(categoryActionsDescription(label))
        compose.waitUntil(8000) { actions.fetchSemanticsNodes().isEmpty() }
    }
    private fun pickCategory(label: String) {
        // IME dismissal can move the field between scrolling and a coordinate tap.
        node(hasText(str(R.string.category)) and hasClickAction()).performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        clickCategoryRow(hasText(label) and hasClickAction() and !hasText(str(R.string.category)))
        categoryField(label)
    }

    private fun clickCategoryRow(matcher: SemanticsMatcher) {
        val choice = node(matcher)
        val list = node(hasTestTag("categoryChoices"))
        // When the keyboard closes, a short list can lose its scroll action entirely.
        compose.waitUntil(8_000) {
            activity { ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == false }
        }
        if (SemanticsActions.ScrollBy in list.fetchSemanticsNode().config) {
            // Rows behind either overlay are still inside the scrollable viewport.
            val row = choice.fetchSemanticsNode()
            val distance = row.positionInRoot.y + row.size.height / 2f - list.fetchSemanticsNode().boundsInRoot.center.y
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
        }
        choice.assertIsDisplayed().performClick()
    }
    private fun input(label: Int, value: String) {
        node(hasSetTextAction() and hasText(str(label))).performScrollTo().performTextReplacement(value)
    }
    private fun showLastTwoDays() {
        val today = FinancePeriod(FinanceInterval.DAY, LedgerDate.today())
        act(today.label(context.regionalDateLocale()))
        act(R.string.finance_date_range)
        act(R.string.finance_range_start)
        chooseCalendarDay(today.shifted(-1).day)
        act(R.string.finance_apply_period)
    }

    private fun openPeriod(category: String) {
        act(R.string.finance_analytics)
        compose.awaitRoute("FinanceAnalytics")
        val row = hasText(category) and hasClickAction() and !hasText(str(R.string.finance_category_shares))
        summaryList().performScrollToNode(row)
        node(row).performClick()
        compose.awaitRoute("FinanceHistory")
    }

    private fun returnToFeed() {
        back()
        compose.awaitRoute("FinanceAnalytics")
        back()
        compose.awaitRoute("Finances")
    }

    private fun editEntry(label: String) {
        act(label)
        act(R.string.finance_edit_entry)
    }
    private fun currency(from: String, to: Int, returnRoute: String = "Finances") {
        val code = str(to).substringAfterLast(' ')
        searchCurrency(from, code)
        act(to)
        compose.awaitRoute(returnRoute)
        awaitText(code)
    }

    private fun assertCurrencyUnavailable(from: String, code: String) {
        searchCurrency(from, code)
        awaitText(str(R.string.no_matching_currencies))
        desc(R.string.back)
        compose.awaitRoute("Finances")
    }

    private fun searchCurrency(from: String, code: String) {
        act(from)
        compose.awaitRoute("Currencies")
        desc(R.string.search_currency)
        node(hasSetTextAction()).performTextReplacement(code)
    }
    // The first-add hint can have a separate popup root.
    private fun feedWindow() = compose.onNode(isRoot() and hasAnyDescendant(hasTestTag("addFinanceButton")))
    private fun summaryList() = node(verticalList)
    private fun total(amount: String, currency: String = "RUB") {
        val lists = compose.onAllNodes(verticalList)
        if (lists.fetchSemanticsNodes().size == 1) lists[0].performScrollToIndex(0)
        awaitText(amount.toBigDecimal().financeMoney(currency))
    }
    private val verticalList = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private fun back() {
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
    }

    private fun <T> activity(block: (MainActivity) -> T): T = requireNotNull(onActivity(block))

    private fun <T> onActivity(block: (MainActivity) -> T): T? {
        var result: T? = null
        instrumentation.runOnMainSync {
            result = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()?.let(block)
        }
        return result
    }

    private fun gesture(out: String, into: String, previewText: String, cancel: Boolean) {
        compose.waitForIdle()
        SystemClock.sleep(450)
        if (activity { androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true }) {
            back()
            SystemClock.sleep(400)
        }
        instrumentation.edgeSwipe(cancel) {
            capture("preview-$out-$cancel")
            assertTrue(compose.routeIsVisible(into))
            compose.onNode(hasAnyAncestor(hasTestTag(into)) and (hasText(previewText) or hasContentDescription(previewText)))
                .assertExists()
            assertTrue(compose.onNodeWithTag(out).fetchSemanticsNode().boundsInRoot.left > 0f)
        }
        SystemClock.sleep(450)
    }

    private fun capture(label: String) {
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "finance-$label.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }
}
