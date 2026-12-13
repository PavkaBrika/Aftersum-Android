package com.breckneck.deptbook.domain.reminders

import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.LedgerDate
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Calendar arithmetic, not elapsed 24-hour timers. Days are ISO dates represented as UTC epoch days. */
class ReminderCalendar(val zone: TimeZone) {
    fun day(instant: Long) = day(DebtReminderPolicy.today(instant, zone))
    fun day(iso: String) = TimeUnit.MILLISECONDS.toDays(LedgerDate.pickerMillis(iso))
    fun iso(day: Long) = LedgerDate.dayFromPickerMillis(TimeUnit.DAYS.toMillis(day))
    fun at(day: Long, minute: Int) = DebtReminderPolicy.trigger(iso(day), minute, zone)
    fun weekday(day: Long): Int = ((day % 7).toInt() + 10) % 7 + 1 // Monday = 1
    fun monthStart(day: Long): Long = day - field(day, Calendar.DAY_OF_MONTH) + 1
    fun monthDay(day: Long): Int = field(day, Calendar.DAY_OF_MONTH)
    fun monthLength(day: Long): Int = utcDay(day).getActualMaximum(Calendar.DAY_OF_MONTH)
    private fun field(day: Long, field: Int) = utcDay(day).get(field)
    private fun utcDay(day: Long) = Calendar.getInstance(UTC, Locale.ROOT).apply {
        timeInMillis = TimeUnit.DAYS.toMillis(day)
    }

    private companion object { val UTC: TimeZone = TimeZone.getTimeZone("UTC") }
}

enum class ReminderKind { FINANCE, EXPENSE, INCOME, DEBT_REVIEW, GOAL }
enum class ReminderCadence { DAILY, WEEKLY, MONTHLY }

data class ReminderTarget(val kind: ReminderKind, val goalId: Int = 0) {
    init { require(if (kind == ReminderKind.GOAL) goalId > 0 else goalId == 0) }
}

data class HabitRule(
    val target: ReminderTarget,
    val cadence: ReminderCadence,
    /** Bit zero is Monday for weekly schedules and the first of the month for monthly ones. */
    val dayMask: Int,
    val minute: Int,
    val enabledAt: Long,
) {
    init {
        require(target.kind != ReminderKind.DEBT_REVIEW) { "Debt review is only a reason for a pause reminder" }
        require(dayMask > 0 && (cadence == ReminderCadence.MONTHLY || dayMask <= 127))
        require(minute in 0..1439)
        when (target.kind) {
            ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> require(cadence == ReminderCadence.DAILY)
            ReminderKind.DEBT_REVIEW -> Unit // Rejected above.
            ReminderKind.GOAL -> require(cadence in setOf(ReminderCadence.WEEKLY, ReminderCadence.MONTHLY))
        }
    }

    val selectedDays = (1..31).filter { dayMask and (1 shl (it - 1)) != 0 }
}

data class ReminderFacts(
    val deadlines: Map<Int, Long> = emptyMap(),
    val deadlineEnabledAt: Long? = null,
    val financeActions: Map<ReminderKind, Long> = emptyMap(),
    val financeKinds: Set<ReminderKind> = emptySet(),
    val financeRecordedToday: Set<ReminderKind> = emptySet(),
    val hasOpenDebt: Boolean = false,
    val dueDays: Set<Long> = emptySet(),
    val deliveredDueDays: Set<Long> = emptySet(),
    val topUpInstants: Map<Int, Long> = emptyMap(),
    val openGoals: Map<Int, Long?> = emptyMap(), // Last actual positive top-up (not opening balance).
    val financeActionAt: Long? = null,
    val debtActionAt: Long? = null,
    val goalActionAt: Long? = null,
    val financeActionKind: ReminderKind? = null,
)

data class ReminderHistory(
    val visitDays: List<Long> = emptyList(),
    val firstPause: Long? = null,
    val pauseSent: Boolean = false,
    val lastExplicitDay: Long? = null,
    val notificationDays: Set<Long> = emptySet(),
) {
    fun visit(day: Long): ReminderHistory {
        // Keep recorded local days when travelling west; do not start a new pause by moving the clock back.
        if (visitDays.lastOrNull()?.let { day <= it } == true) return this
        return copy(visitDays = (visitDays + day).takeLast(9), pauseSent = false, firstPause = null)
    }
}

data class HabitOccurrence(val target: ReminderTarget, val day: Long, val at: Long, val afterPause: Boolean = false,
    val version: Long = 0, val deadline: Long? = null, val minute: Int = 0,
) {
    // Use wall time in the key so changing time zone cannot replay a claimed minute.
    val key get() = "$target/$day/$minute/$version/$deadline/$afterPause"
}

fun List<HabitOccurrence>.batches() = groupBy {
    if (!it.afterPause && it.target.kind == ReminderKind.GOAL) "${it.day}/${it.minute}" else it.key
}.values.toList()

/** Only completed intervals between distinct visit days count. Round a half day up. */
object UnusualPause {
    fun threshold(visitDays: List<Long>): Long {
        val gaps = visitDays.distinct().sorted().zipWithNext { a, b -> b - a }.takeLast(8).sorted()
        if (gaps.size < 3) return 7
        val median = (gaps[(gaps.size - 1) / 2] + gaps[gaps.size / 2] + 1) / 2
        return maxOf(7, median + 1)
    }
}

class HabitReminderPolicy(
    private val calendar: ReminderCalendar,
    private val now: Long,
    private val rules: Collection<HabitRule>,
    private val facts: ReminderFacts,
    private val history: ReminderHistory,
) {
    private val today = calendar.day(now)
    private val reason by lazy { pauseTarget() }
    private val pauseDay by lazy { firstPauseDay() }

    /** Re-run on alarm delivery; choose an explicit rule before considering a general reminder. */
    fun candidates(day: Long): List<HabitOccurrence> {
        if (day < today) return emptyList()
        val explicit = explicitOn(day)
        if (explicit.isNotEmpty()) return explicit
        if (day in facts.dueDays || day in history.notificationDays) return emptyList()
        val firstPauseDay = pauseDay ?: return emptyList()
        if (day != firstPauseDay || day + 1 in facts.dueDays || explicitOn(day + 1).isNotEmpty()) return emptyList()
        val at = calendar.at(day, 12 * 60)
        if (calendar.day(at) != day) return emptyList()
        return listOf(HabitOccurrence(reason ?: return emptyList(), day, at, afterPause = true))
    }

    fun next(): HabitOccurrence? {
        val hasRecurrence = rules.any { rule -> when (rule.target.kind) {
            ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> true
            ReminderKind.DEBT_REVIEW -> false
            ReminderKind.GOAL -> rule.target.goalId in facts.openGoals
        } }
        if (hasRecurrence) {
            val until = today + HORIZON
            nextIn(today, until)?.let { return it }
        }
        val deadline = facts.deadlines.values.flatMap { listOf(it - 7, it) }
            .filter { it >= today }.distinct().sorted()
            .firstNotNullOfOrNull { d -> explicitOn(d).firstOrNull { it.at > now } }
        val pause = pauseDay?.takeIf { it >= today }?.let { day ->
            candidates(day).firstOrNull { it.afterPause && it.at > now }
        }
        return listOfNotNull(deadline, pause).minByOrNull { it.at }
    }

    private fun nextIn(start: Long, end: Long): HabitOccurrence? {
        for (day in start..end) {
            candidates(day).firstOrNull { it.at > now }?.let { return it }
        }
        return null
    }

    private fun firstPauseDay(): Long? {
        if (reason == null || history.pauseSent) return null
        history.firstPause?.let { return it + 3 }
        val last = history.visitDays.lastOrNull() ?: return null
        val earliest = last + UnusualPause.threshold(history.visitDays)
        // An explicit notification close to the threshold already covered this pause.
        if (history.lastExplicitDay?.let { it in earliest - 1..today } == true ||
            facts.deliveredDueDays.any { it in earliest - 1..today }) return null
        return earliest
    }

    private fun pauseTarget(): ReminderTarget? {
        val lastVisit = history.visitDays.lastOrNull() ?: return null
        val goal = facts.openGoals.entries.filter { it.value?.let { day -> day in (lastVisit - 90)..lastVisit } == true }
            .maxWithOrNull(compareBy({ it.value }, { facts.topUpInstants[it.key] }, { it.key }))
        val goalTime = goal?.let { facts.topUpInstants[it.key] ?: facts.goalActionAt }
        val finance = facts.financeActionKind?.takeIf { it in facts.financeKinds }
        val byDirection = facts.financeActions.filterKeys { it in facts.financeKinds }
            .map { (kind, instant) -> instant to ReminderTarget(kind) }
        return (byDirection + listOfNotNull(
            if (goal != null && goalTime != null)
                goalTime to ReminderTarget(ReminderKind.GOAL, goal.key) else null,
            if (facts.hasOpenDebt && facts.debtActionAt != null)
                facts.debtActionAt to ReminderTarget(ReminderKind.DEBT_REVIEW) else null,
            if (finance != null && facts.financeActionAt != null)
                facts.financeActionAt to ReminderTarget(finance) else null,
        )).filter { calendar.day(it.first) in (lastVisit - 90)..lastVisit }
            .maxByOrNull { it.first }?.second
    }

    fun explicitOn(day: Long): List<HabitOccurrence> = (deadlinesOn(day) + rules.mapNotNull { rule ->
        val monthly = rule.cadence == ReminderCadence.MONTHLY
        val index = if (monthly) calendar.monthDay(day) else calendar.weekday(day)
        val scheduled = index in rule.selectedDays ||
            (monthly && rule.selectedDays.last() > index && index == calendar.monthLength(day))
        if (!scheduled) return@mapNotNull null
        val at = calendar.at(day, rule.minute)
        if (at <= rule.enabledAt || calendar.day(at) != day) return@mapNotNull null
        val target = rule.target
        val eligible = when (target.kind) {
            ReminderKind.FINANCE, ReminderKind.EXPENSE, ReminderKind.INCOME -> true
            ReminderKind.DEBT_REVIEW -> false
            ReminderKind.GOAL -> {
                // A top-up covers this slot only. A single selection keeps the whole calendar period.
                val previous = rule.selectedDays.lastOrNull { it < index } ?: 0
                val periodStart = day - index + 1 + previous
                // A snooze may still be pending after midnight in the same calendar period.
                val periodEnd = if (rule.selectedDays.size == 1 && day < today) {
                    val length = if (monthly) calendar.monthLength(day) else 7
                    minOf(today, periodStart + length - 1)
                } else day
                target.goalId in facts.openGoals && facts.openGoals[target.goalId]?.let { it in periodStart..periodEnd } != true
            }
        }
        if (eligible) HabitOccurrence(target, day, at, version = rule.enabledAt, minute = rule.minute) else null
    }).sortedWith(compareBy({ it.at }, { it.target.kind }, { it.target.goalId }))

    private fun deadlinesOn(day: Long): List<HabitOccurrence> {
        val enabled = facts.deadlineEnabledAt ?: return emptyList()
        val at = calendar.at(day, 540)
        if (at <= enabled || calendar.day(at) != day) return emptyList()
        return facts.deadlines.mapNotNull { (id, due) ->
            if (day != due && day != due - 7) null else
                HabitOccurrence(ReminderTarget(ReminderKind.GOAL, id), day, at,
                    version = enabled, deadline = due, minute = 540)
        }
    }

    private companion object { const val HORIZON = 63L }
}
