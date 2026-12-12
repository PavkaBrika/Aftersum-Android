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
import com.breckneck.deptbook.domain.reminders.batches
import com.breckneck.debtbook.reminders.ReminderBook.Snapshot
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
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val book by lazy { ReminderBook(db) }
    private var retryPending = false
    private val db by lazy { AppDataBase(context) }
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val store = HabitReminderStore(context)
    @Volatile private var state = store.load()
    private val status = MutableStateFlow(HabitReminderUi(state, allowed()))
    val ui = status.asStateFlow()
    @Volatile internal var clock: () -> Long = System::currentTimeMillis

    private val observer = object : InvalidationTracker.Observer(
        "Debt", "Human", "FinanceData", "FinanceCategoryData", "GoalData", "GoalDepositData",
    ) {
        override fun onInvalidated(tables: Set<String>) = execute {
            book.invalidate(tables)
            reconcile()
        }
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.reminders_title), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        ReminderRestoreHook.afterHabitRestore = { safely(::resetAfterRestore) }
        ReminderRestoreHook.goalEnded = { id -> safely { endGoal(id) } }
        execute {
            clearPosted() // Single-tag notification from the old scheduler.
            store.migrate { token ->
                val intent = Intent(context, HabitReminderReceiver::class.java).apply {
                    action = DELIVER
                    data = "aftersum://habit-alarm/$token".toUri()
                }
                PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                    ?.let { alarms.cancel(it); it.cancel() }
            }
            persist(state)
            db.invalidationTracker.addObserver(observer)
            reconcile()
        }
    }

    val bookId get() = state.book

    fun needsPermission() = Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS,
    ) != PackageManager.PERMISSION_GRANTED

    private fun allowed(): Boolean = !needsPermission() && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 26 || notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)

    fun refresh(rebase: Boolean = false, done: () -> Unit = {}) = execute(done) { reconcile(rebase) }

    fun visit(at: Long = clock()) = update {
        val history = history.visit(calendar().day(at))
        copy(history = history)
    }

    fun recordUse(
        section: ReminderSection,
        finance: ReminderKind? = null,
        at: Long = clock(),
        newFinanceEntry: Boolean = false,
    ) = update {
        val day = calendar().day(at)
        val remove = if (newFinanceEntry) deliveries.filter { !it.first.afterPause && it.first.target.kind.isFinance }
            else emptyList()
        remove.forEach { notifications.cancel(it.tag, ID) }
        copy(
            financeDays = if (newFinanceEntry) (financeDays + day).latestTwo() else financeDays,
            actions = actions + (section to at),
            financeKind = finance ?: financeKind,
            deliveries = deliveries - remove.toSet(),
        )
    }

    fun shown(visit: String) = update {
        if (!showFinanceOfferCard(visit) || lastVisitShown == visit) this
        else copy(visitsShown = visitsShown + 1, lastVisitShown = visit)
    }

    fun dismissFinanceOfferCard() = update { copy(financeOfferCardDismissed = true) }
    internal fun effective(row: com.breckneck.deptbook.domain.model.DebtDomain) = state.effective(row)

    fun goalCreated(id: Int) = update { copy(newGoals = newGoals + id) }
    fun goalSeen(id: Int) = update { copy(newGoals = newGoals - id) }

    fun deadline(section: ReminderSection, enabled: Boolean, minute: Int? = null) = update {
        val at = if (enabled) clock() else null
        val asked = dueAsked + section.name
        if (section == ReminderSection.GOALS) copy(goalDue = at, dueAsked = asked)
        else copy(debtDue = at, debtMinute = minute ?: debtMinute, dueAsked = asked)
    }

    fun exception(id: Int, disabled: Boolean) = update {
        copy(dueOff = if (disabled) dueOff + id else dueOff - id)
    }

    fun markPermissionRequested() = update { copy(permissionRequested = true) }

    fun saveRule(target: ReminderTarget, cadence: ReminderCadence, dayOfPeriod: Int, minute: Int, weekdays: Int = 127) = update {
        if (target.kind == ReminderKind.GOAL) {
            val goal = db.appDao().getGoal(target.goalId)
            if (goal == null || goal.savedSum >= goal.sum) return@update this
        }
        val next = HabitRule(target, cadence, dayOfPeriod, minute, clock(), weekdays)
        val affected: (ReminderTarget) -> Boolean = { it == target || (target.kind.isFinance && it.kind.isFinance) }
        val old = rules.firstOrNull { affected(it.target) }
        if (old?.target == target && old.cadence == cadence && old.dayOfPeriod == dayOfPeriod && old.minute == minute && old.weekdays == weekdays) {
            return@update this
        }
        copy(rules = rules.filterNot { affected(it.target) } + next,
            financeReminderConfigured = financeReminderConfigured || target.kind.isFinance)
    }

    fun removeRule(target: ReminderTarget) = update { withoutRule(target) }

    private fun Set<Long>.latestTwo() = sorted().takeLast(2).toSet()
    private fun calendar() = ReminderCalendar(TimeZone.getDefault())
    private fun clearPosted() = notifications.cancel(TAG, ID)

    private fun HabitReminderState.withoutRule(target: ReminderTarget): HabitReminderState {
        return copy(rules = rules.filterNot { it.target == target })
    }

    private fun endGoal(id: Int) {
        val target = ReminderTarget(ReminderKind.GOAL, id)
        val ended = state.withoutRule(target).copy(newGoals = state.newGoals - id)
        if (ended != state) persist(ended)
        refresh()
    }

    private fun resetAfterRestore() {
        book.invalidate()
        state.armed?.let(::cancel)
        state.deliveries.forEach { notifications.cancel(it.tag, ID) }
        persist(state.copy(
            rules = state.rules.filterNot { it.target.kind == ReminderKind.GOAL },
            dueOff = emptySet(), newGoals = emptySet(), actions = emptyMap(), financeKind = null, financeDays = emptySet(), armed = null,
            deliveries = emptyList(), claims = emptyMap(), history = state.history.copy(visitDays = emptyList()), book = java.util.UUID.randomUUID().toString(),
        ))
        reconcile(rebase = true)
    }

    private fun update(change: HabitReminderState.() -> HabitReminderState) = execute { applyState(state.change()) }

    private fun applyState(next: HabitReminderState) {
        if (next != state) {
            val debtChanged = next.debtDue != state.debtDue || next.debtMinute != state.debtMinute || next.dueOff != state.dueOff
            persist(next)
            if (debtChanged) DebtReminders.get(context).refresh()
            reconcile()
        }
    }

    private fun persist(next: HabitReminderState): Boolean {
        // Keep the in-memory claim even if the filesystem fails, but do not post on a failed durable claim.
        state = next
        return store.save(next).also { if (!it) retry() }
    }

    private fun execute(done: () -> Unit = {}, block: () -> Unit) {
        executor.execute {
            try { synchronized(ReminderRestoreHook.datasetLock) { safely(block) } }
            finally { done() }
        }
    }

    private fun safely(block: () -> Unit) {
        try { block() } catch (error: Exception) { Log.w(TAG, "Could not update local reminders", error); retry() }
    }

    private fun retry() {
        if (retryPending) return
        retryPending = true
        executor.schedule({ execute {
            retryPending = false
            book.invalidate()
            persist(state)
            reconcile(rebase = true)
        } }, 60, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun policy(cal: ReminderCalendar, now: Long, snapshot: Snapshot) =
        HabitReminderPolicy(cal, now, state.rules, snapshot.facts.copy(
            deliveredDueDays = snapshot.facts.deliveredDueDays + DebtReminders.get(context).publishedDays(),
        ), state.history)

    private fun reconcile(rebase: Boolean = false) {
        val cal = calendar()
        val now = clock()
        val today = cal.day(now)
        val dueAllowed = DebtReminders.get(context).allowed()
        if (rebase) book.invalidate()
        val snapshot = db.runInTransaction<Snapshot> { book.snapshot(state, cal, now, dueAllowed) }
        val policy = policy(cal, now, snapshot)
        val current = state.deliveries.mapNotNull { line ->
            val first = line.first
            val slots = when {
                first.afterPause -> line.slots.takeIf { state.history.pauseSent }.orEmpty()
                first.day < today && line.snooze == null -> emptyList()
                else -> {
                    val eligible = policy.explicitOn(first.day).map { it.key }.toSet()
                    line.slots.filter { it.key in eligible }
                }
            }
            if (slots.isEmpty()) {
                notifications.cancel(line.tag, ID)
                null
            } else line.copy(slots = slots)
        }
        val clean = state.copy(
            deliveries = current,
            claims = state.claims.filterValues { it >= today - 35 },
            history = state.history.copy(notificationDays = state.history.notificationDays.filterTo(mutableSetOf()) { it >= today - 35 }),
            rules = state.rules.filterNot { it.target.kind == ReminderKind.GOAL && it.target.goalId !in snapshot.names },
        )
        if (clean != state) persist(clean)
        val old = state.armed
        val late = old?.takeIf { it.zone == cal.zone.id && it.slot.day == today && it.slot.at <= now }
            ?.let { alarm -> policy.candidates(today).firstOrNull { it.at in alarm.slot.at..now && it.key !in state.claims } }
        val next = if (allowed()) late ?: policy.next() else null
        if (rebase || old?.slot != next || old != null && (old.zone != cal.zone.id || pendingAlarm(old, false) == null)) {
            old?.let(::cancel)
            val armed = next?.let { ArmedReminder(it, cal.zone.id) }
            if (persist(state.copy(armed = armed)) && armed != null) arm(armed)
        }
        status.value = HabitReminderUi(state, allowed(), dueAllowed, snapshot.names, snapshot.dues)
    }

    fun deliver(token: String?, done: () -> Unit = {}) = execute(done) {
        val alarm = state.armed?.takeIf { it.token == token } ?: return@execute
        val cal = calendar()
        val now = clock()
        try {
            if (alarm.zone != cal.zone.id || alarm.slot.day != cal.day(now) || now < alarm.slot.at) return@execute
            book.invalidate()
            db.runInTransaction {
                val fresh = book.snapshot(state, cal, now, DebtReminders.get(context).allowed())
                val ready = policy(cal, now, fresh).candidates(cal.day(now))
                    .filter { it.at in alarm.slot.at..now && it.key !in state.claims }
                ready.batches().forEach { slots -> safely { publish(slots, fresh.facts) } }
            }
        } finally {
            reconcile(rebase = true)
        }
    }

    private fun publish(slots: List<HabitOccurrence>, facts: ReminderFacts) {
        val slot = slots.first()
        if (!allowed()) return
        val copy = if (!slot.afterPause && slot.target.kind.isFinance && facts.financeRecordedToday.isNotEmpty())
            HabitReminderCopy.CHECK else checkNotNull(HabitReminderCopy.forScenario(slot.target.kind, slot.afterPause))
        val alternate = copy.nextAlternate(state.lastCopyAlternates[copy])
        val line = Delivery(slots, alternate = alternate)
        if (!persist(state.copy(claims = state.claims + slots.associate { it.key to it.day }))) return
        post(line, copy.text(alternate))
        val history = state.history.copy(
            notificationDays = state.history.notificationDays + slot.day,
            pauseSent = state.history.pauseSent || slot.afterPause,
            lastExplicitDay = if (slot.afterPause) state.history.lastExplicitDay else slot.day,
        )
        persist(state.copy(history = history, deliveries = state.deliveries + line,
            lastCopyAlternates = if (alternate != null) state.lastCopyAlternates + (copy to alternate)
                else state.lastCopyAlternates))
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
    private fun post(line: Delivery, copy: ReminderCopy) {
        val slot = line.first
        check(allowed())
        val body = context.getString(copy.body)
        val intent = Intent(context, ReminderEntryActivity::class.java).apply {
            action = OPEN
            data = "aftersum://habit/${state.book}/${line.token}".toUri()
            putExtra(EXTRA_KIND, slot.target.kind.name)
            putExtra(EXTRA_GOAL, slot.target.goalId)
            putExtra(EXTRA_PAUSE, slot.afterPause)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        notifications.notify(line.tag, ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(context.getString(copy.title))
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
