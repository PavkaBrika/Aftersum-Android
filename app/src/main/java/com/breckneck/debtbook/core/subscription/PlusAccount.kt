package com.breckneck.debtbook.core.subscription

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** All access changes go through the server, including restoration and refunds.
 * Recovery keys stay outside both Android backup and the financial ledger. */
@Singleton
internal class PlusAccount @Inject constructor(
    @ApplicationContext context: Context,
    private val api: PlusBilling,
) : SubscriptionAccess {
    private data class Local(
        val code: String,
        val lease: PlusLease? = null,
        val pending: Boolean = false,
        val renewing: Boolean = false,
        val requestId: String? = null,
        val blocked: Boolean = false,
    )

    private val file = AtomicFile(File(context.noBackupFilesDir, "aftersum-plus.json"))
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // A disabled build leaves any earlier account untouched, including a demo lease.
    @Volatile private var local = if (api.origin.isNotBlank()) read() else null
    private var expiry: Job? = null
    private val latest = MutableStateFlow<PlusStatus?>(null)
    val status = latest.asStateFlow()
    private val active = MutableStateFlow(false)
    override val isActive = active.asStateFlow()
    val configured get() = api.origin.isNotBlank()
    val validUntil get() = local?.lease?.validUntil ?: 0L
    val hasPending get() = local?.pending == true
    val recoveryCode get() = local?.takeIf { it.pending || it.lease != null || it.blocked }?.code?.displayCode()
    private var lastRefresh = 0L

    init {
        publish()
    }

    private fun publish() {
        expiry?.cancel()
        val left = local?.lease?.remaining(System.currentTimeMillis(), SystemClock.elapsedRealtime()) ?: 0L
        active.value = left > 0
        if (left > 0) expiry = scope.launch {
            delay(left)
            mutex.withLock {
                // publish() cancels the previous timer. Do not cancel our own refresh.
                if (expiry !== coroutineContext[Job]) return@launch
                expiry = null
                publish()
            }
            refreshSaved(force = true)
        }
    }

    /** Re-check stale purchases on foreground. Do not contact billing on
     * behalf of users who have never started a checkout or restored a code. */
    suspend fun refreshSaved(force: Boolean = false) {
        if (!configured || local == null) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                publish()
                val saved = local ?: return@withLock
                val elapsed = SystemClock.elapsedRealtime()
                if (!force && lastRefresh != 0L && elapsed - lastRefresh < (if (saved.pending) 5_000L else 60_000L))
                    return@withLock
                try {
                    apply(saved.code, api.status(saved.code))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A transport failure is never proof of a refund or renewal.
                }
            }
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = local
            if (saved == null) return@withLock api.catalog()
            val result = api.status(saved.code)
            apply(saved.code, result)
            result
        }
    }

    suspend fun checkout(offer: PlusOffer, source: String): PlusResponse = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(configured)
            val saved = local ?: Local(randomKey())
            val key = saved.requestId ?: randomKey()
            // Persist first. Killing the process after the POST must not lose
            // the ability to check the invoice or cause a second payment.
            save(saved.copy(requestId = key, pending = true))
            val response = api.checkout(saved.code, offer, key, source)
            apply(saved.code, response.status)
            response
        }
    }

    suspend fun cancel(): PlusStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saved = requireNotNull(local)
            api.cancel(saved.code).also { apply(saved.code, it) }
        }
    }

    suspend fun restore(input: String, replace: String? = null): PlusStatus? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val code = parseCode(input) ?: return@withLock null
            val saved = local
            if (saved != null && saved.code != code && (saved.pending || saved.renewing || active.value))
                return@withLock null
            val result = api.status(code, restore = true, replace = replace)
            if (result.lastInvoice == null && result.pending == null) return@withLock null
            apply(code, result)
            result
        }
    }

    private fun apply(code: String, status: PlusStatus) {
        val lease = if (status.validUntil > 0 && !status.blocked) PlusLease(
            status.now, status.validUntil, System.currentTimeMillis(), SystemClock.elapsedRealtime(),
        ) else null
        val key = local?.takeIf { it.code == code && status.pending != null }?.requestId
        save(Local(code, lease, status.pending != null, status.renewing, key, status.blocked))
        lastRefresh = SystemClock.elapsedRealtime()
        publish()
        latest.value = status
    }

    private fun read(): Local? = try {
        val json = JSONObject(file.readFully().toString(Charsets.UTF_8))
        val code = parseCode(json.getString("code"))
        if (json.getString("origin") != api.origin || code == null) null else Local(
            code, if (json.has("until")) PlusLease(json.getLong("server"), json.getLong("until"),
                json.getLong("wall"), json.getLong("elapsed")) else null,
            json.optBoolean("pending"), json.optBoolean("renewing"), parseCode(json.optString("request")),
            json.optBoolean("blocked"),
        )
    } catch (_: Exception) {
        null
    }

    private fun save(value: Local) {
        val data = JSONObject().put("origin", api.origin).put("code", value.code)
            .put("pending", value.pending).put("renewing", value.renewing).put("request", value.requestId)
            .put("blocked", value.blocked)
        value.lease?.let {
            data.put("server", it.serverTime).put("until", it.validUntil).put("wall", it.wallTime).put("elapsed", it.elapsed)
        }
        val stream = file.startWrite()
        try {
            stream.write(data.toString().toByteArray())
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        local = value
    }
}
