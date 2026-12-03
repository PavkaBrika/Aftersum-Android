package com.breckneck.debtbook.debt.reminders

import android.text.format.DateFormat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.debt.awaitTag
import com.breckneck.deptbook.domain.util.LedgerDate
import java.text.SimpleDateFormat
import java.util.GregorianCalendar

internal fun ActivityScenario<MainActivity>.screenString(id: Int, vararg args: Any): String {
    var value = ""
    onActivity { value = if (args.isEmpty()) it.getString(id) else it.getString(id, *args) }
    return value
}

internal fun ComposeTestRule.enterDebtDate(scenario: ActivityScenario<MainActivity>, date: String) {
    var input = ""
    scenario.onActivity { activity ->
        val locale = androidx.core.os.ConfigurationCompat.getLocales(activity.resources.configuration)[0]!!
        val pattern = DateFormat.getBestDateTimePattern(locale, "yyyyMMdd").filter { it in "yMd" }
        input = SimpleDateFormat(pattern, locale)
            .format(requireNotNull(LedgerDate.localDate(date)))
    }
    enterRawDebtDate(scenario, input)
}

internal fun ComposeTestRule.enterRawDebtDate(scenario: ActivityScenario<MainActivity>, input: String) {
    val inputMode = hasTestTag("debtCalendarMode") and hasContentDescription(scenario.screenString(R.string.debt_calendar_input))
    val dateInput = hasSetTextAction() and hasAnyAncestor(hasTestTag("dueDatePicker"))
    waitUntil(5_000) { onAllNodes(dateInput or inputMode).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
    if (onAllNodes(dateInput).fetchSemanticsNodes().isEmpty()) onNode(inputMode).performClick()
    onNode(dateInput).performTextReplacement(input)
}

internal fun ComposeTestRule.openDueCalendarInForm() {
    clickDebtFormAction("createDebtDue")
    awaitTag("dueDatePicker").assertExists()
}

internal fun ComposeTestRule.clickDebtFormAction(tag: String): SemanticsNodeInteraction =
    revealDebtFormAction(tag).performSemanticsAction(SemanticsActions.OnClick)

internal fun ComposeTestRule.revealDebtFormAction(tag: String): SemanticsNodeInteraction {
    val action = awaitTag(tag).performScrollTo()
    val saveTop = awaitTag("setFinanceButton").fetchSemanticsNode().boundsInWindow.top
    val overlap = action.fetchSemanticsNode().boundsInWindow.bottom - saveTop
    if (overlap > 0f) awaitTag("debtFormScroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap + 8f) }
    return action
}

internal fun testDay(offset: Int) = LedgerDate.fromDate(GregorianCalendar().apply { add(java.util.Calendar.DAY_OF_MONTH, offset) }.time)
