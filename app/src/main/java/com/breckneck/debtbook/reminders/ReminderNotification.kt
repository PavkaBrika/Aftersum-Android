package com.breckneck.debtbook.reminders

import androidx.core.content.ContextCompat
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.breckneck.debtbook.R
import com.breckneck.debtbook.debt.reminders.DebtReminders

internal val debtDueCopy = ReminderCopy(R.string.due_today_notification_title, R.string.due_notification_text)

internal fun Context.expenseAction(open: Intent) = PendingIntent.getActivity(
    this, 0, Intent(open).setAction(HabitReminders.ADD_EXPENSE), PendingIntent.FLAG_IMMUTABLE,
)

internal fun Context.reminderNotification(
    channel: String,
    copy: ReminderCopy,
    open: PendingIntent,
    snooze: PendingIntent?,
    snoozeLabel: Int = R.string.snooze_hour,
    expense: PendingIntent? = null,
): Notification {
    val localized = ContextCompat.getContextForLanguage(this)
    val body = localized.getString(copy.body)
    return NotificationCompat.Builder(localized, channel)
        .setSmallIcon(R.drawable.ic_reminder)
        .setContentTitle(localized.getString(copy.title))
        .setContentText(body)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setAutoCancel(true)
        .setContentIntent(open)
        .apply {
            if (channel != DebtReminders.CHANNEL) {
                setOnlyAlertOnce(true)
                setStyle(NotificationCompat.BigTextStyle().bigText(body))
            }
            if (expense != null) addAction(R.drawable.ic_reminder, localized.getString(R.string.finance_add_expense), expense)
            if (snooze != null) addAction(R.drawable.ic_reminder, localized.getString(snoozeLabel), snooze)
        }
        .build()
}
