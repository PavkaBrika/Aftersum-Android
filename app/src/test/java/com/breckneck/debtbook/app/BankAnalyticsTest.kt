package com.breckneck.debtbook.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.finance.bank.BankHost
import com.breckneck.debtbook.finance.bank.BankTracking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankAnalyticsTest {
    private val events = mutableListOf<Pair<String, Map<String, String>>>()
    private val analytics = EntryAnalytics(true) { name, args -> events += name to args }
    private val host = BankHost(PaddingValues(0.dp), analytics, active = true, busy = false, error = 0)

    @Test fun onlyVisibleActiveActionsCountOnceAcrossRowsRotationAndRetry() {
        val visited = arrayListOf<String>()
        val inactive = BankTracking(host.copy(active = false), "statement_preview", visited)
        inactive.impression(null, true)
        inactive.impression("save", true)
        inactive.press("save") { error("Inactive route") }
        val first = BankTracking(host, "statement_preview", visited)
        first.impression("save", false)
        assertTrue(events.isEmpty())
        repeat(10) { first.impression("inspect", true) }
        first.impression(null, true)
        first.impression("save", true)
        var attempts = 0
        first.press("save") { attempts++ }
        val busy = BankTracking(host.copy(busy = true), "statement_preview", visited)
        busy.press("save") { attempts++ }
        busy.impression("bulk", true)
        val restored = BankTracking(host, "statement_preview", ArrayList(visited))
        restored.impression("inspect", true)
        restored.impression("save", true)
        restored.press("save") { attempts++ }
        analytics.bankImportSaved()
        assertEquals(2, attempts)
        val screen = mapOf("screen" to "statement_preview")
        val save = screen + ("action" to "save")
        assertEquals(listOf(
            "screen_shown" to screen,
            "action_shown" to screen + ("action" to "inspect"),
            "action_shown" to save,
            "action_pressed" to save,
            "action_pressed" to save,
            "bank_import_saved" to save,
        ), events)
        BankTracking(host, "statement_preview", arrayListOf()).impression(null, true)
        assertEquals(2, events.count { it.first == "screen_shown" })
    }

    @Test fun doNotExposeInputEvenIfItLooksLikeAnEventKey() {
        listOf("coffee", "bank_unknown", "ru.bank.app", "bank_name", "12.50", "my_account.csv").forEach {
            analytics.bankEvent(it)
            analytics.bankEvent("bank_sources", it, true)
        }
        analytics.bankEvent("statement_preview", "pick_app")
        analytics.bankEvent("bank_account", pressed = true)
        assertTrue(events.isEmpty())
        val editor = BankTracking(host, "bank_rule_editor", arrayListOf())
        editor.impression("rule_income", true)
        editor.impression("rule_expense", true)
        editor.press("rule_expense") {}
        val screen = mapOf("screen" to "bank_rule_editor")
        val direction = screen + ("action" to "choose_direction")
        assertEquals(listOf("screen_shown" to screen, "action_shown" to direction, "action_pressed" to direction), events)
    }

    @Test fun menuAndRepeatDecisionKeepSeparateScreens() {
        analytics.actionShown(EntryAction.OPEN_BANKS)
        analytics.actionPressed(EntryAction.OPEN_BANKS)
        analytics.screenShown(EntryScreen.CSV_PREVIEW)
        analytics.actionShown(EntryAction.REQUEST_CSV_REPEAT)
        analytics.actionPressed(EntryAction.REQUEST_CSV_REPEAT)
        analytics.screenShown(EntryScreen.CSV_REPEAT)
        analytics.actionPressed(EntryAction.CANCEL_CSV_REPEAT)
        analytics.screenShown(EntryScreen.CSV_REPEAT)
        analytics.actionPressed(EntryAction.CONFIRM_CSV_REPEAT)
        assertEquals(listOf(
            "finances/open_banks", "finances/open_banks", "csv_preview/",
            "csv_preview/request_repeat", "csv_preview/request_repeat",
            "csv_repeat/", "csv_repeat/cancel", "csv_repeat/", "csv_repeat/confirm_repeat",
        ), events.map { (_, params) -> params.getValue("screen") + "/" + params["action"].orEmpty() })
        assertTrue(events.none { it.first.endsWith("_saved") })
    }

    @Test fun correctionAndBackHaveOnlyRegisteredActions() {
        val tracker = BankTracking(host, "bank_review", arrayListOf())
        val actions = listOf("edit_fields", "change_direction", "show_more", "apply_correction", "back")
        actions.forEach {
            tracker.press(it) {}
            if (it != "back") tracker.impression(it, true)
        }
        val screen = mapOf("screen" to "bank_review")
        val expected = mutableListOf("screen_shown" to screen)
        actions.forEach {
            val params = screen + ("action" to it)
            if (it != "back") expected += "action_shown" to params
            expected += "action_pressed" to params
        }
        assertEquals(expected, events)
    }

    @Test fun failureOrDisabledSdkDoesNotBlockSave() {
        var attempted = 0
        var accepted = 0
        for (enabled in listOf(false, true)) {
            val unavailable = EntryAnalytics(enabled) { _, _ -> attempted++; error("SDK unavailable") }
            val tracker = BankTracking(host.copy(analytics = unavailable), "statement_preview", arrayListOf())
            tracker.impression("save", true)
            tracker.press("save") { accepted++ }
            unavailable.bankImportSaved()
        }
        assertEquals(4, attempted)
        assertEquals(2, accepted)
    }
}
