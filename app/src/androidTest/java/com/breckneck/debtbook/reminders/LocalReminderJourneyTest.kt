package com.breckneck.debtbook.reminders

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.AuthSession
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.routeIsVisible
import com.breckneck.debtbook.debt.awaitTag
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.onboardingAction
import com.breckneck.debtbook.testing.startFirstEntry
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderCalendar
import com.breckneck.deptbook.domain.reminders.ReminderKind
import database.AppDataBase
import entity.FinanceCategoryData
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.TimeZone
import util.FinanceCategoryStateData

/** Run with -e localReminderJourney offer|allow|deny|goals|debts|goal-copy|expense-pause|income-pause, on a clean disposable install each time. */
@SdkSuppress(minSdkVersion = 33)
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

    @Test fun fromCleanLauncherToNotificationSettingsAndProtectedDestination() {
        val mode = InstrumentationRegistry.getArguments().getString("localReminderJourney")
        assumeTrue(mode in listOf("offer", "allow", "deny", "goals", "debts", "goal-copy", "expense-pause", "income-pause"))
        check(dao.getAllFinances().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllGoals().isEmpty()) {
            "Use a clean install, not a personal ledger"
        }
        ran = true
        inst.uiAutomation.serviceInfo = inst.uiAutomation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        }
        context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("ads_disabled", true).putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
        context.launchFromFirstRunLauncher()
        compose.startFirstEntry(context)
        assertQuiet()
        compose.onboardingAction(context, R.string.first_entry_skip).performScrollTo().performClick()
        compose.awaitRoute("Finances")
        assertQuiet()
        when (mode) {
            "offer" -> financeOfferJourney()
            "goals" -> goalsOnly()
            "debts" -> debtsOnly()
            "goal-copy" -> scheduledGoalCopy()
            "expense-pause" -> financePauseCopy(FinanceCategoryStateData.EXPENSE)
            "income-pause" -> financePauseCopy(FinanceCategoryStateData.INCOME)
            else -> fullJourney(allow = mode == "allow")
        }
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
        text(if (allow) R.string.reminder_daily_income else R.string.reminder_daily_expense).assertIsDisplayed()
        compose.awaitRoute("Reminders")
        // Leave enough time for the permission dialog and PIN setup. In allow mode the OS fires the alarm.
        if (allow) {
            val upcoming = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MINUTE, 2) }
            configureTime(upcoming.get(java.util.Calendar.HOUR_OF_DAY), upcoming.get(java.util.Calendar.MINUTE))
        }
        act(R.string.reminder_enable)
        respondToPermission(allow)
        compose.awaitRoute("Reminders")
        compose.waitUntil(12_000) { ui.state.financeRule?.target?.kind == ReminderKind.valueOf(kind.name) && ui.allowed == allow }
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
        openPostedNotification(awaitPostedCopy(HabitReminderCopy.SCHEDULED_INCOME, timeout = 210_000).first, "FinanceForm")
        text(R.string.finance_new_income).assertExists()
    }

    private fun goalsOnly() {
        addGoal()
        val id = dao.getAllGoals().single().id
        openGoalEditor()
        act(R.string.reminder_frequency)
        act(R.string.reminder_monthly)
        act(R.string.reminder_enable)
        respondToPermission(allow = true)
        compose.awaitRoute("GoalDetails")
        compose.waitUntil(12_000) { ui.state.goalRule(id)?.cadence == ReminderCadence.MONTHLY && ui.state.armed != null }
        assertEquals(ReminderKind.GOAL, ui.state.armed?.slot?.target?.kind)
        // Ordinary top-up records the local reason for the pause. Disable the explicit rule independently.
        act(R.string.goal_top_up)
        enter(R.string.sum, "10")
        compose.awaitTag("goal_adjustment_confirm").performClick()
        compose.waitUntil(12_000) { dao.getGoal(id)?.savedSum?.toInt() == 10 }
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("goal_adjustment_confirm").fetchSemanticsNodes(false).isEmpty() }
        openGoalEditor()
        act(R.string.reminder_disable)
        compose.awaitRoute("GoalDetails")
        openSettings()
        assertNoReminderSwitch()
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

    private fun debtsOnly() {
        addDebt()
        openSettings()
        assertNoReminderSwitch()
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
        act(R.string.reminder_enable)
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
        assertEquals(first, HabitReminderStore(context).load().lastCopyAlternates[group])
        notifications.cancel(HabitReminders.TAG, checkNotNull(notifications.activeNotifications.firstOrNull {
            it.tag == HabitReminders.TAG
        }).id)
        compose.waitUntil(12_000) { notifications.activeNotifications.none { it.tag == HabitReminders.TAG } }
        compose.waitUntil(12_000) { ui.state.armed?.slot?.let { !it.afterPause && it.day > firstDay } == true }
        fireArmed()
        val (posted, second) = awaitPostedCopy(group)
        assertEquals(!checkNotNull(first), second)
        assertEquals(second, HabitReminderStore(context).load().lastCopyAlternates[group])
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

    private fun assertNoReminderSwitch() {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertCountEquals(0)
    }

    private fun financeOfferJourney() {
        val now = System.currentTimeMillis()
        reminders.clock = { cal.at(cal.day(now) - 1, 12 * 60) }
        addFinance(FinanceCategoryStateData.EXPENSE)
        compose.waitUntil(12_000) { ui.state.financeDays.size == 1 }
        compose.onNodeWithTag("financeReminderSheet").assertDoesNotExist()
        compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
        assertQuiet()

        reminders.clock = { now }
        act(R.string.revenues)
        addFinance(FinanceCategoryStateData.INCOME)
        val sheet = compose.awaitTag("financeReminderSheet").assertIsDisplayed()
        // The ellipsis menu sits behind the scrim. An immediate tap must not reach it or dismiss the sheet.
        val tapBackdrop = "input tap 150 150"
        shell(tapBackdrop)
        sheet.assertIsDisplayed()
        text(R.string.reminder_finance_offer_title).assertIsDisplayed()
        text(R.string.reminder_finance_offer_detail).assertIsDisplayed()
        text(R.string.reminder_not_now).assertIsDisplayed()
        compose.onNodeWithTag("financeReminderOfferCard").assertDoesNotExist()
        captureFinanceSheet("offer")
        // Advance the sheet coroutine's Compose clock, independently of the calendar clock below.
        compose.mainClock.advanceTimeBy(2_100)
        compose.waitForIdle()
        shell(tapBackdrop)
        waitForFinanceSheetToClose()
        compose.awaitRoute("Finances")
        val shownDay = cal.day(now)
        assertEquals(shownDay, HabitReminderStore(context).load().lastFinanceOfferDay)
        assertNull(ui.state.financeRule)
        compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()

        reminders.clock = { cal.at(shownDay + 6, 12 * 60) }
        addFinance(FinanceCategoryStateData.INCOME)
        compose.waitUntil(12_000) { shownDay + 6 in ui.state.financeDays }
        sheet.assertDoesNotExist()
        assertEquals(shownDay, ui.state.lastFinanceOfferDay)

        reminders.clock = { cal.at(shownDay + 7, 12 * 60) }
        reminders.refresh()
        sheet.assertDoesNotExist() // Reaching the threshold alone does not show any dialog.
        addFinance(FinanceCategoryStateData.INCOME)
        compose.awaitTag("financeReminderSheet").assertIsDisplayed()
        text(R.string.reminder_finance_offer_title).assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.reminder_configure)) and
            hasAnyAncestor(hasTestTag("financeReminderSheet"))).performClick()
        compose.awaitTag("financeReminderTime").assertIsDisplayed()
        text(R.string.reminder_daily_income).assertIsDisplayed()
        compose.awaitRoute("Finances")
        assertNull(ui.state.financeRule)
        assertQuiet()
        configureTime(19, 25)
        captureFinanceSheet("schedule")
        compose.onNode(hasContentDescription(context.getString(R.string.cancel)) and
            hasAnyAncestor(hasTestTag("financeReminderSheet"))).performClick()
        waitForFinanceSheetToClose()
        assertNull(ui.state.financeRule)
        compose.awaitTag("financeReminderOfferCard").assertIsDisplayed()
        compose.onNode(hasText(context.getString(R.string.reminder_configure)) and
            hasAnyAncestor(hasTestTag("financeReminderOfferCard"))).performClick()
        compose.awaitTag("financeReminderTime").assertIsDisplayed()
        text(R.string.reminder_not_now).assertDoesNotExist()
        text(R.string.reminder_daily_income).assertIsDisplayed()
        compose.awaitRoute("Finances")
        assertEquals(shownDay + 7, ui.state.lastFinanceOfferDay)
        configureTime(19, 25)
        act(R.string.reminder_enable)
        respondToPermission(allow = true)
        compose.waitUntil(12_000) { ui.state.financeRule?.target?.kind == ReminderKind.INCOME && ui.allowed }
        assertEquals(19 * 60 + 25, ui.state.financeRule?.minute)
        reminders.clock = { cal.at(shownDay + 14, 12 * 60) }
        addFinance(FinanceCategoryStateData.INCOME)
        compose.waitUntil(12_000) { shownDay + 14 in ui.state.financeDays }
        sheet.assertDoesNotExist()
        assertTrue(HabitReminderStore(context).load().financeReminderConfigured)
    }

    private fun waitForFinanceSheetToClose() {
        compose.waitUntil(12_000) { compose.onAllNodesWithTag("financeReminderSheet").fetchSemanticsNodes(false).isEmpty() }
    }

    private fun captureFinanceSheet(step: String) {
        val bitmap = inst.uiAutomation.takeScreenshot() ?: return
        File(context.getExternalFilesDir(null), "finance-reminder-$step.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    private fun addFinance(kind: FinanceCategoryStateData) {
        val name = "Journey category ${kind.name}"
        if (dao.getAllFinanceCategories().none { it.name == name }) {
            dao.insertFinanceCategory(FinanceCategoryData(0, name, kind, "#E6B772", 0x1F4DA))
        }
        compose.awaitTag("addFinanceButton").performClick()
        compose.awaitRoute("FinanceForm")
        enter(R.string.sum, "12")
        act(R.string.category)
        action(name).performClick()
        val entries = dao.getAllFinances().size
        act(R.string.finance_save_entry)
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

    private fun addGoal() {
        tab("goals", "Goals")
        compose.awaitTag("addGoalButton").performClick()
        compose.awaitRoute("GoalForm")
        enter(R.string.name, "Test savings")
        enter(R.string.goal_target_amount, "250")
        act(R.string.goal_create)
        compose.awaitRoute("GoalDetails")
        assertQuiet()
    }

    private fun openGoalEditor() {
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("GoalDetails")))
            .performScrollToNode(hasText(context.getString(R.string.reminder_goal)))
        act(R.string.reminder_goal)
        compose.awaitRoute("ReminderEditor")
    }

    private fun openSettings() {
        if (compose.onAllNodesWithTag("GoalDetails").fetchSemanticsNodes(false).isNotEmpty()) {
            pressBack()
            compose.awaitRoute("Goals")
        }
        tab("settings", "Settings")
        act(R.string.reminders_title)
        compose.awaitRoute("Reminders")
    }

    private fun lockAppViaSettings() {
        if (compose.routeIsVisible("Reminders")) {
            pressBack()
            compose.awaitRoute("Settings")
        }
        tab("settings", "Settings")
        act(R.string.pin_code_lock)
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
        compose.awaitTag("financeReminderTime")
        val fields = compose.onAllNodes(hasSetTextAction() and hasAnyAncestor(hasTestTag("financeReminderTime")))
        fields[0].performTextReplacement("%02d".format(java.util.Locale.ROOT, hour))
        fields[1].performTextReplacement("%02d".format(java.util.Locale.ROOT, minute))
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
        fun current() = notifications.activeNotifications.firstOrNull { it.tag == HabitReminders.TAG }?.notification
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

    private fun openPostedNotification(posted: Notification, route: String) {
        val fromShade = InstrumentationRegistry.getArguments().getString("localReminderTap") == "shade"
        if (fromShade) {
            shell("cmd statusbar expand-notifications") // Device acceptance: tap the real notification.
        } else {
            val automation = inst.uiAutomation
            val options = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) {
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            // Send the actual posted PendingIntent; no activity or navigation is injected by this test.
            automation.adoptShellPermissionIdentity("android.permission.START_ACTIVITIES_FROM_BACKGROUND")
            try {
                posted.contentIntent.send(context, 0, null, null, null, null, options.toBundle())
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
        inst.uiAutomation.waitForIdle(300, 4000)
        assertNull("Permission dialog must not appear here", notificationPermissionButton(true))
    }

    private fun respondToPermission(allow: Boolean) {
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
        shell("cmd statusbar collapse")
        finishLauncherActivities()
        AuthSession.lock()
    }
}
