package com.breckneck.debtbook.settings.features

import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.planning.PlanAction
import com.breckneck.debtbook.core.planning.PlanEvents
import com.breckneck.debtbook.core.planning.PlanScreen
import org.junit.Assert.*
import org.junit.Test

class FeatureComparisonTest {
    @Test fun summaryUsesOnlySourcedPaidFeaturesThatAftersumOffersForFree() {
        val highlights = comparisonRows(null)
        assertEquals(6, highlights.size)
        assertEquals(highlights.size, highlights.distinctBy { it.feature }.size)
        for (row in highlights) {
            assertTrue(row in comparisonRows(row.app))
            assertFalse(row.paidPlan.isNullOrBlank())
            assertEquals(R.string.features_free, row.feature.inAftersum)
        }
        for (app in ComparedApp.entries) {
            assertTrue(app.url.startsWith("https://"))
            val rows = comparisonRows(app)
            assertTrue(rows.isNotEmpty())
            assertEquals(rows.size, rows.distinctBy { it.feature }.size)
            assertTrue(rows.all { it.app == app })
        }
        val wally = comparisonRows(ComparedApp.WALLY)
        assertTrue(wally.all { it.paidPlan == null })
        assertEquals(R.string.features_missing, wally.single { it.feature == ComparedFeature.SYNC }.feature.inAftersum)
        assertEquals(R.string.features_once, wally.single { it.feature == ComparedFeature.AD_FREE }.feature.inAftersum)
    }

    @Test fun eachVisibleChoiceSourceAndExampleIsCountedOncePerVisit() {
        val apps = ComparedApp.entries
        val picker = listOf(PlanAction.COMPARE_ALL) + apps.map { it.choose }
        val guide = listOf(PlanAction.SHOW_EXAMPLES, PlanAction.SHOW_COMPARISON, PlanAction.PICK_APP,
            PlanAction.SHOW_SOURCES, PlanAction.HIDE_SOURCES) + apps.map { it.source } + AftersumTool.entries.map { it.example.preview }
        for ((screen, actions) in listOf(PlanScreen.AFTERSUM_FEATURES to guide, PlanScreen.FEATURE_APP_PICKER to picker)) {
            val reports = mutableListOf<Pair<String, Map<String, String>>>()
            val seen = arrayListOf<String>()
            fun tracker() = PlanEvents(screen, seen) { name, fields -> reports.add(name to fields) }
            val events = tracker()
            events.show()
            for (action in actions) {
                events.visible(action)
                events.click(action) {}()
                tracker().visible(action)
            }
            val base = mapOf("screen" to screen.name.lowercase())
            val expected = listOf("screen_shown" to base) + actions.flatMap { action ->
                val fields = base + ("action" to action.name.lowercase())
                listOf("action_shown" to fields, "action_pressed" to fields)
            }
            assertEquals(expected, reports)
        }
    }
}
