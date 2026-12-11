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

enum class ReminderKind { EXPENSE, INCOME, DEBT_REVIEW, GOAL }
enum class ReminderCadence { DAILY, WEEKLY, FORTNIGHTLY, MONTHLY }

data class ReminderTarget(val kind: ReminderKind, val goalId: Int = 0) {
    init { require(if (kind == ReminderKind.GOAL) goalId > 0 else goalId == 0) }
}

data class HabitRule(
    val target: ReminderTarget,
    val cadence: ReminderCadence,
    val dayOfPeriod: Int,
    val minute: Int,
    val enabledAt: Long,
    val fortnightAnchor: Long = 0,
) {
    init {
        require(minute in 0..1439)
        when (target.kind) {
            ReminderKind.EXPENSE, ReminderKind.INCOME -> require(cadence == ReminderCadence.DAILY)
            ReminderKind.DEBT_REVIEW -> require(cadence in setOf(ReminderCadence.WEEKLY, ReminderCadence.FORTNIGHTLY))
            ReminderKind.GOAL -> require(cadence in setOf(ReminderCadence.WEEKLY, ReminderCadence.MONTHLY))
        }
        require(dayOfPeriod in when (cadence) {
            ReminderCadence.DAILY -> 1..1
            ReminderCadence.WEEKLY, ReminderCadence.FORTNIGHTLY -> 1..7
            ReminderCadence.MONTHLY -> 1..31
        })
    }
}

data class ReminderFacts(
    val financeKinds: Set<ReminderKind> = emptySet(),
    val financeRecordedToday: Set<ReminderKind> = emptySet(),
    val hasOpenDebt: Boolean = false,
    val hasUndatedDebt: Boolean = false,
    val debtViewedDay: Long? = null,
    val dueDays: Set<Long> = emptySet(),
    val deliveredDueDays: Set<Long> = emptySet(),
    val openGoals: Map<Int, Long?> = emptyMap(), // Last actual positive top-up (not opening balance).
    val financeActionAt: Long? = null,
    val debtActionAt: Long? = null,
    val goalActionAt: Long? = null,
    val financeActionKind: ReminderKind? = null,
)

data class ReminderHistory(
    val visitDays: List<Long> = emptyList(),
    val pauseSent: Boolean = false,
    val lastExplicitDay: Long? = null,
    val notificationDays: Set<Long> = emptySet(),
) {
    fun visit(day: Long): ReminderHistory {
        // Keep recorded local days when travelling west; do not start a new pause by moving the clock back.
        if (visitDays.lastOrNull()?.let { day <= it } == true) return this
        return copy(visitDays = (visitDays + day).takeLast(9), pauseSent = false)
    }
}

data class HabitOccurrence(val target: ReminderTarget, val day: Long, val at: Long, val afterPause: Boolean = false)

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
    private val pauseEnabledAt: Long?,
    private val facts: ReminderFacts,
    private val history: ReminderHistory,
) {
    private val today = calendar.day(now)
    private val reason by lazy { pauseTarget() }
    private val pauseDay by lazy { firstPauseDay() }

    /** Re-run on alarm delivery; choose an explicit rule before considering a general reminder. */
    fun candidates(day: Long): List<HabitOccurrence> {
        if (day < today || day in facts.dueDays || day in history.notificationDays) return emptyList()
        val explicit = explicitOn(day)
        if (explicit.isNotEmpty()) return explicit
        val firstPauseDay = pauseDay ?: return emptyList()
        if (day < firstPauseDay || day + 1 in facts.dueDays || explicitOn(day + 1).isNotEmpty()) return emptyList()
        val at = calendar.at(day, 12 * 60)
        if (at <= requireNotNull(pauseEnabledAt) || calendar.day(at) != day) return emptyList()
        return listOf(HabitOccurrence(reason ?: return emptyList(), day, at, afterPause = true))
    }

    fun next(): HabitOccurrence? {
        val hasRecurrence = rules.any { rule -> when (rule.target.kind) {
            ReminderKind.EXPENSE, ReminderKind.INCOME -> true
            ReminderKind.DEBT_REVIEW -> facts.hasUndatedDebt
            ReminderKind.GOAL -> rule.target.goalId in facts.openGoals
        } }
        // Only existing occupied days can block another window of regular occurrences.
        val occupied = facts.dueDays + history.notificationDays
        val maxWindows = occupied.count { it >= today } + 1
        if (hasRecurrence) {
            val until = today + HORIZON * maxWindows
            nextIn(today, until)?.let { return it }
        }
        val start = maxOf(today, pauseDay ?: return null)
        // A due date blocks itself and the day before it for the general reminder.
        return nextIn(start, start + 2L * maxWindows + 1)
    }

    private fun nextIn(start: Long, end: Long): HabitOccurrence? {
        for (day in start..end) {
            candidates(day).firstOrNull { it.at > now }?.let { return it }
        }
        return null
    }

    private fun firstPauseDay(): Long? {
        if (pauseEnabledAt == null || history.pauseSent || reason == null) return null
        val last = history.visitDays.lastOrNull() ?: return null
        val earliest = last + UnusualPause.threshold(history.visitDays)
        // An explicit notification close to the threshold already covered this pause.
        if (history.lastExplicitDay?.let { it in earliest - 1..today } == true ||
            facts.deliveredDueDays.any { it in earliest - 1..today }) return null
        return maxOf(earliest, calendar.day(pauseEnabledAt))
    }

    private fun pauseTarget(): ReminderTarget? {
        val lastVisit = history.visitDays.lastOrNull() ?: return null
        val goal = facts.openGoals.entries.filter { it.value?.let { day -> day in (lastVisit - 90)..lastVisit } == true }
            .maxWithOrNull(compareBy({ it.value }, { it.key }))
        val finance = facts.financeActionKind?.takeIf { it in facts.financeKinds }
        return listOfNotNull(
            if (goal != null && facts.goalActionAt != null)
                facts.goalActionAt to ReminderTarget(ReminderKind.GOAL, goal.key) else null,
            if (facts.hasOpenDebt && facts.debtActionAt != null)
                facts.debtActionAt to ReminderTarget(ReminderKind.DEBT_REVIEW) else null,
            if (finance != null && facts.financeActionAt != null)
                facts.financeActionAt to ReminderTarget(finance) else null,
        ).filter { calendar.day(it.first) in (lastVisit - 90)..lastVisit }
            .maxByOrNull { it.first }?.second
    }

    private fun explicitOn(day: Long): List<HabitOccurrence> = rules.mapNotNull { rule ->
        val scheduled = when (rule.cadence) {
            ReminderCadence.DAILY -> true
            ReminderCadence.WEEKLY -> calendar.weekday(day) == rule.dayOfPeriod
            ReminderCadence.FORTNIGHTLY -> day >= rule.fortnightAnchor && (day - rule.fortnightAnchor) % 14 == 0L
            ReminderCadence.MONTHLY -> calendar.monthDay(day) == minOf(rule.dayOfPeriod, calendar.monthLength(day))
        }
        if (!scheduled) return@mapNotNull null
        val at = calendar.at(day, rule.minute)
        if (at <= rule.enabledAt || calendar.day(at) != day) return@mapNotNull null
        val target = rule.target
        val eligible = when (target.kind) {
            ReminderKind.EXPENSE, ReminderKind.INCOME -> day != today || target.kind !in facts.financeRecordedToday
            ReminderKind.DEBT_REVIEW -> facts.hasUndatedDebt && facts.debtViewedDay != day
            ReminderKind.GOAL -> {
                val periodStart = if (rule.cadence == ReminderCadence.MONTHLY) calendar.monthStart(day)
                    else day - calendar.weekday(day) + 1
                target.goalId in facts.openGoals && facts.openGoals[target.goalId]?.let { it in periodStart..day } != true
            }
        }
        if (eligible) HabitOccurrence(target, day, at) else null
    }.sortedWith(compareBy({ it.at }, { it.target.kind }, { it.target.goalId }))

    private companion object { const val HORIZON = 40L }
}
