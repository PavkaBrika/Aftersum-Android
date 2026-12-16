package com.breckneck.debtbook.reminders

import com.breckneck.debtbook.BuildConfig
import com.breckneck.deptbook.domain.reminders.ReminderKind
import io.appmetrica.analytics.AppMetrica

internal enum class ReminderEvent { SHOWN, CLOSED, CONFIGURE, ENABLE, DISABLE, PERMISSION, PUBLISHED, OPEN, SNOOZE, ACTION }
internal enum class Scenario { FINANCE, TOP_UP, GOAL_DUE, DEBT_DUE, GROUP, PAUSE, SYSTEM }
internal enum class Origin { CARD, FORM, SETTINGS, NOTIFICATION, ANDROID }
internal enum class ReminderEntry { SUMMARY, EXPENSE }
internal enum class Outcome { GRANTED, DENIED }

internal val Delivery.scenario get() = when {
    first.afterPause -> Scenario.PAUSE
    slots.distinctBy { it.target }.size > 1 -> Scenario.GROUP
    slots.any { it.deadline != null } -> Scenario.GOAL_DUE
    first.target.kind.isFinance -> Scenario.FINANCE
    else -> Scenario.TOP_UP
}

internal val ReminderKind.section get() = when (this) {
    ReminderKind.GOAL -> ReminderSection.GOALS
    ReminderKind.DEBT_REVIEW -> ReminderSection.DEBTS
    else -> ReminderSection.FINANCE
}

internal class ReminderAnalytics(private val send: (String, Map<String, String>) -> Unit) {
    private data class Open(val scenario: Scenario, val section: ReminderSection, val ids: Set<Int>, val entry: ReminderEntry?)
    private var open: Open? = null

    fun ruleChanged(scenario: Scenario, source: Origin, wasEnabled: Boolean, enabled: Boolean) {
        if (wasEnabled == enabled) return
        event(if (enabled) ReminderEvent.ENABLE else ReminderEvent.DISABLE, scenario, source)
    }

    fun event(event: ReminderEvent, scenario: Scenario, source: Origin = Origin.NOTIFICATION,
              section: ReminderSection? = null, alternate: Boolean? = null,
              repeat: Boolean? = null, outcome: Outcome? = null,
              offersExpense: Boolean = false, entry: ReminderEntry? = null) {
        val params = buildMap {
            put("scenario", scenario.name.lowercase())
            put("source", source.name.lowercase())
            section?.let { put("section", it.name.lowercase()) }
            alternate?.let { put("variant", if (it) "b" else "a") }
            repeat?.let { put("attempt", if (it) "2" else "1") }
            if (offersExpense) put("expense_available", "yes")
            entry?.let { put("entry", it.name.lowercase()) }
            outcome?.let { put("result", it.name.lowercase()) }
        }
        try { send("reminder_" + event.name.lowercase(), params) } catch (_: Exception) { /* optional */ }
    }

    @Synchronized fun opened(scenario: Scenario, section: ReminderSection, ids: Set<Int>, entry: ReminderEntry? = null) {
        open = Open(scenario, section, ids, entry)
        event(ReminderEvent.OPEN, scenario, section = section, entry = entry)
    }

    @Synchronized fun saved(section: ReminderSection, id: Int? = null, reminderExpense: Boolean = false) {
        val match = open ?: return
        if (match.section != section || (match.ids.isNotEmpty() && id !in match.ids)) return
        if (match.entry == ReminderEntry.EXPENSE && !reminderExpense) return
        open = null
        event(ReminderEvent.ACTION, match.scenario, section = section, entry = match.entry)
    }

    @Synchronized fun end() { open = null }
}

internal val reminderAnalytics = ReminderAnalytics { name, params ->
    if (BuildConfig.APPMETRICA_API_KEY.isNotEmpty()) AppMetrica.reportEvent(name, params)
}
