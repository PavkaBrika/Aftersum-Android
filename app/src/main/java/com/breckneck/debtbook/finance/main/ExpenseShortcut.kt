package com.breckneck.debtbook.finance.main

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import com.breckneck.debtbook.R
import com.breckneck.debtbook.auth.AuthorizationActivity
import com.breckneck.debtbook.core.planning.PlanEvents

internal object ExpenseShortcut {
    const val ACTION = "com.breckneck.debtbook.action.NEW_EXPENSE"
    const val ID = "aftersum_expense"

    /** Date, currency and the current draft are resolved only after authentication. */
    fun intent(context: Context) = Intent(context, AuthorizationActivity::class.java)
        .setAction(ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun supported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            context.getSystemService(ShortcutManager::class.java)?.isRequestPinShortcutSupported == true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun request(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val sent = try {
            val manager = context.getSystemService(ShortcutManager::class.java)
            val shortcut = ShortcutInfo.Builder(context, ID)
                .setShortLabel(context.getString(R.string.expense_shortcut))
                .setIcon(Icon.createWithResource(context, R.drawable.ic_shortcut_expense))
                .setIntent(intent(context))
                .build()
            val callback = PendingIntent.getBroadcast(context, 0,
                Intent(context, ExpenseShortcutPinned::class.java),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)
            manager?.requestPinShortcut(shortcut, callback.intentSender) == true
        } catch (_: RuntimeException) {
            false
        }
        if (!sent) Toast.makeText(context, R.string.expense_shortcut_unavailable, Toast.LENGTH_LONG).show()
    }

    fun resumeDraft(context: Context) {
        Toast.makeText(context, R.string.expense_shortcut_continue, Toast.LENGTH_LONG).show()
        PlanEvents.expenseShortcutOpened(continued = true)
    }
}

/** Only the system's success callback counts as pinning the shortcut. */
class ExpenseShortcutPinned : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PlanEvents.expenseShortcutPinned()
}
