package com.breckneck.debtbook.debt.reminders

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.appcompat.app.AppCompatActivity
import com.breckneck.debtbook.auth.ActivityAuthGate
import com.breckneck.debtbook.auth.AuthSession
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.enableBubbleEdgeToEdge
import com.breckneck.debtbook.reminders.HabitReminders
import com.breckneck.deptbook.domain.usecase.Settings.GetPINCodeEnabled
import com.breckneck.deptbook.domain.usecase.Settings.GetPinLockDelay
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject

/** Authenticate in a separate task so each notification reaches the existing main task after PIN. */
@AndroidEntryPoint
class ReminderEntryActivity : AppCompatActivity() {
    @Inject lateinit var pinEnabled: GetPINCodeEnabled
    @Inject lateinit var lockDelay: GetPinLockDelay
    private val gate = ActivityAuthGate(this, { pinEnabled.execute() }, { lockDelay.execute().millis })
    private var forwarded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBubbleEdgeToEdge()
        gate.onCreate(savedInstanceState)
    }
    override fun onStart() { super.onStart(); gate.onStart() }
    override fun onStop() { if (!forwarded) gate.onStop(); super.onStop() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); gate.onSaveInstanceState(outState) }
    override fun onResume() {
        super.onResume()
        if (!forwarded && AuthSession.canAccess(pinEnabled.execute(), SystemClock.elapsedRealtime(), lockDelay.execute().millis)) {
            forwarded = true
            if (intent.data?.pathSegments?.firstOrNull() != HabitReminders.get(this).bookId) {
                finish()
                return
            }
            startActivity(Intent(this, MainActivity::class.java).apply {
                action = intent.action
                putExtra("reminderBook", intent.data?.pathSegments?.firstOrNull())
                putExtra(DebtReminders.EXTRA_TOKEN, intent.getStringExtra(DebtReminders.EXTRA_TOKEN))
                putExtra(MainActivity.REMINDER_REQUEST, UUID.randomUUID().toString())
                if (action == HabitReminders.OPEN || action == HabitReminders.ADD_EXPENSE) {
                    putExtra(HabitReminders.ADD_EXPENSE, action == HabitReminders.ADD_EXPENSE)
                    action = HabitReminders.OPEN
                    putExtra("delivery", intent.data?.lastPathSegment)
                    putExtra(HabitReminders.EXTRA_KIND, intent.getStringExtra(HabitReminders.EXTRA_KIND))
                    putExtra(HabitReminders.EXTRA_GOAL, intent.getIntExtra(HabitReminders.EXTRA_GOAL, 0))
                    putExtra(HabitReminders.EXTRA_PAUSE, intent.getBooleanExtra(HabitReminders.EXTRA_PAUSE, false))
                } else {
                    action = DebtReminders.ACTION_OPEN
                    putExtra(DebtReminders.EXTRA_DEBT, intent.getIntExtra(DebtReminders.EXTRA_DEBT, -1))
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
            finish()
        }
    }
}
