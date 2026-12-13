package com.breckneck.debtbook.reminders

import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderAnalyticsTest {
    @Test fun onlyFirstRelatedSaveIsReportedAndNoIdentifiersLeaveTheDevice() {
        val events = mutableListOf<String>()
        val analytics = ReminderAnalytics { name, params ->
            assertEquals(mapOf("scenario" to "group", "source" to "notification", "section" to "goals"), params)
            events.add(name)
        }
        analytics.opened(Scenario.GROUP, ReminderSection.GOALS, setOf(71, 72))
        analytics.saved(ReminderSection.DEBTS, 71)
        analytics.saved(ReminderSection.GOALS, 70)
        analytics.saved(ReminderSection.GOALS, 72)
        analytics.saved(ReminderSection.GOALS, 71)
        analytics.opened(Scenario.GROUP, ReminderSection.GOALS, setOf(71))
        analytics.end()
        analytics.saved(ReminderSection.GOALS, 71)
        assertEquals(listOf("reminder_open", "reminder_action", "reminder_open"), events)
    }

    @Test fun skippingDecliningEditingAndRepeatedRemovalDoNotChangeOptInCounts() {
        for (scenario in listOf(Scenario.DEBT_DUE, Scenario.GOAL_DUE, Scenario.FINANCE, Scenario.TOP_UP)) {
            val events = mutableListOf<String>()
            val analytics = ReminderAnalytics { name, params ->
                assertEquals(scenario.name.lowercase(), params["scenario"])
                events.add("$name/${params["source"]}")
            }
            analytics.ruleChanged(scenario, Origin.FORM, wasEnabled = false, enabled = false)
            analytics.ruleChanged(scenario, Origin.FORM, wasEnabled = false, enabled = true)
            analytics.ruleChanged(scenario, Origin.SETTINGS, wasEnabled = true, enabled = true)
            analytics.ruleChanged(scenario, Origin.SETTINGS, wasEnabled = true, enabled = false)
            analytics.ruleChanged(scenario, Origin.SETTINGS, wasEnabled = false, enabled = false)
            assertEquals(listOf("reminder_enable/form", "reminder_disable/settings"), events)
        }
    }

    @Test fun reportingFailureIsOptional() {
        ReminderAnalytics { _, _ -> error("offline") }.event(ReminderEvent.PUBLISHED, Scenario.FINANCE)
    }
}
