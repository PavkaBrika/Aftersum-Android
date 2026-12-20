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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.auth.AuthorizationActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ExpenseShortcutState {
    UNAVAILABLE, AVAILABLE, PINNED;

    val canPin get() = this != UNAVAILABLE
}

// A different launcher may be active after returning. Keep the previous result while refreshing.
@Composable
internal fun rememberExpenseShortcut(): ExpenseShortcutState {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by rememberSaveable { mutableStateOf(ExpenseShortcutState.UNAVAILABLE) }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            state = withContext(Dispatchers.IO) { ExpenseShortcut.state(context) }
        }
    }
    return state
}

internal object ExpenseShortcut {
    const val ACTION = "com.breckneck.debtbook.action.NEW_EXPENSE"
    const val ID = "aftersum_expense"

    /** Date, currency and the current draft are resolved only after authentication. */
    fun intent(context: Context) = Intent(context, AuthorizationActivity::class.java)
        .setAction(ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun state(context: Context): ExpenseShortcutState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return ExpenseShortcutState.UNAVAILABLE
        return try {
            val manager = context.getSystemService(ShortcutManager::class.java)
            when {
                manager?.isRequestPinShortcutSupported != true -> ExpenseShortcutState.UNAVAILABLE
                // A shortcut pinned by another launcher should not prevent a fresh request.
                manager.pinnedShortcuts.any { it.id == ID } -> ExpenseShortcutState.PINNED
                else -> ExpenseShortcutState.AVAILABLE
            }
        } catch (_: RuntimeException) {
            ExpenseShortcutState.UNAVAILABLE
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
}

/** Only the system's success callback counts as pinning the shortcut. */
class ExpenseShortcutPinned : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as App).entryAnalytics.expenseShortcutPinned()
    }
}
