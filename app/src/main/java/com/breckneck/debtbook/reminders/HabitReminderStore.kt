package com.breckneck.debtbook.reminders

import android.content.Context
import com.breckneck.deptbook.domain.reminders.HabitOccurrence
import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderHistory
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import java.util.UUID

internal enum class ReminderSection { FINANCE, DEBTS, GOALS }
internal enum class ReminderOffer { FINANCE, PAUSE }

internal data class ArmedReminder(val slot: HabitOccurrence, val zone: String, val token: String = UUID.randomUUID().toString())
internal data class PostedReminder(val target: ReminderTarget, val afterPause: Boolean)
internal data class DueReminderRow(val debtId: Int, val day: String, val person: String, val humanId: Int, val currency: String)

internal data class HabitReminderState(
    val rules: List<HabitRule> = emptyList(),
    val pauseEnabledAt: Long? = null,
    val history: ReminderHistory = ReminderHistory(),
    val usefulDays: Set<Long> = emptySet(),
    val financeDays: Set<Long> = emptySet(),
    val actions: Map<ReminderSection, Long> = emptyMap(),
    val financeKind: ReminderKind? = null,
    val debtViewedDay: Long? = null,
    val seenOffers: Set<ReminderOffer> = emptySet(),
    val permissionRequested: Boolean = false,
    val armed: ArmedReminder? = null,
    val posted: PostedReminder? = null,
) {
    val financeRule get() = rules.firstOrNull { it.target.kind.isFinance }
    val debtRule get() = rules.firstOrNull { it.target.kind == ReminderKind.DEBT_REVIEW }
    fun goalRule(id: Int) = rules.firstOrNull { it.target == ReminderTarget(ReminderKind.GOAL, id) }
    fun shouldOffer(offer: ReminderOffer) = offer !in seenOffers && when (offer) {
        ReminderOffer.FINANCE -> financeRule == null && financeDays.size >= 2
        ReminderOffer.PAUSE -> pauseEnabledAt == null && usefulDays.size >= 2
    }
}

internal val ReminderKind.isFinance get() = this == ReminderKind.EXPENSE || this == ReminderKind.INCOME

/** Installation-local; none of these preferences belong in a ledger backup. */
internal class HabitReminderStore(context: Context) {
    private val prefs = context.getSharedPreferences("habit_reminders", Context.MODE_PRIVATE)

    fun load() = HabitReminderState(
        rules = prefs.getStringSet("rules", null).orEmpty().mapNotNull { raw ->
            decode(raw) { HabitRule(target(), ReminderCadence.valueOf(next()), next().toInt(), next().toInt(), next().toLong(), next().toLong()) }
        }.sortedWith(compareBy({ it.target.kind }, { it.target.goalId })),
        pauseEnabledAt = long("pauseEnabledAt"),
        history = ReminderHistory(
            visitDays = days("visits").sorted(),
            pauseSent = prefs.getBoolean("pauseSent", false),
            lastExplicitDay = long("lastExplicitDay"),
            notificationDays = days("sentDays"),
        ),
        usefulDays = days("usefulDays"),
        financeDays = days("financeDays"),
        actions = ReminderSection.entries.mapNotNull { section -> long("action_$section")?.let { section to it } }.toMap(),
        financeKind = prefs.getString("financeKind", null)?.let { decode(it) { ReminderKind.valueOf(next()) } },
        debtViewedDay = long("debtViewedDay"),
        seenOffers = ReminderOffer.entries.filter { prefs.getBoolean("seen_$it", false) }.toSet(),
        permissionRequested = prefs.getBoolean("permissionRequested", false),
        armed = decode(prefs.getString("armed", null)) {
            val slot = HabitOccurrence(target(), next().toLong(), next().toLong(), next() == "1")
            ArmedReminder(slot, next(), next())
        },
        posted = decode(prefs.getString("posted", null)) { PostedReminder(target(), next() == "1") },
    )

    fun save(state: HabitReminderState): Boolean = prefs.edit().apply {
        putStringSet("rules", state.rules.map { rule ->
            with(rule) { encode(target, cadence, dayOfPeriod, minute, enabledAt, fortnightAnchor) }
        }.toSet())
        nullableLong("pauseEnabledAt", state.pauseEnabledAt)
        putDays("visits", state.history.visitDays)
        putBoolean("pauseSent", state.history.pauseSent)
        nullableLong("lastExplicitDay", state.history.lastExplicitDay)
        putDays("sentDays", state.history.notificationDays)
        putDays("usefulDays", state.usefulDays)
        putDays("financeDays", state.financeDays)
        ReminderSection.entries.forEach { nullableLong("action_$it", state.actions[it]) }
        putString("financeKind", state.financeKind?.name)
        nullableLong("debtViewedDay", state.debtViewedDay)
        ReminderOffer.entries.forEach { putBoolean("seen_$it", it in state.seenOffers) }
        putBoolean("permissionRequested", state.permissionRequested)
        putString("armed", state.armed?.let { (slot, zone, token) ->
            encode(slot.target, slot.day, slot.at, if (slot.afterPause) 1 else 0, zone, token)
        })
        putString("posted", state.posted?.let { encode(it.target, if (it.afterPause) 1 else 0) })
    }.commit()

    private fun long(key: String) = prefs.getLong(key, Long.MIN_VALUE).takeUnless { it == Long.MIN_VALUE }
    private fun days(key: String) = prefs.getStringSet(key, null).orEmpty().mapNotNull(String::toLongOrNull).toSet()
    private fun android.content.SharedPreferences.Editor.nullableLong(key: String, value: Long?) {
        if (value == null) remove(key) else putLong(key, value)
    }
    private fun android.content.SharedPreferences.Editor.putDays(key: String, days: Iterable<Long>) =
        putStringSet(key, days.map(Long::toString).toSet())

    private fun encode(target: ReminderTarget, vararg rest: Any) = listOf(target.kind, target.goalId)
        .plus(rest.asList()).joinToString("|")
    private fun Iterator<String>.target() = ReminderTarget(ReminderKind.valueOf(next()), next().toInt())
    private fun <T> decode(raw: String?, read: Iterator<String>.() -> T): T? =
        raw?.let { runCatching { it.split('|').iterator().read() }.getOrNull() }
}
