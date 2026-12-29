package com.breckneck.debtbook.reminders

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.text.format.DateFormat
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.AuthSession
import com.breckneck.debtbook.common.regionalDateLocale
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.routeIsVisible
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.debt.awaitTag
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import com.breckneck.debtbook.testing.onboardingAction
import com.breckneck.debtbook.testing.startFirstEntry
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderCalendar
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import java.text.SimpleDateFormat
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import util.FinanceCategoryStateData

/** Run with -e localReminderJourney labels|offer|visits|currency|quick-expense|warm-finance|allow|deny|goals|grid|weekly|goal-settings|goal-due|debts|goal-copy|expense-pause|income-pause, on a clean disposable install each time. */
@SdkSuppress(minSdkVersion = 23)
class LocalReminderJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dao get() = AppDataBase(context).appDao()
    private val reminders get() = HabitReminders.get(context)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val cal get() = ReminderCalendar(TimeZone.getDefault())
    private val ui get() = reminders.ui.value
    private var ran = false

    // Run on a clean ru-RU device at 320 dp and font scale 1.3.
    @Test fun reminderLabelsKeepRussianWordsTogether() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "labels")
        check(dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllFinances().isEmpty())
        check(context.getString(R.string.reminders_title) == "Напоминания")
        markIntroComplete(context)
        ran = true
        context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("ads_disabled", true).putString("app_theme", "DARK").commit()
        dao.insertAllGoals(listOf(entity.GoalData(0, "Polar", 2000.toBigDecimal(), "55.55".toBigDecimal(),
            "USD", null, java.util.Date(), null)))
        context.launchFromFirstRunLauncher()

        val broken = mutableListOf<String>()
        fun checkLabel(id: Int, row: Int? = null) {
            val label = context.getString(id)
            val matcher = if (row == null) hasText(label) else hasText(label) and
                hasAnyAncestor(hasAnyDescendant(hasText(context.getString(row))) and hasClickAction())
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(matcher, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val truncated = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) != label.length ||
                (0 until layout.lineCount).any(layout::isLineEllipsized)
            val splitWord = (1 until layout.lineCount).any {
                val offset = layout.getLineStart(it)
                label[offset - 1].isLetter() && label[offset].isLetter()
            }
            if (truncated || splitWord) broken += label
        }

        compose.awaitTag("bottomTab-settings")
        openSettings { checkLabel(R.string.reminders_title) }
        compose.offerCapture("finance")
        checkLabel(R.string.reminders_title)
        checkLabel(R.string.reminder_finance)
        checkLabel(R.string.reminder_off, R.string.reminder_finance)
        act(R.string.reminder_finance)
        compose.awaitTag("financeReminderSheet").assertIsDisplayed()
        pressBack()
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("financeReminderSheet").fetchSemanticsNodes(false).isEmpty() }
        pressBack()
        compose.awaitRoute("Settings")
        tab("goals", "Goals")
        action("Polar").performClick()
        compose.awaitRoute("GoalDetails")
        val list = compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("GoalDetails")))
        val title = hasText(context.getString(R.string.reminder_goal))
        list.performScrollToNode(title or hasTestTag("goalReminderOffer"))
        if (compose.onAllNodesWithTag("goalReminderOffer").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithContentDescription(context.getString(R.string.reminder_dismiss)).performClick()
        }
        list.performScrollToNode(title)
        compose.offerCapture("goal")
        checkLabel(R.string.reminder_goal)
        checkLabel(R.string.reminder_off, R.string.reminder_goal)
        openGoalEditor()
        assertTrue("Broken labels: $broken", broken.isEmpty())
    }

    @Test fun fromCleanLauncherToNotificationSettingsAndProtectedDestination() {
        val mode = InstrumentationRegistry.getArguments().getString("localReminderJourney")
        assumeTrue(mode in listOf("currency", "quick-expense", "warm-finance", "visits", "offer", "allow", "deny", "goals", "grid", "weekly", "goal-settings", "goal-due", "debts", "goal-copy", "expense-pause", "income-pause"))
        assumeTrue(Build.VERSION.SDK_INT >= 33 || mode in listOf("currency", "quick-expense", "warm-finance", "visits", "offer", "goals", "grid", "weekly", "goal-settings", "goal-due", "goal-copy", "allow"))
        if (mode == "goal-due") assumeTrue(context.resources.configuration.screenWidthDp < 380)
        check(dao.getAllFinances().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllGoals().isEmpty()) {
            "Use a clean install, not a personal ledger"
        }
        ran = true
        if (Build.VERSION.SDK_INT >= 33) inst.uiAutomation.serviceInfo = inst.uiAutomation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("ads_disabled", true).putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        val seeded = mode in listOf("currency", "quick-expense", "warm-finance")
        if (seeded) {
            val now = System.currentTimeMillis()
            dao.insertFinanceCategory(FinanceCategoryData(0, "Journey currency", FinanceCategoryStateData.EXPENSE, "#E6B772", 0x1F4DA))
            val category = dao.getAllFinanceCategories().single { it.name == "Journey currency" }
            context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
                .putString("default_currency", "USD").putString("finance_currency", "VND").commit()
            dao.insertFinance(entity.FinanceData(0, java.math.BigDecimal.TEN, java.util.Date(now), null,
                category.id, currency = "VND", calendarDay = null))
        }
        context.launchFromFirstRunLauncher()
        if (!seeded) {
            compose.startFirstEntry(context)
            assertQuiet()
            compose.onboardingAction(context, R.string.first_entry_skip).performScrollTo().performClick()
        }
        compose.awaitRoute("Finances")
        assertQuiet()
        when (mode) {
            "currency" -> currencyJourney()
            "quick-expense" -> quickExpenseJourney()
            "warm-finance" -> warmFinanceJourney()
            "visits" -> financeOfferJourney(checkVisits = true)
            "offer" -> financeOfferJourney()
            "goals" -> goalsOnly()
            "grid" -> goalsOnly(gridOnly = true)
            "weekly" -> weeklySchedules()
            "goal-settings" -> editGoalFromSettings()
            "goal-due" -> goalDeadline()
            "debts" -> debtsOnly()
            "goal-copy" -> scheduledGoalCopy()
            "expense-pause" -> financePauseCopy(FinanceCategoryStateData.EXPENSE)
            "income-pause" -> financePauseCopy(FinanceCategoryStateData.INCOME)
            else -> fullJourney(allow = mode == "allow")
        }
    }

    private fun quickExpenseJourney() {
        check(ui.allowed)
        val today = cal.day(System.currentTimeMillis())
        reminders.clock = { cal.at(today, 1) }
        compose.onNodeWithContentDescription(context.getString(R.string.finance_previous)).performClick()
        reminders.saveRule(ReminderTarget(ReminderKind.FINANCE), ReminderCadence.DAILY, 127, 1437)
        compose.waitUntil(12_000) { ui.state.armed?.slot?.minute == 1437 }
        fireArmed()
        val posted = awaitPostedCopy(HabitReminderCopy.CHECK).first
        assertEquals(listOf(R.string.finance_add_expense, R.string.snooze_hour).map { context.getString(it) },
            posted.actions.map { it.title.toString() })
        assertNotEquals(posted.contentIntent, posted.actions.first().actionIntent)
        val shortcut = posted.actions.first().actionIntent
        if (InstrumentationRegistry.getArguments().getString("quickExpensePin") == "true") {
            lockAppViaSettings()
            openPostedNotification(posted, "FinanceForm", shortcut)
        } else {
            shortcut.send()
            compose.awaitRoute("FinanceForm")
        }
        compose.waitUntil(10_000) {
            var visible = false
            onResumedLauncherActivity {
                visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            }
            visible
        }
        compose.onNode(hasText(context.getString(R.string.sum)) and hasSetTextAction()).assertIsFocused()
        completeExpense(today)
    }

    private fun currencyJourney() {
        val today = cal.day(System.currentTimeMillis())
        reminders.clock = { cal.at(today, 1) }
        compose.onNodeWithContentDescription(context.getString(R.string.finance_previous)).performClick()
        openSettings()
        act(R.string.reminder_finance)
        configureTime(23, 59)
        act(R.string.reminder_enable)
        respondToPermission(true)
        compose.waitUntil(12_000) { ui.state.armed?.slot?.day == today }
        fireArmed()
        val notification = awaitPostedCopy(HabitReminderCopy.CHECK).first
        notification.contentIntent.send()
        compose.awaitRoute("Finances")
        saveExpenseAndCheckDay(today)
    }

    private fun warmFinanceJourney() {
        val today = cal.day(System.currentTimeMillis())
        val backToToday = context.getString(R.string.finance_current_period)
        val previous = compose.onNodeWithContentDescription(context.getString(R.string.finance_previous))
        fun viewingPastDay() = compose.onAllNodes(hasText(backToToday) or hasContentDescription(backToToday))
            .fetchSemanticsNodes().isNotEmpty()
        check(ui.allowed) { "Grant notifications before the warm-finance journey" }
        reminders.clock = { cal.at(today, 1) }
        repeat(2) { index ->
            previous.performClick()
            compose.waitUntil(10_000) { viewingPastDay() }
            val minute = 1437 + index
            reminders.saveRule(ReminderTarget(ReminderKind.FINANCE), ReminderCadence.DAILY, 127, minute)
            compose.waitUntil(12_000) { ui.state.armed?.slot?.minute == minute }
            fireArmed()
            awaitPostedCopy(HabitReminderCopy.CHECK).first.contentIntent.send()
            // The notification trampoline can temporarily leave instrumentation without a Compose root.
            val currentFeed = hasTestTag("Finances") and
                hasAnyDescendant(hasContentDescription(context.getString(R.string.finance_previous))) and
                !hasAnyDescendant(hasContentDescription(backToToday) or hasText(backToToday))
            compose.waitUntil(12_000) {
                compose.onAllNodes(currentFeed).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            compose.awaitRoute("Finances")
        }
        saveExpenseAndCheckDay(today)
        previous.performClick()
        compose.waitUntil(10_000) { viewingPastDay() }
        tab("goals", "Goals")
        tab("finances", "Finances")
        compose.waitForIdle()
        assertTrue(viewingPastDay())
    }

    private fun saveExpenseAndCheckDay(today: Long) {
        act(R.string.expenses)
        compose.awaitTag("addFinanceButton").performClick()
        compose.awaitRoute("FinanceForm")
        completeExpense(today)
    }

    private fun completeExpense(today: Long) {
        enter(R.string.sum, "105")
        act(R.string.category)
        action("Journey currency").scrollIntoViewIfNeeded().performClick()
        compose.waitUntil(12_000) { compose.onAllNodes(hasText("Journey currency")).fetchSemanticsNodes(false).size == 1 }
        action(context.getString(R.string.finance_save_entry))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.awaitRoute("Finances")
        val added = dao.getAllFinances().single { it.sum.toInt() == 105 }
        assertEquals("VND", added.currency)
        assertEquals(cal.iso(today), added.calendarDay)
    }

    private fun fullJourney(allow: Boolean) {
        val kind = if (allow) FinanceCategoryStateData.INCOME else FinanceCategoryStateData.EXPENSE
        if (allow) {
            act(R.string.revenues)
            compose.onNodeWithContentDescription(context.getString(R.string.finance_previous)).performClick()
        }
        addFinance(kind)
        if (allow) assertNotEquals(cal.iso(cal.day(System.currentTimeMillis())), dao.getAllFinances().single().calendarDay)
        addDebt()
        addGoal()
        openSettings()
        act(R.string.reminder_finance)
        compose.awaitTag("financeReminderTime").assertIsDisplayed()
        compose.awaitRoute("Reminders")
        // Leave enough time for the permission dialog and PIN setup. In allow mode the OS fires the alarm.
        if (allow) {
            val upcoming = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MINUTE, 2) }
            configureTime(upcoming.get(java.util.Calendar.HOUR_OF_DAY), upcoming.get(java.util.Calendar.MINUTE))
        }
        act(R.string.reminder_enable)
        respondToPermission(allow)
        compose.awaitRoute("Reminders")
        compose.waitUntil(12_000) { ui.state.financeRule?.dayMask == 127 && ui.allowed == allow }
        assertEquals(1, ui.state.rules.size)
        if (!allow) {
            assertEquals(null, ui.state.armed)
            assertTrue(text(R.string.reminder_notifications_off).isDisplayed())
            pressBack()
            compose.awaitRoute("Settings")
            tab("goals", "Goals")
            compose.onNodeWithText("Test savings").performClick()
            compose.awaitRoute("GoalDetails")
            openGoalEditor()
            act(R.string.reminder_enable)
            compose.awaitRoute("GoalDetails")
            compose.waitUntil(12_000) { ui.state.rules.size == 2 }
            assertQuiet()
            openSettings()
            act(R.string.reminder_finance)
            compose.awaitTag("financeReminderSheet").assertIsDisplayed()
            act(R.string.reminder_disable)
            compose.awaitRoute("Reminders")
            compose.waitUntil(12_000) { ui.state.financeRule == null && ui.state.rules.size == 1 }
            assertQuiet()
            return
        }
        assertQuiet()
        lockAppViaSettings()
        openPostedNotification(awaitPostedCopy(HabitReminderCopy.FINANCE, timeout = 210_000).first, "Finances")

    }

    private fun goalsOnly(gridOnly: Boolean = false) {
        addGoal()
        val id = dao.getAllGoals().single().id
        openGoalEditor()
        compose.offerCapture("week")
        compose.awaitTag("weekday5").assertIsOn()
        compose.awaitTag("weekday7").performClick().assertIsOn()
        compose.awaitTag("weekday5").assertIsOn()
        act(R.string.reminder_monthly)
        compose.awaitTag("monthDay31").scrollIntoViewIfNeeded().performClick().assertIsOn()
        compose.awaitTag("monthDay1").assertIsOn()
        compose.awaitTag("monthDay15").performClick().assertIsOn()
        compose.awaitTag("monthDay1").performClick().assertIsOff()
        compose.awaitTag("reminderDaySummary").assertTextEquals("15, 31")
        val before = compose.awaitTag("monthDay30").scrollIntoViewIfNeeded().fetchSemanticsNode().boundsInRoot
        compose.awaitTag("monthDay31").performClick().assertIsOff()
        compose.waitForIdle()
        assertEquals(before, compose.awaitTag("monthDay30").fetchSemanticsNode().boundsInRoot)
        compose.awaitTag("monthDay30").performClick().assertIsOn()
        compose.awaitTag("reminderDaySummary").assertTextEquals("15, 30")
        compose.awaitTag("monthDay30").performClick().assertIsOff()
        compose.awaitTag("monthDay31").performClick().assertIsOn()
        if (gridOnly) return
        compose.offerCapture("month")
        for (day in 1..3) compose.awaitTag("monthDay$day").performClick()
        compose.awaitTag("reminderDaySummary").assertTextEquals(context.getString(R.string.reminder_month_selection, 5))
        for (day in 1..3) compose.awaitTag("monthDay$day").performClick()
        compose.awaitTag("reminderDaySummary").assertTextEquals("15, 31")
        act(R.string.reminder_weekly)
        compose.awaitTag("weekday7").assertIsOn()
        act(R.string.reminder_monthly)
        compose.awaitTag("monthDay31").assertIsOn()
        compose.awaitTag("monthDay15").assertIsOn()
        action(context.getString(R.string.reminder_enable)).scrollIntoViewIfNeeded().performClick()
        respondToPermission(allow = true)
        compose.awaitRoute("GoalDetails")
        compose.waitUntil(12_000) { ui.state.goalRule(id)?.cadence == ReminderCadence.MONTHLY && ui.state.armed != null }
        assertEquals(ReminderKind.GOAL, ui.state.armed?.slot?.target?.kind)
        assertEquals(listOf(15, 31), ui.state.goalRule(id)?.selectedDays)
        // Ordinary top-up records the local reason for the pause. Disable the explicit rule independently.
        act(R.string.goal_top_up)
        enter(R.string.sum, "10")
        compose.awaitTag("goal_adjustment_confirm").performClick()
        compose.waitUntil(12_000) { dao.getGoal(id)?.savedSum?.toInt() == 10 }
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("goal_adjustment_confirm").fetchSemanticsNodes(false).isEmpty() }
        openGoalEditor()
        compose.awaitTag("monthDay31").assertIsOn()
        compose.awaitTag("monthDay15").assertIsOn()
        action(context.getString(R.string.reminder_disable)).scrollIntoViewIfNeeded().performClick()
        compose.awaitRoute("GoalDetails")
        openSettings()
        assertDeadlineSwitches()
        compose.waitUntil(12_000) { ui.state.rules.isEmpty() && ui.state.armed?.slot?.afterPause == true }
        assertEquals(id, ui.state.armed?.slot?.target?.goalId)
        assertTrue(dao.getAllFinances().isEmpty() && ui.state.financeRule == null)
        assertQuiet()
        lockAppViaSettings()
        fireArmed()
        openPostedNotification(awaitPostedCopy(HabitReminderCopy.PAUSE_GOAL).first, "GoalDetails")
        compose.onNodeWithText("Test savings").assertIsDisplayed()
        assertTrue(dao.getAllFinances().isEmpty())
    }

    private fun weeklySchedules() {
        addGoal("Oslo")
        openGoalEditor()
        compose.awaitTag("weekday6").performClick().assertIsOn()
        compose.awaitTag("weekday5").performClick().assertIsOff()
        action(context.getString(R.string.reminder_enable)).scrollIntoViewIfNeeded().performClick()
        respondToPermission(allow = true)
        openSettings()
        val finance = context.getString(R.string.reminder_finance)
        action(finance).performClick()
        for (day in listOf(2, 4, 6, 7)) compose.awaitTag("weekday$day").performClick().assertIsOff()
        action(context.getString(R.string.reminder_enable)).scrollIntoViewIfNeeded().performClick()
        compose.waitUntil(12_000) { ui.state.financeRule?.dayMask == 21 }
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("financeReminderSheet").fetchSemanticsNodes().isEmpty() }
        compose.offerCapture("weeklyBefore")

        val names = java.text.DateFormatSymbols(context.regionalDateLocale()).weekdays
        fun checkCard(title: String, hour: Int, vararg days: Int) {
            val card = action(title).performScrollTo().assertIsDisplayed().assertTextEquals(title)
            val time = "%02d:%02d".format(hour, 0)
            val description = card.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertTrue(description.contains(time))
            assertTrue(description.contains(context.getString(R.string.reminder_on)))
            for (day in 1..7) assertEquals(day in days, description.contains(names[day % 7 + 1]))
        }
        checkCard("Oslo", 18, 6)
        checkCard(finance, 20, 1, 3, 5)
        action(finance).performTouchInput { click(Offset(centerX, height * .8f)) }
        compose.awaitTag("weekday6").performClick().assertIsOn()
        action(context.getString(R.string.due_apply)).scrollIntoViewIfNeeded().performClick()
        compose.waitUntil(12_000) { ui.state.financeRule?.dayMask == 53 }
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("financeReminderSheet").fetchSemanticsNodes().isEmpty() }
        checkCard(finance, 20, 1, 3, 5, 6)
        compose.offerCapture("weeklyAfter")
    }

    private fun editGoalFromSettings() {
        addGoal()
        val id = dao.getAllGoals().single().id
        openGoalEditor()
        compose.awaitTag("weekday1").performClick().assertIsOn()
        compose.awaitTag("weekday5").assertIsOn()
        assertWeekSummary(1, 5)
        compose.offerCapture("weeklyPair")
        action(context.getString(R.string.reminder_enable)).scrollIntoViewIfNeeded().performClick()
        respondToPermission(allow = true)
        compose.waitUntil(12_000) { ui.state.goalRule(id)?.selectedDays == listOf(1, 5) }
        openSettings()
        fun edit() {
            action("Test savings").performScrollTo().performClick()
            compose.awaitTag("goalReminderSheet").assertIsDisplayed()
        }
        edit()
        compose.awaitTag("weekday1").performClick().assertIsOff()
        compose.awaitTag("weekday5").assertIsOn().assertIsNotEnabled()
        pressBack()
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("goalReminderSheet").fetchSemanticsNodes(false).isEmpty() }
        compose.awaitRoute("Reminders")
        assertEquals(listOf(1, 5), ui.state.goalRule(id)?.selectedDays)
        edit()
        compose.awaitTag("weekday1").assertIsOn()
        compose.awaitTag("weekday3").performClick()
        action(context.getString(R.string.due_apply)).scrollIntoViewIfNeeded().performClick()
        compose.waitUntil(12_000) { ui.state.goalRule(id)?.selectedDays == listOf(1, 3, 5) }
        compose.awaitRoute("Reminders")
    }

    private fun debtsOnly() {
        addDebt()
        openSettings()
        assertDeadlineSwitches()
        assertQuiet()
        assertTrue(reminders.needsPermission())
        assertNull(ui.state.armed)
        // Grant Android permission without turning on any feature in Aftersum.
        inst.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        reminders.refresh()
        compose.waitUntil(12_000) { ui.allowed && ui.state.armed?.slot?.afterPause == true }
        assertEquals(ReminderKind.DEBT_REVIEW, ui.state.armed?.slot?.target?.kind)
        assertTrue(ui.state.rules.isEmpty() && dao.getAllFinances().isEmpty())
        lockAppViaSettings()
        fireArmed()
        openPostedNotification(awaitPostedCopy(HabitReminderCopy.PAUSE_DEBT).first, "Debts")
        assertTrue(dao.getAllFinances().isEmpty())
    }

    private fun scheduledGoalCopy() {
        addGoal()
        openGoalEditor()
        action(context.getString(R.string.reminder_enable)).scrollIntoViewIfNeeded().performClick()
        respondToPermission(allow = true)
        compose.awaitRoute("GoalDetails")
        compose.waitUntil(12_000) { ui.state.armed?.slot?.afterPause == false }
        val firstDay = checkNotNull(ui.state.armed).slot.day
        openSettings()
        lockAppViaSettings()
        fireArmed()
        val group = HabitReminderCopy.SCHEDULED_GOAL
        val (_, first) = awaitPostedCopy(group)
        assertNotNull(first)
        // Android can expose the notification before the success record has committed.
        compose.waitUntil(5000) { HabitReminderStore(context).load().lastCopyAlternates[group] == first }
        notifications.activeNotifications.first { it.tag?.startsWith(HabitReminders.TAG) == true }
            .let { notifications.cancel(it.tag, it.id) }
        compose.waitUntil(12_000) { notifications.activeNotifications.none { it.tag?.startsWith(HabitReminders.TAG) == true } }
        compose.waitUntil(12_000) { ui.state.armed?.slot?.let { !it.afterPause && it.day > firstDay } == true }
        fireArmed()
        val (posted, second) = awaitPostedCopy(group)
        assertEquals(!checkNotNull(first), second)
        compose.waitUntil(5000) { HabitReminderStore(context).load().lastCopyAlternates[group] == second }
        openPostedNotification(posted, "GoalDetails")
        compose.onNodeWithText("Test savings").assertIsDisplayed()
    }

    private fun financePauseCopy(kind: FinanceCategoryStateData) {
        val income = kind == FinanceCategoryStateData.INCOME
        if (income) act(R.string.revenues)
        addFinance(kind)
        assertQuiet()
        inst.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        reminders.refresh()
        compose.waitUntil(12_000) { ui.allowed && ui.state.armed?.slot?.afterPause == true }
        assertTrue(ui.state.rules.isEmpty())
        lockAppViaSettings()
        fireArmed()
        val group = if (income) HabitReminderCopy.PAUSE_INCOME else HabitReminderCopy.PAUSE_EXPENSE
        openPostedNotification(awaitPostedCopy(group).first, "Finances")
    }

    private fun assertDeadlineSwitches() {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertCountEquals(2)
    }

    private fun assertWeekSummary(vararg days: Int) {
        val locale = androidx.core.os.ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: java.util.Locale.getDefault()
        val names = java.text.DateFormatSymbols(locale).shortWeekdays
        val expected = days.joinToString(", ") { day ->
            names[day % 7 + 1].trimEnd('.').replaceFirstChar { it.titlecase(locale) }
        }
        compose.awaitTag("reminderDaySummary").assertTextEquals(expected)
    }

    private fun financeOfferJourney(checkVisits: Boolean = false) {
        val now = System.currentTimeMillis()
        reminders.clock = { if (checkVisits) cal.at(cal.day(now) - 1, 12 * 60) else now }
        addFinance(FinanceCategoryStateData.EXPENSE)
        compose.waitUntil(12_000) { ui.state.financeOfferEntries == 1 }
        compose.onNodeWithTag("financeReminderSheet").assertDoesNotExist()
        compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
        assertQuiet()

        reminders.clock = { now }
        if (checkVisits) act(R.string.revenues)
        addFinance(if (checkVisits) FinanceCategoryStateData.INCOME else FinanceCategoryStateData.EXPENSE)
        compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()
        compose.onNodeWithTag("financeReminderSheet").assertDoesNotExist()
        compose.offerCapture("finance")
        if (checkVisits) {
            compose.waitUntil(5000) { ui.state.visitsShown == 1 }
            inst.runOnMainSync {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<com.breckneck.debtbook.core.MainActivity>().single().recreate()
            }
            compose.awaitRoute("Finances")
            compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()
            assertEquals(1, ui.state.visitsShown)
            val session = checkNotNull(ui.state.lastVisitShown)
            repeat(4) {
                tab("goals", "Goals")
                tab("finances", "Finances")
                compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()
                assertEquals(1, ui.state.visitsShown)
                assertEquals(session, ui.state.lastVisitShown)
            }
            act(R.string.reminder_configure)
            compose.awaitTag("financeReminderSheet").assertIsDisplayed()
            pressBack()
            compose.waitUntil(12_000) { compose.onAllNodesWithTag("financeReminderSheet").fetchSemanticsNodes(false).isEmpty() }
            compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()
            text(R.string.reminder_settings_hint).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.reminder_dismiss)).performClick()
            compose.waitUntil(5_000) { ui.state.financeOfferCardDismissed }
            text(R.string.reminder_settings_hint).assertIsDisplayed()
            compose.offerCapture("dismissHint")
            tab("goals", "Goals")
            text(R.string.reminder_settings_hint).assertIsDisplayed()
            compose.offerCapture("hintOnGoals")
            tab("finances", "Finances")
            compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
            assertEquals(1, ui.state.visitsShown)
            addGoal()
            val id = dao.getAllGoals().single().id
            val label = context.getString(R.string.top_up_offer_title)
            compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("GoalDetails")))
                .performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed()
            compose.waitUntil(5000) { id !in ui.state.newGoals }
            pressBack()
            compose.awaitRoute("Goals")
            compose.onNodeWithText("Test savings").performClick()
            compose.awaitRoute("GoalDetails")
            openGoalEditor()
            pressBack()
            compose.awaitRoute("GoalDetails")
            compose.onNodeWithText(label).assertDoesNotExist()
            openSettings()
            act(R.string.reminder_finance)
        } else {
            val configure = action(context.getString(R.string.reminder_configure))
            val button = compose.awaitTag("addFinanceButton").fetchSemanticsNode().boundsInWindow
            assertFalse(button.overlaps(configure.fetchSemanticsNode().boundsInWindow))
            configure.performTouchInput { click() }
        }
        compose.awaitTag("financeReminderTime").assertIsDisplayed()
        for (day in 1..7) compose.awaitTag("weekday$day").assertIsDisplayed().assertIsOn()
        compose.awaitTag("reminderDaySummary").assertTextEquals(context.getString(R.string.reminder_every_day))
        compose.offerCapture("allDays")
        if (!checkVisits) {
            for (day in 2..7) compose.awaitTag("weekday$day").performClick().assertIsOff()
            compose.awaitTag("weekday1").assertIsOn().assertIsNotEnabled()
            compose.awaitTag("weekday3").performClick()
            compose.awaitTag("weekday5").performClick().assertIsOn()
            assertWeekSummary(1, 3, 5)
        }
        compose.offerCapture("sheet")
        configureTime(19, 25)
        act(R.string.reminder_enable)
        respondToPermission(allow = true)
        compose.waitUntil(12_000) { ui.state.financeRule?.minute == 1165 && ui.allowed }
        assertEquals(if (checkVisits) 127 else 21, ui.state.financeRule?.dayMask)
        compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
        text(R.string.reminder_settings_hint).assertDoesNotExist()
        if (!checkVisits) {
            openSettings()
            act(R.string.reminder_finance)
            compose.awaitTag("financeReminderSheet").assertIsDisplayed()
            action(context.getString(R.string.reminder_disable)).scrollIntoViewIfNeeded().performClick()
            compose.waitUntil(12_000) { ui.state.financeRule == null && text(R.string.reminder_settings_hint).isDisplayed() }
            compose.offerCapture("disabledHint")
            pressBack()
            compose.awaitRoute("Settings")
            tab("finances", "Finances")
            compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
        }
    }

    private fun addFinance(kind: FinanceCategoryStateData) {
        act(if (kind == FinanceCategoryStateData.EXPENSE) R.string.expenses else R.string.revenues)
        val name = "Journey category ${kind.name}"
        if (dao.getAllFinanceCategories().none { it.name == name }) {
            dao.insertFinanceCategory(FinanceCategoryData(0, name, kind, "#E6B772", 0x1F4DA))
        }
        val label = context.getString(if (kind == FinanceCategoryStateData.EXPENSE)
            R.string.finance_add_expense else R.string.finance_add_income)
        compose.waitUntil(12_000) {
            compose.onAllNodes(hasTestTag("addFinanceButton") and (hasText(label) or hasContentDescription(label)))
                .fetchSemanticsNodes(false).isNotEmpty()
        }
        compose.awaitTag("addFinanceButton").performClick()
        compose.awaitRoute("FinanceForm")
        enter(R.string.sum, "12")
        act(R.string.category)
        action(name).scrollIntoViewIfNeeded().performClick()
        compose.waitUntil(12_000) {
            compose.onAllNodes(hasText(name) and hasAnyAncestor(hasTestTag("FinanceForm")))
                .fetchSemanticsNodes(false).size == 1 &&
                compose.onAllNodes(hasText(name)).fetchSemanticsNodes(false).size == 1
        }
        val entries = dao.getAllFinances().size
        compose.waitForIdle()
        action(context.getString(R.string.finance_save_entry)).assertIsEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.awaitRoute("Finances")
        compose.waitUntil(12_000) { dao.getAllFinances().size == entries + 1 }
    }

    private fun addDebt() {
        tab("debts", "Debts")
        compose.awaitTag("addHumanButton").performClick()
        compose.awaitRoute("DebtForm")
        compose.awaitTag("humanNameEditText").performTextReplacement("Test debt")
        compose.awaitTag("debtSumEditText").performTextReplacement("25")
        compose.awaitTag("setFinanceButton").performClick()
        compose.awaitRoute("DebtPerson")
        assertQuiet()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose.awaitRoute("Debts")
    }

    private fun goalDeadline() {
        fillGoalForm()
        action(context.getString(R.string.goal_choose_date)).performScrollTo().performClick()
        var digits = ""
        onResumedLauncherActivity { activity ->
            val locale = activity.regionalDateLocale()
            val pattern = DateFormat.getBestDateTimePattern(locale, "yyyyMMdd").filter { it in "yMd" }
            digits = SimpleDateFormat(pattern, locale).format(requireNotNull(LedgerDate.localDate("2099-12-29")))
        }
        val input = hasSetTextAction() and hasAnyAncestor(isDialog())
        compose.waitUntil(5000) { compose.onAllNodes(input).fetchSemanticsNodes(false).isNotEmpty() }
        compose.onNode(input).performTextReplacement(digits)
        action(context.getString(android.R.string.ok)).assertIsEnabled().performClick()
        val offer = compose.awaitTag("deadlineOffer").assertIsDisplayed()
        val save = action(context.getString(R.string.goal_create))
        compose.waitUntil(5_000) {
            offer.fetchSemanticsNode().boundsInWindow.bottom <= save.fetchSemanticsNode().boundsInWindow.top
        }
        compose.offerCapture("goalDue")
        action(context.getString(R.string.reminder_not_now)).performTouchInput { click() }
        text(R.string.reminder_off).assertIsDisplayed()
        act(R.string.edit)
        action(context.getString(R.string.reminder_enable)).performTouchInput { click() }
        text(R.string.reminder_after_save).assertIsDisplayed()
        assertNull(ui.state.goalDue)
        assertQuiet()
        save.performClick()
        respondToPermission(allow = true)
        compose.awaitRoute("GoalDetails")
        compose.waitUntil(12_000) { ui.state.goalDue != null }
        assertNull(ui.state.debtDue)
        assertNull(ui.state.goalRule(dao.getAllGoals().single().id))
    }

    private fun fillGoalForm(name: String = "Test savings") {
        tab("goals", "Goals")
        compose.awaitTag("addGoalButton").performClick()
        compose.awaitRoute("GoalForm")
        enter(R.string.name, name)
        enter(R.string.goal_target_amount, "250")
    }

    private fun addGoal(name: String = "Test savings") {
        fillGoalForm(name)
        act(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        assertQuiet()
    }

    private fun openGoalEditor() {
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("GoalDetails")))
            .performScrollToNode(hasText(context.getString(R.string.reminder_goal)) or hasTestTag("goalReminderOffer"))
        if (compose.onAllNodesWithTag("goalReminderOffer").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(context.getString(R.string.reminder_off)).assertDoesNotExist()
            compose.offerCapture("goal")
            act(R.string.reminder_configure)
        } else act(R.string.reminder_goal)
        compose.awaitTag("goalReminderSheet").assertIsDisplayed()
    }

    private fun openSettings(checkTile: () -> Unit = {}) {
        if (compose.onAllNodesWithTag("GoalDetails").fetchSemanticsNodes(false).isNotEmpty()) {
            pressBack()
            compose.awaitRoute("Goals")
        }
        tab("settings", "Settings")
        action(context.getString(R.string.reminders_title)).performScrollTo()
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("Settings"))).performTouchInput {
            swipeUp(startY = height * .68f, endY = height * .48f)
        }
        val tile = action(context.getString(R.string.reminders_title)).performScrollTo().assertIsDisplayed()
        tile.assertTextContains(context.getString(R.string.settings_reminders_detail))
        val backup = action(context.getString(R.string.synchronization))
        assertEquals(backup.fetchSemanticsNode().size.width, tile.fetchSemanticsNode().size.width)
        compose.offerCapture("remindersTile")
        checkTile()
        tile.performTouchInput { click(Offset(width * .85f, centerY)) }
        compose.awaitRoute("Reminders")
    }

    private fun lockAppViaSettings() {
        if (compose.routeIsVisible("Reminders")) {
            pressBack()
            compose.awaitRoute("Settings")
        }
        tab("settings", "Settings")
        action(context.getString(R.string.pin_code_lock)).performScrollTo()
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("Settings"))).performTouchInput {
            swipeUp(startY = height * .72f, endY = height * .42f)
        }
        action(context.getString(R.string.pin_code_lock)).performScrollTo().performClick()
        compose.awaitRoute("AppSecurity")
        act(R.string.enable_pin)
        compose.awaitRoute("PinManagement")
        enterPin("2468")
        enterPin("2468")
        compose.awaitRoute("AppSecurity")
        finishLauncherActivities()
        AuthSession.lock()
        assertFalse(AuthSession.isUnlocked)
    }

    private fun enterPin(code: String) = code.forEach { action(it.toString()).performClick() }

    private fun configureTime(hour: Int, minute: Int) {
        compose.awaitTag("financeReminderTime").performClick()
        compose.awaitTag("timeDial").assertIsDisplayed()
        compose.offerCapture("dial")
        compose.awaitTag("timeMode").performClick()
        compose.awaitTag("timeInput").assertIsDisplayed()
        compose.offerCapture("manualTime")
        val label = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNode(hasText(context.getString(R.string.due_apply)) and hasAnyAncestor(hasTestTag("timeConfirm")),
            useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(label) }
        assertEquals(1, label.single().lineCount)
        val line = label.single()
        assertFalse(line.isLineEllipsized(0))
        assertEquals(line.layoutInput.text.length, line.getLineEnd(0))
        assertTrue("Apply label must fit", line.getLineRight(0) <= line.size.width + 1f)
        val fields = compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(hasTestTag("timeInput")))
        fields[0].performTextReplacement("%02d".format(java.util.Locale.ROOT, hour))
        fields[1].performTextReplacement("%02d".format(java.util.Locale.ROOT, minute))
        compose.awaitTag("timeConfirm").performClick()
    }

    private fun fireArmed() {
        val armed = checkNotNull(ui.state.armed)
        reminders.clock = { armed.slot.at + 2000 }
        context.sendBroadcast(Intent(context, HabitReminderReceiver::class.java).apply {
            action = HabitReminders.DELIVER
            data = "aftersum://habit-alarm/${armed.token}".toUri()
        })
    }

    private fun awaitPostedCopy(group: HabitReminderCopy, timeout: Long = 15_000): Pair<Notification, Boolean?> {
        fun current() = notifications.activeNotifications.firstOrNull { it.tag?.startsWith(HabitReminders.TAG) == true }?.notification
        compose.waitUntil(timeout) { current() != null }
        val posted = checkNotNull(current())
        val title = posted.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        val body = posted.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        val candidates: List<Boolean?> = if (group.hasAlternate) listOf(false, true) else listOf(null)
        val pair = candidates.map { it to group.text(it) }.singleOrNull { (_, copy) ->
            context.getString(copy.title) == title && context.getString(copy.body) == body
        }
        assertNotNull("Unexpected title/body for $group: $title / $body", pair)
        assertEquals(body, posted.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
        return posted to checkNotNull(pair).first
    }

    private fun openPostedNotification(
        posted: Notification,
        route: String,
        pending: android.app.PendingIntent = posted.contentIntent,
    ) {
        val fromShade = InstrumentationRegistry.getArguments().getString("localReminderTap") == "shade"
        if (fromShade) {
            shell("cmd statusbar expand-notifications") // Device acceptance: tap the real notification.
        } else if (Build.VERSION.SDK_INT < 29) {
            pending.send()
        } else {
            val automation = inst.uiAutomation
            val options = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) {
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            // Send the actual posted PendingIntent; no activity or navigation is injected by this test.
            automation.adoptShellPermissionIdentity("android.permission.START_ACTIVITIES_FROM_BACKGROUND")
            try {
                pending.send(context, 0, null, null, null, null, options.toBundle())
            } finally {
                automation.dropShellPermissionIdentity()
            }
        }
        compose.waitUntil(if (fromShade) 45_000 else 15_000) { compose.onAllNodesWithText("9").fetchSemanticsNodes(false).isNotEmpty() }
        assertFalse(AuthSession.isUnlocked)
        enterPin("9999")
        assertFalse(AuthSession.isUnlocked)
        enterPin("2468")
        compose.awaitRoute(route)
        assertTrue(AuthSession.isUnlocked)
    }

    private fun notificationPermissionButton(allow: Boolean): AccessibilityNodeInfo? {
        val button = if (allow) "permission_allow_button" else "permission_deny_button"
        return listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller").firstNotNullOfOrNull {
            inst.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$it:id/$button")?.firstOrNull()
        }
    }

    private fun assertQuiet() {
        if (Build.VERSION.SDK_INT < 33) return
        inst.uiAutomation.waitForIdle(300, 4000)
        assertNull("Permission dialog must not appear here", notificationPermissionButton(true))
    }

    private fun respondToPermission(allow: Boolean) {
        if (Build.VERSION.SDK_INT < 33) {
            assertTrue(reminders.ui.value.allowed)
            return
        }
        compose.waitUntil(12_000) { notificationPermissionButton(allow) != null }
        assertTrue(checkNotNull(notificationPermissionButton(allow)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        compose.waitUntil(12_000) { reminders.needsPermission() != allow && notificationPermissionButton(true) == null }
    }

    private fun tab(key: String, route: String) {
        if (!compose.routeIsVisible(route)) {
            compose.awaitTag("bottomTab-$key").performClick()
        }
        compose.awaitRoute(route)
    }
    private fun action(label: String): SemanticsNodeInteraction {
        val matcher = hasText(label) and hasClickAction()
        compose.waitUntil(12_000) { compose.onAllNodes(matcher).fetchSemanticsNodes(false).size == 1 }
        return compose.onNode(matcher)
    }
    private fun enter(@StringRes label: Int, value: String) = compose
        .onNode(hasText(context.getString(label)) and hasSetTextAction()).performScrollTo().performTextReplacement(value)
    private fun act(@StringRes label: Int) = action(context.getString(label)).performClick()
    private fun text(@StringRes label: Int) = compose.onNodeWithText(context.getString(label))
    private fun shell(command: String) = AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    @After fun cleanup() {
        if (!ran) return
        reminders.clock = System::currentTimeMillis
        if (Build.VERSION.SDK_INT >= 33) shell("cmd statusbar collapse")
        finishLauncherActivities()
        AuthSession.lock()
    }
}
