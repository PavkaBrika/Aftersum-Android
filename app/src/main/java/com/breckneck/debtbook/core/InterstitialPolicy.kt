package com.breckneck.debtbook.core

/** Allows one fullscreen presentation at a time and limits successful shows per process. */
internal class InterstitialPolicy(private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime) {
    private var readyAt = 0L
    val atLimit get() = shows >= MAX_SHOWS
    private var shows = 0
    private var activeAttempt: Attempt? = null

    class Attempt(val index: Int) {
        internal var impression = false
        internal var counted = false
    }

    fun tryStart(actionCount: Int): Attempt? {
        if (gate(actionCount) != InterstitialGate.Ready) return null
        return Attempt(shows + 1).also { activeAttempt = it }
    }

    fun recordShow(attempt: Attempt): Boolean {
        if (activeAttempt !== attempt || attempt.counted) return false
        attempt.counted = true
        shows++
        return true
    }

    fun gate(actionCount: Int): InterstitialGate = when {
        activeAttempt != null -> InterstitialGate.Showing
        atLimit -> InterstitialGate.SessionLimit
        actionCount < ACTIONS_REQUIRED -> InterstitialGate.ActionsRemaining(ACTIONS_REQUIRED - actionCount)
        readyAt != 0L && elapsed() < readyAt -> InterstitialGate.Cooldown
        else -> InterstitialGate.Ready
    }

    fun recordImpression(attempt: Attempt): Boolean {
        if (activeAttempt !== attempt || attempt.impression) return false
        attempt.impression = true
        return true
    }

    fun finish(attempt: Attempt, dismissed: Boolean = false): Boolean {
        if (activeAttempt !== attempt) return false
        if (dismissed && attempt.counted) readyAt = elapsed() + 30_000L
        activeAttempt = null
        return true
    }

    companion object {
        const val ACTIONS_REQUIRED = 10
        private const val MAX_SHOWS = 4
    }
}

internal sealed interface InterstitialGate {
    data object Stage : InterstitialGate
    data object LowMemory : InterstitialGate
    data object Frequency : InterstitialGate
    data object QuietTime : InterstitialGate
    data object Cooldown : InterstitialGate
    data object Ready : InterstitialGate
    data object Showing : InterstitialGate
    data object SessionLimit : InterstitialGate
    data class ActionsRemaining(val count: Int) : InterstitialGate
}
