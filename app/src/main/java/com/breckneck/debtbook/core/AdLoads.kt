package com.breckneck.debtbook.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread only. No callback here can start a presentation. */
internal class AdLoads(
    private val scope: CoroutineScope,
    private val analytics: AdAnalytics,
    private val format: AdFormat,
    private val allowed: () -> Boolean,
    private val load: (Request) -> Unit,
) {
    private val delays = longArrayOf(5_000, 15_000, 30_000)
    private var foreground = false
    private var timer: Job? = null
    private var queued: Int? = null
    private var active: Request? = null
    val busy get() = active != null || queued != null || timer != null
    val waiting get() = timer != null || queued != null

    fun foreground(visible: Boolean) {
        foreground = visible
        if (visible) queued?.let(::start)
    }

    fun request() {
        if (!busy) start(0)
    }

    private fun start(attempt: Int) {
        queued = null
        if (!allowed()) return
        if (!foreground) {
            queued = attempt
            return
        }
        val request = Request(attempt)
        active = request
        analytics.requested(format, attempt)
        try {
            load(request)
        } catch (_: RuntimeException) {
            request.failed(null)
        }
    }

    fun cancel() {
        active = null
        queued = null
        timer?.cancel()
        timer = null
    }

    inner class Request(private val attempt: Int) {
        fun loaded(): Boolean {
            if (active !== this) return false
            active = null
            if (!allowed()) return false
            analytics.loaded(format, attempt)
            return true
        }

        fun failed(code: Int?) {
            if (active !== this) return
            active = null
            if (!allowed()) return
            val retry = attempt < delays.size
            analytics.failed(format, attempt, code, retry)
            if (retry) timer = scope.launch {
                delay(delays[attempt])
                timer = null
                start(attempt + 1)
            }
        }
    }
}
