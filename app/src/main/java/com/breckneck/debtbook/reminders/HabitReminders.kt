package com.breckneck.debtbook.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.room.InvalidationTracker
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.debt.reminders.ReminderEntryActivity
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.reminders.HabitOccurrence
import com.breckneck.deptbook.domain.reminders.HabitReminderPolicy
import com.breckneck.deptbook.domain.reminders.HabitRule
import com.breckneck.deptbook.domain.reminders.ReminderCadence
import com.breckneck.deptbook.domain.reminders.ReminderCalendar
import com.breckneck.deptbook.domain.reminders.ReminderFacts
import com.breckneck.deptbook.domain.reminders.ReminderKind
import com.breckneck.deptbook.domain.reminders.ReminderTarget
import database.AppDataBase
import database.ReminderRestoreHook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.TimeZone
import java.util.concurrent.Executors

internal data class HabitReminderUi(
    val state: HabitReminderState,
    val allowed: Boolean,
    val dueAllowed: Boolean = true,
    val goalNames: Map<Int, String> = emptyMap(),
    val dues: List<DueReminderRow> = emptyList(),
)

/** One independently permissioned local channel and at most one OS alarm for all new scenarios. */
internal class HabitReminders private constructor(private val context: Context) {
    private val executor = Executors.newSingleThreadExecutor()
    private val db by lazy { AppDataBase(context) }
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val store = HabitReminderStore(context)
    private var state = store.load()
    private val status = MutableStateFlow(HabitReminderUi(state, allowed()))
    val ui = status.asStateFlow()
    private val pendingOffer = MutableStateFlow(false)
    val financeOfferPending = pendingOffer.asStateFlow()
    @Volatile internal var clock: () -> Long = System::currentTimeMillis

    private val observer = object : InvalidationTracker.Observer(
        "Debt", "Human", "FinanceData", "FinanceCategoryData", "GoalData", "GoalDepositData",
    ) {
        override fun onInvalidated(tables: Set<String>) = refresh()
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.reminders_title), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        ReminderRestoreHook.afterHabitRestore = { safely(::resetAfterRestore) }
        ReminderRestoreHook.goalEnded = { id -> safely { endGoal(id) } }
        execute {
            db.invalidationTracker.addObserver(observer)
            reconcile()
        }
    }

    fun needsPermission() = Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS,
    ) != PackageManager.PERMISSION_GRANTED

    private fun allowed(): Boolean = !needsPermission() && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 26 || notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)

    fun refresh(rebase: Boolean = false, done: () -> Unit = {}) = execute(done) { reconcile(rebase) }

    fun visit(at: Long = clock()) = update {
        val history = history.visit(calendar().day(at))
        if (history !== this.history && posted?.afterPause == true) clearPosted()
        copy(history = history, posted = if (history !== this.history && posted?.afterPause == true) null else posted)
    }

    /** Returns whether the save should leave room for the finance offer instead of showing an ad. */
    fun recordUse(
        section: ReminderSection,
        finance: ReminderKind? = null,
        at: Long = clock(),
        newFinanceEntry: Boolean = false,
    ): Boolean {
        val day = calendar().day(at)
        val canOffer = section == ReminderSection.FINANCE && newFinanceEntry
        val preview = ui.value.state
        val expectsOffer = canOffer && preview.canPresentFinanceOffer(preview.financeDays + day)
        execute {
            applyState(state.copy(
                financeDays = if (canOffer) (state.financeDays + day).latestTwo() else state.financeDays,
                actions = state.actions + (section to at),
                financeKind = finance ?: state.financeKind,
            ))
            if (canOffer && state.canPresentFinanceOffer()) pendingOffer.value = true
        }
        return expectsOffer
    }

    fun takeFinanceOffer(): Boolean {
        if (!pendingOffer.compareAndSet(expect = true, update = false) || !ui.value.state.canPresentFinanceOffer()) return false
        update { copy(financeOfferPresented = true) }
        return true
    }

    fun skipPendingFinanceOffer() { pendingOffer.value = false }

    fun dismissFinanceOffer() = update { copy(financeOfferSeen = true) }
    fun markPermissionRequested() = update { copy(permissionRequested = true) }

    fun saveRule(target: ReminderTarget, cadence: ReminderCadence, dayOfPeriod: Int, minute: Int) = update {
        if (target.kind == ReminderKind.GOAL) {
            val goal = db.appDao().getGoal(target.goalId)
            if (goal == null || goal.savedSum >= goal.sum) return@update this
        }
        val next = HabitRule(target, cadence, dayOfPeriod, minute, clock())
        val affected: (ReminderTarget) -> Boolean = { it == target || (target.kind.isFinance && it.kind.isFinance) }
        val old = rules.firstOrNull { affected(it.target) }
        if (old?.target == target && old.cadence == cadence && old.dayOfPeriod == dayOfPeriod && old.minute == minute) {
            return@update this
        }
        if (posted?.let { !it.afterPause && affected(it.target) } == true) clearPosted()
        copy(rules = rules.filterNot { affected(it.target) } + next,
            posted = posted?.takeUnless { !it.afterPause && affected(it.target) },
            financeOfferSeen = financeOfferSeen || target.kind.isFinance)
    }

    fun removeRule(target: ReminderTarget) = update { withoutRule(target) }

    private fun Set<Long>.latestTwo() = sorted().takeLast(2).toSet()
    private fun calendar() = ReminderCalendar(TimeZone.getDefault())
    private fun clearPosted() = notifications.cancel(TAG, ID)

    private fun HabitReminderState.withoutRule(target: ReminderTarget): HabitReminderState {
        val cancelPosted = posted?.let { !it.afterPause && it.target == target } == true
        if (cancelPosted) clearPosted()
        return copy(rules = rules.filterNot { it.target == target }, posted = if (cancelPosted) null else posted)
    }

    private fun endGoal(id: Int) {
        val target = ReminderTarget(ReminderKind.GOAL, id)
        val ended = state.withoutRule(target)
        if (ended != state) persist(ended)
        refresh()
    }

    private fun resetAfterRestore() {
        skipPendingFinanceOffer()
        clearPosted()
        persist(state.copy(
            rules = state.rules.filterNot { it.target.kind == ReminderKind.GOAL },
            actions = emptyMap(), financeKind = null, financeDays = emptySet(), posted = null,
        ))
        reconcile(rebase = true)
    }

    private fun update(change: HabitReminderState.() -> HabitReminderState) = execute { applyState(state.change()) }

    private fun applyState(next: HabitReminderState) {
        if (next != state) {
            persist(next)
            reconcile()
        }
    }

    private fun persist(next: HabitReminderState): Boolean {
        // Keep the in-memory claim even if the filesystem fails, but do not post on a failed durable claim.
        state = next
        return store.save(next)
    }

    private fun execute(done: () -> Unit = {}, block: () -> Unit) {
        executor.execute {
            try { synchronized(ReminderRestoreHook.datasetLock) { safely(block) } }
            finally { done() }
        }
    }

    private fun safely(block: () -> Unit) {
        try { block() } catch (error: Exception) { Log.w(TAG, "Could not update local reminders", error) }
    }

    private data class Snapshot(val facts: ReminderFacts, val names: Map<Int, String>, val dues: List<DueReminderRow>)

    private fun snapshot(cal: ReminderCalendar, now: Long, dueAllowed: Boolean): Snapshot {
        val dao = db.appDao()
        val today = cal.day(now)
        val iso = cal.iso(today)
        val people = dao.getAllHuman().associateBy { it.id }
        val open = dao.getAllDebts().groupBy { it.idHuman }.filterKeys { it in people }.values.flatMap { rows ->
            PersonDebtHistory.from(rows.map { it.toDomain() }).openLoans.map { it.original }
        }
        val due = open.filter { it.reminderToken != null && it.dueDay != null }
        val goals = dao.getAllGoals().filter { it.savedSum < it.sum }
        val deposits = if (ReminderSection.GOALS in state.actions || state.rules.any { it.target.kind == ReminderKind.GOAL })
            dao.reminderLatestTopUps(now).associate { it.goalId to cal.day(it.date) } else emptyMap()
        return Snapshot(
            ReminderFacts(
                financeKinds = if (state.financeKind != null) dao.reminderFinanceKinds()
                    .map { ReminderKind.valueOf(it.name) }.toSet() else emptySet(),
                financeRecordedToday = if (state.financeRule != null)
                    dao.reminderFinanceKindsOn(iso, cal.at(today, 0), cal.at(today + 1, 0))
                        .map { ReminderKind.valueOf(it.name) }.toSet() else emptySet(),
                hasOpenDebt = open.isNotEmpty() || people.values.any { it.sumDebt.signum() != 0 },
                dueDays = due.filter { dueAllowed || it.reminderDelivered }.mapTo(mutableSetOf()) { cal.day(it.dueDay!!) },
                deliveredDueDays = due.filter { it.reminderDelivered }.mapTo(mutableSetOf()) { cal.day(it.dueDay!!) },
                openGoals = goals.associate { it.id to deposits[it.id] },
                financeActionAt = state.actions[ReminderSection.FINANCE],
                debtActionAt = state.actions[ReminderSection.DEBTS], goalActionAt = state.actions[ReminderSection.GOALS],
                financeActionKind = state.financeKind,
            ),
            goals.associate { it.id to it.name },
            due.filter { !it.reminderDelivered && it.dueDay!! >= iso }.map {
                val person = people.getValue(it.idHuman)
                DueReminderRow(it.id, it.dueDay!!, person.name, person.id, person.currency)
            }.sortedWith(compareBy({ it.day }, { it.debtId })),
        )
    }

    private fun policy(cal: ReminderCalendar, now: Long, snapshot: Snapshot) =
        HabitReminderPolicy(cal, now, state.rules, snapshot.facts, state.history)

    private fun reconcile(rebase: Boolean = false) {
        val cal = calendar()
        val now = clock()
        val dueAllowed = DebtReminders.get(context).allowed()
        val snapshot = db.runInTransaction<Snapshot> { snapshot(cal, now, dueAllowed) }
        val nextState = state.rules.filterNot { it.target.kind == ReminderKind.GOAL && it.target.goalId !in snapshot.names }
        if (nextState != state.rules) persist(state.copy(rules = nextState))
        if (state.posted == PostedReminder(ReminderTarget(ReminderKind.DEBT_REVIEW), afterPause = false)) {
            clearPosted() // An earlier test build could leave the retired periodic notification visible.
            persist(state.copy(posted = null))
        }
        val allowed = allowed()
        val old = state.armed
        val policy = policy(cal, now, snapshot)
        val keepLate = !rebase && old != null && old.zone == cal.zone.id && old.slot.at <= now &&
            old.slot.day == cal.day(now) && old.slot in policy.candidates(old.slot.day)
        val next = if (!allowed) null else if (keepLate) old.slot else policy.next()
        val lostAlarm = old != null && pendingAlarm(old, create = false) == null
        if (rebase || lostAlarm || old?.slot != next || (old != null && old.zone != cal.zone.id)) {
            old?.let(::cancel)
            val armed = next?.let { ArmedReminder(it, cal.zone.id) }
            if (persist(state.copy(armed = armed)) && armed != null) arm(armed)
        }
        status.value = HabitReminderUi(state, allowed, dueAllowed, snapshot.names, snapshot.dues)
    }

    fun deliver(token: String?, done: () -> Unit = {}) = execute(done) {
        val armed = state.armed ?: return@execute
        if (token != armed.token) return@execute
        val cal = calendar()
        val now = clock()
        if (armed.slot.at > now) {
            // An early wake (e.g. clock adjusted back) cannot claim an occurrence.
            reconcile(rebase = true)
            return@execute
        }
        cancel(armed)
        db.runInTransaction {
            val slot = armed.slot
            val fresh = snapshot(cal, now, DebtReminders.get(context).allowed())
            if (allowed() && cal.zone.id == armed.zone && slot.day == cal.day(now) &&
                slot in policy(cal, now, fresh).candidates(slot.day)) {
                val history = state.history.copy(
                    notificationDays = state.history.notificationDays + slot.day,
                    pauseSent = state.history.pauseSent || slot.afterPause,
                    lastExplicitDay = if (slot.afterPause) state.history.lastExplicitDay else slot.day,
                )
                // A crash after the claim can lose one notification, but cannot replay it.
                if (persist(state.copy(armed = null, history = history, posted = PostedReminder(slot.target, slot.afterPause)))) {
                    post(slot)
                }
            } else persist(state.copy(armed = null))
        }
        reconcile()
    }

    private fun arm(armed: ArmedReminder) {
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, armed.slot.at, checkNotNull(pendingAlarm(armed)))
    }

    private fun cancel(armed: ArmedReminder) {
        val pending = pendingAlarm(armed, create = false) ?: return
        alarms.cancel(pending)
        pending.cancel()
    }

    private fun pendingAlarm(armed: ArmedReminder, create: Boolean = true): PendingIntent? = PendingIntent.getBroadcast(context, ID,
        Intent(context, HabitReminderReceiver::class.java).apply {
            action = DELIVER
            data = "aftersum://habit-alarm/${armed.token}".toUri()
        }, PendingIntent.FLAG_IMMUTABLE or if (create) 0 else PendingIntent.FLAG_NO_CREATE)

    @SuppressLint("MissingPermission") // Checked here and immediately before the durable claim.
    private fun post(slot: HabitOccurrence) {
        if (!allowed()) return
        val (titleRes, bodyRes) = if (slot.afterPause) when (slot.target.kind) {
            ReminderKind.EXPENSE -> R.string.reminder_pause_expense_title to R.string.reminder_pause_expense
            ReminderKind.INCOME -> R.string.reminder_pause_income_title to R.string.reminder_pause_income
            ReminderKind.GOAL -> R.string.reminder_pause_goal_title to R.string.reminder_pause_goal
            ReminderKind.DEBT_REVIEW -> R.string.reminder_pause_debt_title to R.string.reminder_pause_debt
        } else when (slot.target.kind) {
            ReminderKind.EXPENSE -> R.string.reminder_expense_notification_title to R.string.reminder_expense_notification
            ReminderKind.INCOME -> R.string.reminder_income_notification_title to R.string.reminder_income_notification
            ReminderKind.GOAL -> R.string.reminder_goal_notification_title to R.string.reminder_goal_notification
            ReminderKind.DEBT_REVIEW -> return
        }
        val body = context.getString(bodyRes)
        val intent = Intent(context, ReminderEntryActivity::class.java).apply {
            action = OPEN
            data = "aftersum://habit/${slot.target.kind}/${slot.target.goalId}/${slot.afterPause}".toUri()
            putExtra(EXTRA_KIND, slot.target.kind.name)
            putExtra(EXTRA_GOAL, slot.target.goalId)
            putExtra(EXTRA_PAUSE, slot.afterPause)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        notifications.notify(TAG, ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(context.getString(titleRes))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ID, intent, PendingIntent.FLAG_IMMUTABLE))
            .build())
    }

    companion object {
        const val CHANNEL = "local_habit_reminders"
        const val TAG = "local-habit"
        private const val ID = 1
        const val DELIVER = "com.breckneck.debtbook.REMIND_HABIT"
        const val OPEN = "com.breckneck.debtbook.OPEN_HABIT"
        const val EXTRA_KIND = "reminderKind"
        const val EXTRA_GOAL = "reminderGoalId"
        const val EXTRA_PAUSE = "reminderAfterPause"
        @Volatile private var instance: HabitReminders? = null
        fun get(context: Context): HabitReminders = instance ?: synchronized(this) {
            instance ?: HabitReminders(context.applicationContext).also { instance = it }
        }
    }
}
