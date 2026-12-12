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

/** One inexact wake-up for regular events, with independently cancellable one-hour deferrals. */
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

    private val dirty = mutableSetOf<String>()
    private val observer = object : InvalidationTracker.Observer(
        "Debt", "Human", "FinanceData", "FinanceCategoryData", "GoalData", "GoalDepositData",
    ) {
        override fun onInvalidated(tables: Set<String>) {
            val enqueue = synchronized(dirty) {
                val idle = dirty.isEmpty()
                dirty.addAll(tables)
                idle
            }
            if (enqueue) execute {
                val changes = synchronized(dirty) { dirty.toSet().also { dirty.clear() } }
                book.invalidate(changes)
                reconcile()
            }
        }
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.reminders_title), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        if (Build.VERSION.SDK_INT >= 26 && notifications.getNotificationChannel(PAUSE) == null) {
            val blocked = notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
            notifications.createNotificationChannel(NotificationChannel(PAUSE, context.getString(R.string.pause_channel),
                if (blocked) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_DEFAULT))
        }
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
            reconcile(rebase = state.armed?.slot?.at?.let { it > clock() } == true)
        }
    }

    val bookId get() = state.book

    fun needsPermission() = Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
        context, Manifest.permission.POST_NOTIFICATIONS,
    ) != PackageManager.PERMISSION_GRANTED

    private fun allowed(pause: Boolean = false): Boolean = !needsPermission() && NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 26 || notifications.getNotificationChannel(if (pause) PAUSE else CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)

    fun refresh(rebase: Boolean = false, done: () -> Unit = {}) = execute(done) { reconcile(rebase) }

    private var openingPause: Delivery? = null

    fun visit(at: Long = clock()) = update {
        val history = history.visit(calendar().day(at))
        if (history != this.history) openingPause = deliveries.firstOrNull { it.first.afterPause }
        copy(history = history)
    }

    fun recordUse(
        section: ReminderSection,
        finance: ReminderKind? = null,
        at: Long = clock(),
        newFinanceEntry: Boolean = false,
    ) = update {
        if (newFinanceEntry) reminderAnalytics.saved(ReminderSection.FINANCE)
        val day = calendar().day(at)
        val remove = if (newFinanceEntry) deliveries.filter { !it.first.afterPause && it.first.target.kind.isFinance }
            else emptyList()
        remove.forEach(::discard)
        copy(
            financeDays = if (newFinanceEntry) (financeDays + day).latestTwo() else financeDays,
            actions = actions + (section to at),
            financeActions = if (finance == null) financeActions else financeActions + (finance to at),
            financeKind = finance ?: financeKind,
            deliveries = deliveries - remove.toSet(),
        )
    }

    fun shown(visit: String) = update {
        if (!showFinanceOfferCard(visit) || lastVisitShown == visit) this
        else copy(visitsShown = visitsShown + 1, lastVisitShown = visit).also {
            reminderAnalytics.event(ReminderEvent.SHOWN, Scenario.FINANCE, Origin.CARD)
        }
    }

    fun dismissFinanceOfferCard() = update {
        reminderAnalytics.event(ReminderEvent.CLOSED, Scenario.FINANCE, Origin.CARD)
        copy(financeOfferCardDismissed = true)
    }
    internal fun effective(row: com.breckneck.deptbook.domain.model.DebtDomain) = state.effective(row)

    fun goalCreated(id: Int) = update { copy(newGoals = newGoals + id) }
    fun goalSeen(id: Int) = update { copy(newGoals = newGoals - id) }

    fun deadline(section: ReminderSection, enabled: Boolean, minute: Int? = null, origin: Origin = Origin.SETTINGS) = update {
        reminderAnalytics.event(if (enabled) ReminderEvent.ENABLE else ReminderEvent.DISABLE,
            if (section == ReminderSection.GOALS) Scenario.GOAL_DUE else Scenario.DEBT_DUE, origin)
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
        val next = HabitRule(if (target.kind.isFinance) ReminderTarget(ReminderKind.FINANCE) else target,
            cadence, dayOfPeriod, minute, clock(), weekdays)
        val affected: (ReminderTarget) -> Boolean = { it == target || (target.kind.isFinance && it.kind.isFinance) }
        val old = rules.firstOrNull { affected(it.target) }
        if (old?.target == next.target && old.cadence == cadence && old.dayOfPeriod == dayOfPeriod && old.minute == minute && old.weekdays == weekdays) {
            return@update this
        }
        reminderAnalytics.event(ReminderEvent.ENABLE, if (target.kind.isFinance) Scenario.FINANCE else Scenario.TOP_UP, Origin.FORM)
        copy(rules = rules.filterNot { affected(it.target) } + next,
            financeReminderConfigured = financeReminderConfigured || target.kind.isFinance)
    }

    fun removeRule(target: ReminderTarget) = update {
        reminderAnalytics.event(ReminderEvent.DISABLE, if (target.kind.isFinance) Scenario.FINANCE else Scenario.TOP_UP, Origin.FORM)
        withoutRule(target)
    }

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
        reminderAnalytics.end()
        openingPause = null
        book.invalidate()
        state.armed?.let(::cancel)
        state.deliveries.forEach(::discard)
        persist(state.copy(
            rules = state.rules.filterNot { it.target.kind == ReminderKind.GOAL },
            dueOff = emptySet(), newGoals = emptySet(), actions = emptyMap(), financeActions = emptyMap(), financeKind = null, financeDays = emptySet(), armed = null,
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
        HabitReminderPolicy(cal, now, if (allowed()) state.rules else emptyList(), snapshot.facts.copy(
            deadlineEnabledAt = state.goalDue.takeIf { allowed() },
            dueDays = snapshot.facts.dueDays + DebtReminders.get(context).repeatDays(cal) +
                state.deliveries.mapNotNull { it.snooze?.let(cal::day) },
            deliveredDueDays = snapshot.facts.deliveredDueDays + DebtReminders.get(context).publishedDays(),
        ), if (allowed(true)) state.history else state.history.copy(pauseSent = true))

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
                first.afterPause -> line.slots.takeIf { state.history.pauseSent || state.history.firstPause != null }.orEmpty()
                (line.snooze?.let(cal::day) ?: line.publishedDay) < today -> emptyList()
                else -> {
                    val eligible = policy.explicitOn(first.day).map { it.key }.toSet()
                    line.slots.filter { it.key in eligible }
                }
            }
            if (slots.isEmpty()) {
                discard(line)
                null
            } else line.copy(slots = slots).also { updated ->
                if (line.snooze != null) scheduleRepeat(updated)
                else if (updated != line && allowed() && notifications.activeNotifications.any { it.tag == line.tag }) {
                    post(updated, scenario(slots, snapshot.facts).text(line.alternate))
                }
            }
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
        val next = late ?: policy.next()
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
        if (!allowed(slot.afterPause)) return
        val copy = scenario(slots, facts)
        val alternate = copy.nextAlternate(state.lastCopyAlternates[copy])
        val line = Delivery(slots, alternate = alternate, publishedDay = calendar().day(clock()))
        if (!attemptDelivery(
                claim = { persist(state.copy(claims = state.claims + slots.associate { it.key to it.day })) },
                notify = { post(line, copy.text(alternate)) },
                failure = { error -> Log.w(TAG, "Could not publish reminder", error); retry() },
            )) return
        reminderAnalytics.event(ReminderEvent.PUBLISHED, line.scenario, section = slot.target.kind.section,
            alternate = alternate, repeat = (state.history.firstPause != null).takeIf { slot.afterPause })
        val history = state.history.copy(
            notificationDays = state.history.notificationDays + calendar().day(clock()),
            firstPause = state.history.firstPause ?: slot.day.takeIf { slot.afterPause },
            pauseSent = state.history.pauseSent || (slot.afterPause && state.history.firstPause != null),
            lastExplicitDay = if (slot.afterPause) state.history.lastExplicitDay else calendar().day(clock()),
        )
        val replace = if (slot.afterPause) state.deliveries.filter { it.first.afterPause } else emptyList()
        replace.forEach(::discard)
        persist(state.copy(history = history, deliveries = state.deliveries - replace.toSet() + line,
            lastCopyAlternates = if (alternate != null) state.lastCopyAlternates + (copy to alternate)
                else state.lastCopyAlternates))
    }

    private fun scenario(slots: List<HabitOccurrence>, facts: ReminderFacts): HabitReminderCopy {
        val slot = slots.first()
        return when {
            slots.map { it.target }.distinct().size > 1 -> HabitReminderCopy.GROUP
            slots.any { it.deadline != null } -> HabitReminderCopy.DEADLINE
            !slot.afterPause && slot.target.kind.isFinance && facts.financeRecordedToday.isNotEmpty() -> HabitReminderCopy.CHECK
            else -> checkNotNull(HabitReminderCopy.forScenario(slot.target.kind, slot.afterPause))
        }
    }

    private fun action(line: Delivery, name: String) = PendingIntent.getBroadcast(context, ID,
        Intent(context, HabitReminderReceiver::class.java).apply {
            action = name
            data = "aftersum://action/${line.token}".toUri()
        }, PendingIntent.FLAG_IMMUTABLE)

    private fun discard(line: Delivery) {
        notifications.cancel(line.tag, ID)
        if (line.snooze != null) alarms.cancel(action(line, REPEAT))
    }

    private fun scheduleRepeat(line: Delivery) {
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, checkNotNull(line.snooze), action(line, REPEAT))
    }

    fun respond(token: String?, name: String, done: () -> Unit) = execute(done) {
        val original = state.deliveries.firstOrNull { it.token == token && !it.first.afterPause } ?: return@execute
        val now = clock()
        if (name == SNOOZE && original.snooze == null) {
            val repeat = original.copy(snooze = now + 3_600_000)
            if (persist(state.copy(deliveries = state.deliveries - original + repeat))) {
                discard(original)
                reminderAnalytics.event(ReminderEvent.SNOOZE, original.scenario)
            }
        } else if (name == REPEAT && original.snooze != null && now >= original.snooze) {
            val cal = calendar()
            book.invalidate()
            val fresh = book.snapshot(state, cal, now, DebtReminders.get(context).allowed())
            val valid = policy(cal, now, fresh).explicitOn(original.first.day).map { it.key }.toSet()
            val slots = original.slots.filter { it.key in valid }
            if (persist(state.copy(deliveries = state.deliveries - original)) &&
                slots.isNotEmpty() && allowed() && cal.day(now) == cal.day(original.snooze)) {
                // A deferred check belongs to its original day, including after midnight.
                val originalDay = original.first.day
                val facts = if (!original.first.target.kind.isFinance || originalDay == cal.day(now)) fresh.facts
                    else fresh.facts.copy(financeRecordedToday = db.appDao()
                        .reminderFinanceKindsOn(cal.iso(originalDay), cal.at(originalDay, 0), cal.at(originalDay + 1, 0))
                        .map { ReminderKind.valueOf(it.name) }.toSet())
                publish(slots, facts)
            }
        }
        reconcile()
    }

    fun resolve(token: String?): Delivery? = synchronized(ReminderRestoreHook.datasetLock) {
        val line = state.deliveries.find { it.token == token && it.snooze == null }
            ?: openingPause?.takeIf { it.token == token } ?: return@synchronized null
        openingPause = null
        val cal = calendar()
        val now = clock()
        book.invalidate()
        val fresh = book.snapshot(state, cal, now, DebtReminders.get(context).allowed())
        val eligible = policy(cal, now, fresh).explicitOn(line.first.day).map { it.key }.toSet()
        val slots = line.slots.filter { it.afterPause || it.key in eligible }
        persist(state.copy(deliveries = state.deliveries - line))
        discard(line)
        slots.takeIf { it.isNotEmpty() }?.let { line.copy(slots = it) }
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
        check(allowed(slot.afterPause))
        val body = context.getString(copy.body)
        val intent = Intent(context, ReminderEntryActivity::class.java).apply {
            action = OPEN
            data = "aftersum://habit/${state.book}/${line.token}".toUri()
            putExtra(EXTRA_KIND, slot.target.kind.name)
            putExtra(EXTRA_GOAL, slot.target.goalId)
            putExtra(EXTRA_PAUSE, slot.afterPause)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        notifications.notify(line.tag, ID, NotificationCompat.Builder(context, if (slot.afterPause) PAUSE else CHANNEL)
            .setOnlyAlertOnce(true)
            .apply {
                if (!slot.afterPause) addAction(R.drawable.ic_reminder, context.getString(R.string.snooze_hour), action(line, SNOOZE))
            }
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(context.getString(copy.title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ID, intent, PendingIntent.FLAG_IMMUTABLE))
            .build())
    }

    companion object {
        const val PAUSE = "local_pause"
        const val CHANNEL = "local_habit_reminders"
        const val TAG = "local-habit"
        private const val ID = 1
        const val SNOOZE = "com.breckneck.debtbook.SNOOZE"
        const val REPEAT = "com.breckneck.debtbook.REPEAT"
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
