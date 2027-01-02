package com.breckneck.debtbook.finance.bank

import android.app.Notification
import android.os.Build
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.breckneck.deptbook.domain.bank.PushParser
import com.breckneck.deptbook.domain.bank.bankKey
import com.breckneck.deptbook.domain.bank.propose
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** No persistent work queue: only a selected app's sanitized proposals can cross into Room. */
class BankAlertService : NotificationListenerService() {
    private data class Pending(val generation: Long, val epoch: String, val source: PushSource, val alert: StatusBarNotification)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = Channel<Pending>(16)
    private val generation = AtomicLong()
    private val dropped = AtomicBoolean()
    private val dao by lazy { AppDataBase(applicationContext).bankDao() }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            while (isActive) {
                delay(60_000)
                PushSources.expireExamples(System.currentTimeMillis())
            }
        }
        scope.launch {
            for (event in pending) {
                try {
                    process(event)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    dropped.set(true)
                }
                if (dropped.getAndSet(false)) markGap()
            }
        }
    }

    override fun onListenerConnected() {
        // Duplicate connected callbacks must invalidate the previous queue without disabling intake.
        disconnect()
        val token = generation.incrementAndGet()
        scope.launch {
            try {
                val state = PushSources.load(applicationContext, dao.epoch())
                if (state.sources.none { it.enabled } || generation.get() != token || !hasBankAccess()) return@launch
                // Android cannot replay removed alerts after an outage or a process restart.
                if (state.sources.any { it.last != 0L }) markGap()
                activeNotifications?.forEach { enqueue(it, token) }
            } catch (_: Exception) {
                markGap()
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = enqueue(sbn, generation.get())

    private fun enqueue(sbn: StatusBarNotification, token: Long) {
        // Check allowlist before touching extras, including during active-notification recovery.
        if (token % 2L == 0L || sbn.user != Process.myUserHandle() || sbn.packageName == packageName) return
        val state = PushSources.state.value
        val source = state.source(sbn.packageName) ?: return
        if (!source.enabled || sbn.postTime < source.since) return
        if (Build.VERSION.SDK_INT >= 29 && sbn.opPkg != source.pkg) return
        val note = sbn.notification ?: return
        if (note.flags and Notification.FLAG_GROUP_SUMMARY != 0 ||
            note.category in setOf(Notification.CATEGORY_EMAIL, Notification.CATEGORY_MESSAGE, Notification.CATEGORY_CALL,
                Notification.CATEGORY_PROMO, Notification.CATEGORY_SOCIAL, Notification.CATEGORY_SERVICE)) return
        if (!pending.trySend(Pending(token, state.epoch, source, sbn)).isSuccess) dropped.set(true)
    }

    private fun allowed(event: Pending): Boolean {
        val state = PushSources.state.value
        val source = state.source(event.source.pkg) ?: return false
        return generation.get() == event.generation && state.epoch == event.epoch &&
            source.enabled && source.since == event.source.since && source.signer == event.source.signer &&
            source.account == event.source.account && source.rules == event.source.rules && hasBankAccess()
    }

    private suspend fun process(event: Pending) {
        if (!allowed(event) || event.epoch != dao.epoch()) return
        val source = event.source
        val app = bankApp(source.pkg)
        if (app == null || app.signer != source.signer) {
            PushSources.update(applicationContext, event.epoch) { state ->
                state.copy(gap = true, sources = state.sources.map {
                    if (it.pkg == source.pkg && it.since == source.since) it.copy(enabled = false) else it
                })
            }
            return
        }
        val account = dao.accounts().singleOrNull { it.id == source.account && !it.hidden } ?: return
        val notification = event.alert.notification
        if (Build.VERSION.SDK_INT >= 26 && blockedChannel.containsMatchIn(notification.channelId.orEmpty())) return
        if (!allowed(event)) return
        val extras = notification.extras ?: return
        val parts = buildList {
            for (field in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)) {
                extras.getCharSequence(field)?.let { if (it.length > 2048) return else add(it.toString()) }
            }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.let { lines ->
                if (lines.size > 12 || lines.any { it.length > 2048 }) return
                lines.forEach { add(it.toString()) }
            }
        }
        if (parts.none { part -> part.any(Char::isDigit) }) {
            markGap()
            return
        }
        val sample = PushParser.parse(parts, account.currency) ?: return
        if (!allowed(event)) return
        val key = bankKey(source.pkg, event.alert.key)
        val posted = event.alert.postTime
        val facts = sample.values.joinToString("|") { "${it.anchor}:${it.amount.toPlainString()}:${it.currency}" }
        val delivery = bankKey(key, posted.toString(), sample.structure, facts, sample.day.orEmpty(), sample.card.orEmpty())
        val live = LiveExample(sample, key, posted)
        val current = PushSources.state.value.source(source.pkg) ?: return
        // Reusing an Android key is not a bank identifier. An update may change the amount.
        val proposal = sample.propose(account, LedgerDate.fromDate(Date(posted)), source.rules, app.verifiedFor(account) && key !in current.recentKeys)
        if (proposal != null) {
            BankLedger(applicationContext).receive(
                account.id, delivery, proposal.row, proposal.automaticCategory, event.epoch, expectedAccount = account,
            ) { allowed(event) }
        }
        PushSources.update(applicationContext, event.epoch) { state ->
            if (!allowed(event)) return@update state
            state.copy(sources = state.sources.map {
                if (it.pkg != source.pkg) it else it.copy(
                    last = maxOf(it.last, posted), recentKeys = (listOf(key) + it.recentKeys).distinct().take(64),
                )
            })
        }
        if (allowed(event)) PushSources.show(source, live)
    }

    private fun markGap() {
        val state = PushSources.state.value
        if (state.sources.isNotEmpty()) runCatching {
            PushSources.update(applicationContext, state.epoch) { it.copy(gap = true) }
        }
    }

    override fun onListenerDisconnected() {
        disconnect()
        scope.launch { markGap() }
    }

    private fun disconnect() {
        if (generation.get() % 2L == 1L) generation.incrementAndGet()
        PushSources.clearExamples()
    }

    override fun onDestroy() {
        disconnect()
        pending.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        val blockedChannel = Regex("otp|code|login|auth|promo|marketing|advert|support|chat|security", RegexOption.IGNORE_CASE)
    }
}
