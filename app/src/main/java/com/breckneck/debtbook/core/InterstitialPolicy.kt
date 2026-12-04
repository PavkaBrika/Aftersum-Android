package com.breckneck.debtbook.core

/** Process-session limits. Only an explicit move between top-level tabs may call tryStart. */
class InterstitialPolicy(private val sessionStartedAt: Long) {
    private var attempts = 0
    private var lastAttemptAt = sessionStartedAt
    private var showing = false

    fun tryStart(now: Long): Boolean {
        if (gate(now) != InterstitialGate.Ready) return false
        showing = true
        attempts++
        lastAttemptAt = now
        return true
    }

    internal fun gate(now: Long): InterstitialGate = when {
        showing -> InterstitialGate.Showing
        attempts >= 2 -> InterstitialGate.SessionLimit
        now - lastAttemptAt < MIN_INTERVAL_MS ->
            InterstitialGate.Wait(MIN_INTERVAL_MS - (now - lastAttemptAt))
        else -> InterstitialGate.Ready
    }

    fun finish() { showing = false }

    companion object { const val MIN_INTERVAL_MS = 60_000L }
}

internal sealed interface InterstitialGate {
    data object Ready : InterstitialGate
    data object Showing : InterstitialGate
    data object SessionLimit : InterstitialGate
    data class Wait(val millis: Long) : InterstitialGate
}
