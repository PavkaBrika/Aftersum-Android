package com.breckneck.debtbook.core.planning

import com.breckneck.debtbook.core.subscription.PlusOffer
import com.breckneck.debtbook.core.subscription.PlusPlan
import org.junit.Assert.*
import org.junit.Test

class PlanEventsTest {
    private val reports = mutableListOf<Pair<String, Map<String, String>>>()
    private val impressions = arrayListOf<String>()

    private fun tracker(screen: PlanScreen, source: PlusPlace? = null, seen: ArrayList<String> = impressions) =
        PlanEvents(screen, seen, source) { name, fields -> reports.add(name to fields) }

    @Test fun toolExamplesCountOneVisibleActionAndOneLaunchWithoutAnOffer() {
        val guide = tracker(PlanScreen.AFTERSUM_FEATURES)
        repeat(2) { guide.visible(PlanAction.PREVIEW_LIMITS) }
        guide.press(PlanAction.PREVIEW_LIMITS)
        val example = PlanEvents(PlanScreen.FEATURE_EXAMPLE, arrayListOf(), feature = PlanAction.PREVIEW_LIMITS) {
            event, params -> reports.add(event to params)
        }
        repeat(2) { example.visible(PlanAction.OPEN_LIMITS) }
        example.press(PlanAction.OPEN_LIMITS)
        val steps = listOf("screen_shown", "action_shown", "action_pressed")
        assertEquals(steps + steps, reports.map { it.first })
        assertEquals(mapOf("screen" to "aftersum_features", "action" to "preview_limits"), reports[2].second)
        assertEquals(mapOf("screen" to "feature_example", "feature" to "limits", "action" to "open_limits"),
            reports.last().second)
    }

    @Test fun oneAllocationReportsOnlyWhetherItCoveredMultipleLoans() {
        for (multiple in listOf(true, false)) {
            PlanEvents.allocationSaved(multiple) { event, fields -> reports.add(event to fields) }
        }
        assertEquals(listOf("multiple", "single").map { kind ->
            "repayment_allocation_saved" to mapOf("screen" to "repayment_allocation", "action" to "save_allocation", "kind" to kind)
        }, reports)
    }

    @Test fun anOfferIsCountedOnlyWhenCheckoutIsVisibleAndSurvivesRecreation() {
        val fields = mapOf("screen" to "plus", "placement" to "checks")
        val plan = fields + ("action" to "year")
        val buy = fields + ("action" to "buy")
        val first = tracker(PlanScreen.PLUS, PlusPlace.CHECKS)
        first.show()
        first.visible(PlanAction.YEAR)
        first.visible(PlanAction.YEAR)
        first.press(PlanAction.YEAR)
        assertFalse(reports.any { it.first == "plus_offer_shown" })
        first.visible(PlanAction.BUY)
        val restored = tracker(PlanScreen.PLUS, PlusPlace.CHECKS, ArrayList(impressions))
        restored.show()
        restored.visible(PlanAction.BUY)
        restored.visible(PlanAction.CONTINUE)
        val newVisit = tracker(PlanScreen.PLUS, PlusPlace.CHECKS, arrayListOf())
        newVisit.show()
        assertEquals(listOf(
            "screen_shown" to fields,
            "action_shown" to plan,
            "action_pressed" to plan,
            "action_shown" to buy,
            "plus_offer_shown" to buy,
            "action_shown" to fields + ("action" to "continue"),
            "screen_shown" to fields,
        ), reports)
    }

    @Test fun previewIdentifiesTheFeatureWithoutAnotherOfferImpression() {
        val report = PlanEvents(PlanScreen.PLUS_EXAMPLE, impressions, PlusPlace.SETTINGS,
            PlanAction.PREVIEW_SPLIT) { event, params -> reports.add(event to params) }
        val context = mapOf("screen" to "plus_example", "placement" to "settings", "feature" to "split")
        val buy = context + ("action" to "buy")
        report.show()
        report.visible(PlanAction.BUY)
        report.visible(PlanAction.BUY)
        report.press(PlanAction.BUY)
        report.checkout(PlusOffer(PlusPlan.YEAR, 79000, true), null)
        assertEquals(listOf(
            "screen_shown" to context,
            "action_shown" to buy,
            "action_pressed" to buy,
            "plus_checkout_requested" to context + mapOf("plan" to "year", "renewal" to "automatic"),
        ), reports)
    }

    @Test fun aCheckoutErrorAndSuccessfulRetryKeepTheOrderOutOfUnrelatedEvents() {
        val fields = mapOf("screen" to "plus", "placement" to "weekly")
        val checkout = fields + mapOf("plan" to "year", "renewal" to "automatic")
        val offer = PlusOffer(PlusPlan.YEAR, 79000, true)
        val events = tracker(PlanScreen.PLUS, PlusPlace.WEEKLY)
        events.press(PlanAction.BUY)
        events.checkout(offer, null)
        events.checkout(offer, null, "request")
        events.press(PlanAction.BUY)
        events.checkout(offer, null)
        events.checkout(offer, "42")
        assertEquals(listOf(
            "action_pressed" to fields + ("action" to "buy"),
            "plus_checkout_requested" to checkout,
            "plus_checkout_error" to checkout + ("category" to "request"),
            "action_pressed" to fields + ("action" to "buy"),
            "plus_checkout_requested" to checkout,
            "plus_checkout_opened" to checkout + ("order_id" to "42"),
        ), reports)
    }

    @Test fun theExistingFinanceTrackerOwnsTheScreenAndSavingStillWorksIfReportingFails() {
        val tab = tracker(PlanScreen.FINANCES)
        tab.show()
        tab.visible(PlanAction.OPEN_WEEK)
        tab.visible(PlanAction.OPEN_WEEK)
        tab.press(PlanAction.OPEN_WEEK)
        val fields = mapOf("screen" to "finances", "action" to "open_week")
        assertEquals(listOf("action_shown" to fields, "action_pressed" to fields), reports)
        var calls = 0
        val broken = PlanEvents(PlanScreen.ORDER_EDITOR, arrayListOf()) { _, _ -> error("Offline") }
        broken.click(PlanAction.SAVE_ORDER) { calls++ }.invoke()
        assertEquals(1, calls)
    }

    @Test fun completedWritesReportOnlyTheOriginalActionAndScreen() {
        for (write in SavedPlan.entries) {
            PlanEvents.saved(write) { name, fields -> reports.add(name to fields) }
        }
        assertEquals(SavedPlan.entries.size, reports.size)
        assertTrue(reports.all { it.first.endsWith("_saved") && it.second.keys.all { key ->
            key in setOf("screen", "action", "placement")
        } })
        assertEquals(mapOf("screen" to "calendar", "action" to "confirm_date", "placement" to "checks"),
            reports.first { it.first == "loan_check_saved" }.second)
        assertEquals(setOf("archive", "restore_goal"), reports.filter { it.first == "goal_archive_saved" }
            .map { it.second["action"] }.toSet())
    }

    @Test fun successfulManagementHasOneSeparateResult() {
        val events = tracker(PlanScreen.PLUS_CANCEL, PlusPlace.SETTINGS)
        events.show()
        events.press(PlanAction.CONFIRM_STOP)
        events.result(PlanAction.CONFIRM_STOP)
        val first = mapOf("screen" to "plus_cancel", "placement" to "settings")
        val fields = first + ("action" to "confirm_stop")
        assertEquals(listOf(
            "screen_shown" to first, "action_pressed" to fields, "plus_management_completed" to fields,
        ), reports)
    }
}
