package com.breckneck.debtbook.reminders

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.reminders.DebtReminders
import com.breckneck.debtbook.debt.reminders.ReminderEntryActivity
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import com.breckneck.deptbook.domain.reminders.ReminderKind
import database.AppDataBase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

private const val TAG = "dev-reminder"
private const val DELAY = 15_000L

internal fun Context.previewAllowed(channel: String) =
    NotificationManagerCompat.from(this).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 26 || getSystemService(NotificationManager::class.java)
            .getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE)

// Resolve again after PIN. Deleted or completed goals must not open stale details.
internal fun Context.previewGoalIds(token: String?): List<Int> {
    if (token?.startsWith("$TAG-") != true) return emptyList()
    val ids = token.removePrefix("$TAG-").split(',').mapNotNull(String::toIntOrNull)
    if (ids.isEmpty()) return emptyList()
    return AppDataBase(this).appDao().getAllGoals().filter { it.id in ids && it.savedSum < it.sum }.map { it.id }
}

/** Test timers survive leaving the screen, but intentionally stop with the debug process. */
internal object ReminderPreviews {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = mutableMapOf<Int, Job>()
    val pending = MutableStateFlow(0)

    fun clear(context: Context) {
        jobs.values.toList().forEach { it.cancel() }
        jobs.clear()
        pending.value = 0
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.tag == TAG }.forEach { manager.cancel(TAG, it.id) }
    }

    fun send(context: Context, case: PreviewCase, alternate: Boolean, delayed: Boolean, original: Intent? = null) {
        val app = context.applicationContext
        val book = original?.getStringExtra("book") ?: HabitReminders.get(app).bookId
        val id = case.ordinal * 2 + if (alternate) 1 else 0
        val manager = app.getSystemService(NotificationManager::class.java)
        jobs.remove(id)?.cancel()
        if (original != null) manager.cancel(TAG, id)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (delayed) delay(DELAY)
                val open = withContext(Dispatchers.IO) {
                    if (case.pause && case.simulatePause(alternate) == null) return@withContext null
                    openIntent(app, case, book, original)
                }
                when {
                    book != HabitReminders.get(app).bookId -> return@launch
                    !app.previewAllowed(case.channel) -> app.message(R.string.dev_blocked)
                    open == null -> app.message(R.string.dev_preview_failed)
                    original != null && original.getIntArrayExtra("goals")?.isNotEmpty() == true &&
                        open.getIntArrayExtra("goals")?.isEmpty() == true -> app.message(R.string.dev_goal_cancel)
                    original != null && original.getIntExtra(DebtReminders.EXTRA_DEBT, -1) > 0 &&
                        open.getIntExtra(DebtReminders.EXTRA_DEBT, -1) < 0 -> app.message(R.string.dev_debt_cancel)
                    else -> post(app, case, alternate, id, open)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w(TAG, "Preview failed", failure)
                app.message(R.string.dev_preview_failed)
            } finally {
                if (jobs[id] == coroutineContext.job) jobs.remove(id)
                pending.value = jobs.size
            }
        }
        jobs[id] = job
        pending.value = jobs.size
        job.start()
        if (delayed) app.message(R.string.dev_queued)
    }

    private fun openIntent(app: Context, case: PreviewCase, book: String, original: Intent?): Intent {
        val dao = AppDataBase(app).appDao()
        val goals = if (case.kind == ReminderKind.GOAL) {
            val selected = original?.getIntArrayExtra("goals")
            dao.getAllGoals().filter { it.savedSum < it.sum && (selected == null || it.id in selected) }
                .map { it.id }.sorted().take(if (case == PreviewCase.GROUP) 2 else 1)
        } else emptyList()
        val debt = if (case == PreviewCase.DEBT) {
            val selected = original?.getIntExtra(DebtReminders.EXTRA_DEBT, -1)
            dao.getAllDebts().groupBy { it.idHuman }.values.flatMap { rows ->
                PersonDebtHistory.from(rows.map { it.toDomain() }).openLoans.map { it.original }
            }.filter { selected == null || selected == it.id }.minByOrNull { it.id }
        } else null
        return Intent(app, ReminderEntryActivity::class.java).apply {
            action = if (debt == null) HabitReminders.OPEN else DebtReminders.ACTION_OPEN
            data = "aftersum://preview/$book/${UUID.randomUUID()}/$TAG-${goals.joinToString(",")}".toUri()
            putExtra(HabitReminders.EXTRA_KIND, case.kind.name)
            putExtra(HabitReminders.EXTRA_PAUSE, case.pause)
            putExtra(DebtReminders.EXTRA_DEBT, debt?.id ?: -1)
            putExtra("goals", goals.toIntArray())
            putExtra("repeat", original != null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @SuppressLint("MissingPermission") // Checked after the timer, immediately before posting.
    private fun post(app: Context, case: PreviewCase, alternate: Boolean, id: Int, open: Intent) {
        val tap = PendingIntent.getActivity(app, id, open, PendingIntent.FLAG_IMMUTABLE)
        val repeat = if (case.pause) null else PendingIntent.getBroadcast(app, id,
            Intent(app, PreviewSnoozeReceiver::class.java).apply {
                data = open.data
                putExtras(open)
                putExtra("book", open.data?.pathSegments?.first())
                putExtra("case", case.name)
                putExtra("alternate", alternate)
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        val copy = if (case == PreviewCase.GROUP && open.getIntArrayExtra("goals")?.size == 1 &&
            open.getBooleanExtra("repeat", false)) HabitReminderCopy.SCHEDULED_GOAL.text(false) else case.text(alternate)
        app.getSystemService(NotificationManager::class.java).notify(TAG, id, app.reminderNotification(
            case.channel, copy, tap, repeat, R.string.dev_snooze,
            expense = if (case.kind == ReminderKind.FINANCE && !case.pause) app.expenseAction(open) else null,
        ))
    }

    private fun Context.message(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}

class PreviewSnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val case = PreviewCase.entries.find { it.name == intent.getStringExtra("case") } ?: return
        if (intent.getStringExtra("book") != HabitReminders.get(context).bookId) return
        ReminderPreviews.send(context, case, intent.getBooleanExtra("alternate", false), true, intent)
    }
}
