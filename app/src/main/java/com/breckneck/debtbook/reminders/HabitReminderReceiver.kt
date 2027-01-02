package com.breckneck.debtbook.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

internal class HabitReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as? com.breckneck.debtbook.app.App)?.startReminders()
        val pending = goAsync()
        val reminders = HabitReminders.get(context)
        if (intent.action == HabitReminders.SNOOZE || intent.action == HabitReminders.REPEAT) {
            reminders.respond(intent.data?.lastPathSegment, checkNotNull(intent.action), pending::finish)
        } else if (intent.action == HabitReminders.DELIVER) {
            reminders.deliver(intent.data?.lastPathSegment, pending::finish)
        } else reminders.refresh(rebase = true, done = pending::finish)
    }
}
