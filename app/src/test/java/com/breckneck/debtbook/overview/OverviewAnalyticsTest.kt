package com.breckneck.debtbook.overview

import org.junit.Assert.assertEquals
import org.junit.Test

class OverviewAnalyticsTest {
    @Test fun tracksOneExposurePerPlacementAndAcceptedAttempts() {
        val calls = mutableListOf<Pair<String, Map<String,String>>>()
        val seen = arrayListOf<String>()
        fun tracker() = OverviewAnalytics(SurfaceName.OVERVIEW, seen, true) { event, args -> calls += event to args }
        val events = tracker()
        events.show()
        repeat(10) { tracker().visible(Action.OPEN_GOAL, Placement.URGENT_GOALS) }
        tracker().show()
        events.visible(Action.OPEN_GOAL, Placement.GOAL_CARD)
        repeat(2) { events.press(Action.OPEN_GOAL, Placement.GOAL_CARD) }
        val screen = mapOf("screen" to "overview")
        val row = screen + ("action" to "open_goal")
        val card = row + ("placement" to "goal_card")
        assertEquals(listOf("screen_shown" to screen, "action_shown" to (row + ("placement" to "urgent_goals")),
            "action_shown" to card, "action_pressed" to card, "action_pressed" to card), calls)
    }

    @Test fun handlesMissingAndBrokenSdk() {
        OverviewAnalytics(SurfaceName.OVERVIEW, enabled=false) { _, _ -> throw AssertionError() }.show()
        OverviewAnalytics(SurfaceName.OVERVIEW, enabled=true) { _, _ -> error("SDK") }.press(Action.RETRY)
    }
}
