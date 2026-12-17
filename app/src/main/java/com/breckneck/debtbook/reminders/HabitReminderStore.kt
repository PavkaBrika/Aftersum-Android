package com.breckneck.debtbook.reminders

import android.content.Context
import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.reminders.HabitOccurrence
import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderHistory
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import java.util.UUID

internal enum class ReminderSection { FINANCE, DEBTS, GOALS }

internal data class ArmedReminder(val slot: HabitOccurrence, val zone: String, val token: String = UUID.randomUUID().toString())
internal data class Delivery(
    val slots: List<HabitOccurrence>,
    val token: String = UUID.randomUUID().toString(),
    val snooze: Long? = null,
    val alternate: Boolean? = null,
    val publishedDay: Long = slots.first().day,
) {
    val first get() = slots.first()
    val tag get() = "${HabitReminders.TAG}-$token"
}
internal data class DueReminderRow(val debtId: Int, val day: String, val person: String, val humanId: Int, val currency: String, val custom: Boolean, val minute: Int?)

internal data class HabitReminderState(
    val rules: List<HabitRule> = emptyList(),
    val history: ReminderHistory = ReminderHistory(),
    val financeOfferEntries: Int = 0,
    val actions: Map<ReminderSection, Long> = emptyMap(),
    val financeActions: Map<ReminderKind, Long> = emptyMap(),
    val financeKind: ReminderKind? = null,
    val financeOfferCardDismissed: Boolean = false,
    val visitsShown: Int = 0,
    val lastVisitShown: String? = null,
    val financeReminderConfigured: Boolean = false,
    val permissionRequested: Boolean = false,
    val armed: ArmedReminder? = null,
    val deliveries: List<Delivery> = emptyList(),
    val claims: Map<String, Long> = emptyMap(),
    val goalDue: Long? = null,
    val debtDue: Long? = null,
    val dueOff: Set<Int> = emptySet(),
    val dueAsked: Set<String> = emptySet(),
    val newGoals: Set<Int> = emptySet(),
    val debtMinute: Int = 540,
    val book: String = UUID.randomUUID().toString(),
    val lastCopyAlternates: Map<HabitReminderCopy, Boolean> = emptyMap(),
) {
    fun effective(row: DebtDomain, now: Long, scheduledToken: (Int) -> String?): DebtDomain {
        if (row.reminderDelivered && row.reminderToken?.startsWith("auto-") == true &&
            (debtDue == null || row.id in dueOff || debtMinute != row.reminderMinute)) {
            // Hide the inherited delivery from the scheduler without clearing its durable receipt.
            return row.copy(reminderMinute = null, reminderToken = null, reminderDelivered = false)
        }
        val enabled = debtDue ?: return row
        val due = row.dueDay ?: return row
        if (row.reminderToken != null || row.id in dueOff || row.repaymentOfId != null) return row
        val at = DebtReminderPolicy.trigger(due, debtMinute)
        val token = "auto-$book-${row.id}-$due-$debtMinute"
        // Only an alarm already scheduled for this book, debt, day and time may arrive late.
        if (at <= enabled || (at <= now && scheduledToken(row.id) != token)) return row
        return row.copy(reminderMinute = debtMinute, reminderToken = token)
    }

    val financeRule get() = rules.firstOrNull { it.target.kind.isFinance }
    fun goalRule(id: Int) = rules.firstOrNull { it.target == ReminderTarget(ReminderKind.GOAL, id) }
    fun showFinanceOfferCard(visit: String) = (visitsShown < 3 || lastVisitShown == visit) &&
        !financeOfferCardDismissed && !financeReminderConfigured && financeRule == null && financeOfferEntries >= 2

}

internal val Delivery.offersExpense get() = !first.afterPause && first.target.kind == ReminderKind.FINANCE
internal val ReminderKind.isFinance get() = this == ReminderKind.FINANCE || this == ReminderKind.EXPENSE || this == ReminderKind.INCOME

/** Installation-local; none of these preferences belong in a ledger backup. */
internal class HabitReminderStore(context: Context) {
    private val prefs = context.getSharedPreferences("habit_reminders", Context.MODE_PRIVATE)

    private fun slot(raw: String) = decode(raw) {
        HabitOccurrence(target(), next().toLong(), next().toLong(), next() == "1", next().toLong(),
            next().toLongOrNull(), next().toInt())
    }

    private fun encode(s: HabitOccurrence) = with(s) {
        encode(target, day, at, if (afterPause) 1 else 0, version, deadline, minute)
    }

    fun migrate(cancel: (String) -> Unit) {
        if (prefs.contains("v2")) return
        prefs.getString("armed", null)?.substringAfterLast('|')?.let(cancel)
    }

    fun load() = HabitReminderState(
        rules = prefs.getStringSet("rules", null).orEmpty().mapNotNull { raw ->
            decode(raw) {
                val target = target()
                val cadence = ReminderCadence.valueOf(next())
                val first = next().toInt()
                val minute = next().toInt()
                val enabledAt = next().toLong()
                // The pre-v2 trailing field was not a selection. V2 stored a single day for goals.
                val v2 = prefs.contains("v2")
                val weekdays = if (v2) next().toInt() else 127
                val mask = when {
                    cadence == ReminderCadence.DAILY -> weekdays
                    v2 && hasNext() -> next().toInt()
                    else -> {
                        require(first in 1..31)
                        1 shl (first - 1)
                    }
                }
                HabitRule(target, cadence, mask, minute, enabledAt)
            }
        }.map { rule ->
            if (rule.target.kind.isFinance) rule.copy(target = ReminderTarget(ReminderKind.FINANCE)) else rule
        }.distinctBy { it.target }.sortedWith(compareBy({ it.target.kind }, { it.target.goalId })),
        history = ReminderHistory(
            visitDays = days("visits").sorted(),
            firstPause = long("firstPause"),
            pauseSent = prefs.getBoolean("pauseSent", false),
            lastExplicitDay = long("lastExplicitDay"),
            notificationDays = days("sentDays"),
        ),
        // Earlier installs kept only distinct saving dates, one guaranteed manual entry per date.
        financeOfferEntries = prefs.getInt("financeOfferEntries", days("financeDays").size).coerceIn(0, 2),
        actions = ReminderSection.entries.mapNotNull { section -> long("action_$section")?.let { section to it } }.toMap(),
        financeActions = ReminderKind.entries.filter { it.isFinance }.mapNotNull { kind ->
            long("finance_$kind")?.let { kind to it }
        }.toMap(),
        financeKind = prefs.getString("financeKind", null)?.let { decode(it) { ReminderKind.valueOf(next()) } },
        financeOfferCardDismissed = prefs.getBoolean("seen_FINANCE", false),
        visitsShown = prefs.getInt("visitsShown", 0),
        lastVisitShown = prefs.getString("lastVisitShown", null),
        financeReminderConfigured = prefs.getBoolean("configured_FINANCE", false),
        permissionRequested = prefs.getBoolean("permissionRequested", false),
        book = prefs.getString("book", null) ?: UUID.randomUUID().toString(),
        dueOff = days("dueOff").map { it.toInt() }.toSet(),
        dueAsked = prefs.getStringSet("dueAsked", null).orEmpty(),
        newGoals = days("newGoals").map { it.toInt() }.toSet(),
        goalDue = long("goalDue"), debtDue = long("debtDue"), debtMinute = prefs.getInt("debtMinute", 540),
        armed = prefs.getString("v2Alarm", null)?.split(';')?.let { fields ->
            if (fields.size == 3) slot(fields[2])?.let { ArmedReminder(it, fields[0], fields[1]) } else null
        },
        claims = prefs.getStringSet("claims", null).orEmpty().mapNotNull {
            it.substringBefore(';').toLongOrNull()?.let { day -> it.substringAfter(';') to day }
        }.toMap(),
        deliveries = prefs.getStringSet("deliveries", null).orEmpty().mapNotNull {
            val fields = it.split(';')
            val slots = fields.drop(3).mapNotNull(::slot)
            if (slots.isEmpty()) null else Delivery(slots, fields[0], fields[1].toLongOrNull(), fields[2].substringBefore(',').toBooleanStrictOrNull(),
                fields[2].substringAfter(',').toLongOrNull() ?: slots.first().day)
        },
        lastCopyAlternates = HabitReminderCopy.entries.filter { it.hasAlternate && prefs.contains(it.copyKey) }
            .associateWith { prefs.getBoolean(it.copyKey, false) },
    ).let { if (it.financeRule != null) it.copy(financeReminderConfigured = true) else it }

    fun save(state: HabitReminderState): Boolean = prefs.edit().apply {
        putStringSet("rules", state.rules.map { rule ->
            with(rule) {
                if (cadence == ReminderCadence.DAILY) encode(target, cadence, 1, minute, enabledAt, dayMask)
                else encode(target, cadence, selectedDays.first(), minute, enabledAt, 127, dayMask)
            }
        }.toSet())
        putDays("visits", state.history.visitDays)
        nullableLong("firstPause", state.history.firstPause)
        ReminderKind.entries.filter { it.isFinance }.forEach { nullableLong("finance_$it", state.financeActions[it]) }
        putBoolean("pauseSent", state.history.pauseSent)
        nullableLong("lastExplicitDay", state.history.lastExplicitDay)
        putDays("sentDays", state.history.notificationDays)
        putInt("financeOfferEntries", state.financeOfferEntries)
        remove("financeDays")
        ReminderSection.entries.forEach { nullableLong("action_$it", state.actions[it]) }
        putString("financeKind", state.financeKind?.name)
        putBoolean("seen_FINANCE", state.financeOfferCardDismissed)
        putInt("visitsShown", state.visitsShown)
        putString("lastVisitShown", state.lastVisitShown)
        remove("lastFinanceOfferDay")
        putBoolean("configured_FINANCE", state.financeReminderConfigured)
        remove("presented_FINANCE")
        putBoolean("permissionRequested", state.permissionRequested)
        putBoolean("v2", true)
        putString("book", state.book)
        remove("armed")
        remove("posted")
        nullableLong("goalDue", state.goalDue)
        nullableLong("debtDue", state.debtDue)
        putStringSet("dueAsked", state.dueAsked)
        putStringSet("dueOff", state.dueOff.map(Int::toString).toSet())
        putStringSet("newGoals", state.newGoals.map(Int::toString).toSet())
        putInt("debtMinute", state.debtMinute)
        putString("v2Alarm", state.armed?.let { "${it.zone};${it.token};${encode(it.slot)}" })
        putStringSet("claims", state.claims.map { "${it.value};${it.key}" }.toSet())
        putStringSet("deliveries", state.deliveries.map { line ->
            listOf(line.token, line.snooze, "${line.alternate},${line.publishedDay}", line.slots.joinToString(";") { encode(it) }).joinToString(";")
        }.toSet())
        state.lastCopyAlternates.forEach { (copy, alternate) -> putBoolean(copy.copyKey, alternate) }
    }.commit()

    private val HabitReminderCopy.copyKey get() = "copyAlternate_$name"

    private fun long(key: String) = prefs.getLong(key, Long.MIN_VALUE).takeUnless { it == Long.MIN_VALUE }
    private fun days(key: String) = prefs.getStringSet(key, null).orEmpty().mapNotNull(String::toLongOrNull).toSet()
    private fun android.content.SharedPreferences.Editor.nullableLong(key: String, value: Long?) {
        if (value == null) remove(key) else putLong(key, value)
    }
    private fun android.content.SharedPreferences.Editor.putDays(key: String, days: Iterable<Long>) =
        putStringSet(key, days.map(Long::toString).toSet())

    private fun encode(target: ReminderTarget, vararg rest: Any?) = listOf(target.kind, target.goalId)
        .plus(rest.asList()).joinToString("|")
    private fun Iterator<String>.target() = ReminderTarget(ReminderKind.valueOf(next()), next().toInt())
    private fun <T> decode(raw: String?, read: Iterator<String>.() -> T): T? =
        raw?.let { runCatching { it.split('|').iterator().read() }.getOrNull() }
}
