package com.breckneck.debtbook.debt.reminders

import com.breckneck.debtbook.reminders.*
import android.Manifest
import com.breckneck.debtbook.reminders.HabitReminders
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.InvalidationTracker
import com.breckneck.debtbook.R
import com.breckneck.deptbook.domain.util.DebtReminderPolicy
import com.breckneck.deptbook.domain.util.RepaymentPolicy
import database.AppDataBase
import database.ReminderRestoreHook
import java.util.concurrent.Executors

/** All OS scheduling is serialized. The database remains the source of truth. */
class DebtReminders private constructor(private val context: Context) {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val retryPending = java.util.concurrent.atomic.AtomicBoolean()
    private val db by lazy { AppDataBase(context) }
    private val habits get() = HabitReminders.get(context)
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val prefs = context.getSharedPreferences("debt_reminder_schedule", Context.MODE_PRIVATE)
    private val observer = object : InvalidationTracker.Observer("Debt", "Human") {
        override fun onInvalidated(tables: Set<String>) { refresh() }
    }

    fun start() {
        channel()
        executor.execute { safely { db.invalidationTracker.addObserver(observer) } }
        ReminderRestoreHook.afterRestore = { synchronized(this) { safely { reconcile(clear = true) } } }
        refresh()
    }

    fun allowed(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 26 || notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun refresh(onComplete: (() -> Unit)? = null) {
        executor.execute {
            synchronized(ReminderRestoreHook.datasetLock) { safely { reconcile() } }
            onComplete?.invoke()
        }
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.due_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun alarm(id: Int, token: String? = null): PendingIntent = PendingIntent.getBroadcast(context, id,
        Intent(context, DebtReminderReceiver::class.java).apply {
            action = ACTION_DELIVER
            data = Uri.parse("simpledebt://reminder/$id")
            putExtra(EXTRA_DEBT, id)
            putExtra(EXTRA_TOKEN, token)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun repeatIntent(id: Int, token: String, name: String): PendingIntent =
        PendingIntent.getBroadcast(context, id, Intent(context, DebtReminderReceiver::class.java).apply {
            action = name
            data = Uri.parse("simpledebt://action/${habits.bookId}/$id/$token")
            putExtra(EXTRA_DEBT, id)
            putExtra(EXTRA_TOKEN, token)
        }, PendingIntent.FLAG_IMMUTABLE)

    private fun forget(id: Int) {
        prefs.getString("repeatToken-$id", null)?.let { alarms.cancel(repeatIntent(id, it, REPEAT)) }
        prefs.edit().remove("repeatToken-$id").remove("repeatAt-$id").remove("visible-$id").commit()
    }

    private fun cancel(id: Int) {
        forget(id)
        val pending = alarm(id)
        alarms.cancel(pending)
        pending.cancel()
        notifications.cancel(TAG, id)
    }

    @Synchronized
    internal fun reconcile(clear: Boolean = false, now: Long = System.currentTimeMillis()) {
        channel()
        db.runInTransaction {
            val history = db.appDao().getAllDebts().map { habits.effective(it.toDomain()) }
            val known = prefs.getStringSet("ids", emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            // Debts without configured reminders need no OS calls unless they were scheduled before.
            val rows = history.filter { it.repaymentOfId == null && it.reminderToken != null }
            val ids = rows.map { it.id }.toSet()
            (if (clear) known + ids else known - ids).forEach(::cancel)
            rows.forEach { stored ->
                safely {
                    val remembered = stored.reminderToken?.let { prefs.getBoolean("sent-${stored.id}-$it", false) } == true
                    val row = if (remembered && !stored.reminderDelivered) stored.copy(reminderDelivered = true) else stored
                    if (row != stored) db.appDao().getAllDebts().firstOrNull { it.id == row.id }?.let {
                        db.appDao().updateDebt(it.copy(reminderDelivered = true, reminderMinute = row.reminderMinute, reminderToken = row.reminderToken))
                    }
                    if (prefs.getString("repeatToken-${row.id}", null)?.let { it != row.reminderToken } == true) forget(row.id)
                    val next = DebtReminderPolicy.next(row, history, now)
                    if (next != null && allowed()) {
                        // A changed token also clears an obsolete already shown notification.
                        if (prefs.getString("token-${row.id}", null) != row.reminderToken) notifications.cancel(TAG, row.id)
                        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm(row.id, row.reminderToken))
                        prefs.edit().putString("token-${row.id}", row.reminderToken).apply()
                    } else if (row.reminderDelivered && row.reminderToken != null &&
                        RepaymentPolicy.remaining(row, history).signum() > 0 && !clear) {
                        val at = prefs.getLong("repeatAt-${row.id}", 0)
                        if (at != 0L && allowed()) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at,
                            repeatIntent(row.id, checkNotNull(row.reminderToken), REPEAT))
                        // Preserve a delivered notification until read, disabled, deleted or settled.
                        val pending = alarm(row.id, row.reminderToken)
                        alarms.cancel(pending)
                        pending.cancel()
                    } else cancel(row.id)
                }
            }
            prefs.edit().putStringSet("ids", ids.map { it.toString() }.toSet()).commit()
        }
    }

    internal fun publishedDays() = prefs.getStringSet("days", null).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    fun deliver(id: Int, token: String?, done: () -> Unit) {
        executor.execute {
            try { synchronized(ReminderRestoreHook.datasetLock) { safely { deliverNow(id, token) } } }
            finally { done() }
        }
    }

    @Synchronized
    internal fun deliverNow(id: Int, token: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (token == null || !allowed() || prefs.getBoolean("sent-$id-$token", false)) return false
        val claimed = db.runInTransaction<Boolean> {
            val dao = db.appDao()
            val history = dao.getAllDebts()
            val stored = history.firstOrNull { it.id == id } ?: return@runInTransaction false
            val rule = habits.effective(stored.toDomain())
            val row = stored.copy(reminderMinute = rule.reminderMinute, reminderToken = rule.reminderToken)
            if (row.reminderToken != token || row.reminderDelivered || row.dueDay == null ||
                row.reminderMinute == null || row.dueDay!! < DebtReminderPolicy.today(now) ||
                DebtReminderPolicy.trigger(row.dueDay!!, row.reminderMinute!!) > now ||
                RepaymentPolicy.remaining(row.toDomain(), history.map { it.toDomain() }).signum() <= 0)
                return@runInTransaction false
            dao.updateDebt(row.copy(reminderDelivered = true))
            true
        }
        if (!claimed) return false
        val known = prefs.getStringSet("ids", emptySet()).orEmpty()
        if (!prefs.edit().putStringSet("ids", known + id.toString()).putBoolean("sent-$id-$token", true).commit()) return false
        publish(id, token, now)
        return true
    }

    internal fun respond(intent: Intent, done: () -> Unit) = executor.execute {
        try {
            synchronized(ReminderRestoreHook.datasetLock) {
                safely { handleAction(intent) }
            }
        } finally { done() }
    }

    private fun handleAction(intent: Intent) {
        if (intent.data?.pathSegments?.firstOrNull() != habits.bookId) return
        val id = intent.getIntExtra(EXTRA_DEBT, -1)
        val token = prefs.getString("repeatToken-$id", null) ?: return
        val key = intent.getStringExtra(EXTRA_TOKEN) ?: return
        val now = System.currentTimeMillis()
        if (intent.action == SNOOZE && prefs.getString("visible-$id", null) == key) {
            if (!prefs.edit().remove("visible-$id").putLong("repeatAt-$id", now + 3_600_000).commit()) return
            reminderAnalytics.event(ReminderEvent.SNOOZE, Scenario.DEBT_DUE)
            notifications.cancel(TAG, id)
            reconcile()
            habits.refresh()
        } else if (intent.action == REPEAT && key == token) {
            val at = prefs.getLong("repeatAt-$id", 0)
            if (at == 0L || now < at || !prefs.edit().remove("repeatAt-$id").commit()) return
            if (DebtReminderPolicy.today(at) == DebtReminderPolicy.today(now)) publish(id, token, now)
        }
    }

    internal fun repeatDays(cal: com.breckneck.deptbook.domain.reminders.ReminderCalendar) =
        prefs.getStringSet("ids", null).orEmpty().mapNotNull { id ->
            prefs.getLong("repeatAt-$id", 0).takeIf { it > 0 }?.let(cal::day)
        }.toSet()

    private fun publish(id: Int, token: String, now: Long) {
        db.runInTransaction {
            val history = db.appDao().getAllDebts().map { habits.effective(it.toDomain()) }
            val row = history.firstOrNull { it.id == id }
            if (row != null && row.reminderToken == token && row.reminderDelivered &&
                RepaymentPolicy.remaining(row, history).signum() > 0 && allowed()) {
                val key = java.util.UUID.randomUUID().toString()
                notifications.notify(TAG, id, NotificationCompat.Builder(context, CHANNEL)
                    .addAction(R.drawable.ic_reminder, context.getString(R.string.snooze_hour), repeatIntent(id, key, SNOOZE))
                    .setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle(context.getString(R.string.due_notification_title))
                    .setContentText(context.getString(R.string.due_notification_text))
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setContentIntent(openDebt(id, token)).setAutoCancel(true).build())
                reminderAnalytics.event(ReminderEvent.PUBLISHED, Scenario.DEBT_DUE, section = ReminderSection.DEBTS)
                val day = com.breckneck.deptbook.domain.reminders.ReminderCalendar(java.util.TimeZone.getDefault()).day(now)
                prefs.edit().putString("visible-$id", key).putString("repeatToken-$id", token).putStringSet("days", (publishedDays() + day).sorted().takeLast(36).map { it.toString() }.toSet()).commit()
            }
        }
    }

    internal fun openDebt(id: Int, token: String? = null): PendingIntent = PendingIntent.getActivity(context, id,
        Intent(context, ReminderEntryActivity::class.java).apply {
            action = ACTION_OPEN
            data = Uri.parse("simpledebt://debt/${HabitReminders.get(context).bookId}/$id/$token")
            putExtra(EXTRA_TOKEN, token)
            putExtra(EXTRA_DEBT, id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun safely(block: () -> Unit) {
        try { block() } catch (error: Exception) {
            Log.w("DebtReminders", "Could not update reminder schedule", error)
            if (retryPending.compareAndSet(false, true)) executor.schedule({
                retryPending.set(false)
                refresh()
            }, 60, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    companion object {
        const val SNOOZE = "com.breckneck.debtbook.DEBT_SNOOZE"
        const val REPEAT = "com.breckneck.debtbook.DEBT_REPEAT"
        const val CHANNEL = "personal_debt_reminders"
        const val TAG = "personal-debt"
        const val EXTRA_DEBT = "reminderDebtId"
        const val EXTRA_TOKEN = "reminderToken"
        const val ACTION_DELIVER = "com.breckneck.debtbook.REMIND_DEBT"
        const val ACTION_OPEN = "com.breckneck.debtbook.OPEN_DEBT"
        @Volatile private var instance: DebtReminders? = null
        fun get(context: Context): DebtReminders = instance ?: synchronized(this) {
            instance ?: DebtReminders(context.applicationContext).also { instance = it }
        }
    }
}
