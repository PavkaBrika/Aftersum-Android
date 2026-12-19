package com.breckneck.debtbook.reminders

import com.breckneck.deptbook.domain.model.DebtDomain
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.reminders.*
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.GoalData
import entity.Human

/** Only touched on the scheduler under datasetLock. Delivery always bypasses caches. */
internal class ReminderBook(
    private val db: AppDataBase,
    private val scheduledToken: (Int) -> String? = { null },
) {
    private var cachedPeople: Map<Int, Human>? = null
    private var cachedOpen: List<DebtDomain>? = null
    private var cachedGoals: List<GoalData>? = null
    private var cachedDeposits: Map<Int, Long>? = null

    fun invalidate(tables: Set<String>? = null) {
        if (tables == null || tables.any { it.equals("Debt", true) || it.equals("Human", true) }) {
            cachedPeople = null
            cachedOpen = null
        }
        if (tables == null || tables.any { it.startsWith("Goal", true) }) {
            cachedGoals = null
            cachedDeposits = null
        }
    }

    internal data class Snapshot(val facts: ReminderFacts, val names: Map<Int, String>, val dues: List<DueReminderRow>)

    fun snapshot(state: HabitReminderState, cal: ReminderCalendar, now: Long, dueAllowed: Boolean): Snapshot {
        val dao = db.appDao()
        val today = cal.day(now)
        val iso = cal.iso(today)
        val people = cachedPeople ?: dao.getAllHuman().associateBy { it.id }.also { cachedPeople = it }
        val open = cachedOpen ?: dao.getAllDebts().groupBy { it.idHuman }.filterKeys { it in people }.values.flatMap { rows ->
            PersonDebtHistory.from(rows.map { it.toDomain() }).openLoans.map { it.original }
        }.also { cachedOpen = it }
        val effective = open.map { state.effective(it, now, scheduledToken) }
        val due = effective.filter { it.reminderToken != null && it.dueDay != null }
        val goals = cachedGoals ?: dao.getAllGoals().filter { it.archivedDay == null && it.savedSum < it.sum }.also { cachedGoals = it }
        val deposits = cachedDeposits ?: dao.reminderLatestTopUps(now).associate { it.goalId to it.date }.also { cachedDeposits = it }
        return Snapshot(
            ReminderFacts(
                deadlineEnabledAt = state.goalDue,
                deadlines = goals.mapNotNull { goal ->
                    (goal.goalDay ?: goal.goalDate?.let(LedgerDate::fromDate)?.let(LedgerDate::canonical))
                        ?.let { goal.id to cal.day(it) }
                }.toMap(),
                financeKinds = if (state.financeKind != null) dao.reminderFinanceKinds()
                    .map { ReminderKind.valueOf(it.name) }.toSet() else emptySet(),
                financeRecordedToday = if (state.financeRule != null)
                    dao.reminderFinanceKindsOn(iso, cal.at(today, 0), cal.at(today + 1, 0))
                        .map { ReminderKind.valueOf(it.name) }.toSet() else emptySet(),
                hasOpenDebt = open.isNotEmpty() || people.values.any { it.sumDebt.signum() != 0 },
                dueDays = due.filter { dueAllowed || it.reminderDelivered }.mapTo(mutableSetOf()) { cal.day(it.dueDay!!) },
                deliveredDueDays = due.filter { it.reminderDelivered }.mapTo(mutableSetOf()) { cal.day(it.dueDay!!) },
                topUpInstants = deposits,
                openGoals = goals.associate { it.id to deposits[it.id]?.let(cal::day) },
                financeActionAt = state.actions[ReminderSection.FINANCE],
                debtActionAt = state.actions[ReminderSection.DEBTS], goalActionAt = state.actions[ReminderSection.GOALS],
                financeActions = state.financeActions,
                financeActionKind = state.financeKind,
            ),
            goals.associate { it.id to it.name },
            effective.filter { !it.reminderDelivered && it.dueDay != null && it.dueDay!! >= iso && (it.reminderToken != null || it.id in state.dueOff) }.map {
                val person = people.getValue(it.idHuman)
                DueReminderRow(it.id, it.dueDay!!, person.name, person.id, person.currency,
                    it.reminderToken?.startsWith("auto-") == false, it.reminderMinute)
            }.sortedWith(compareBy({ it.day }, { it.debtId })),
        )
    }

}
