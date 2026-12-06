package com.breckneck.debtbook.core

/** Allows one fullscreen presentation at a time and limits successful shows per process. */
internal class InterstitialPolicy {
    private var shows = 0
    private var activeAttempt: Attempt? = null

    class Attempt {
        internal var counted = false
    }

    fun tryStart(actionCount: Int): Attempt? {
        if (gate(actionCount) != InterstitialGate.Ready) return null
        return Attempt().also { activeAttempt = it }
    }

    fun recordShow(attempt: Attempt): Boolean {
        if (activeAttempt !== attempt || attempt.counted) return false
        attempt.counted = true
        shows++
        return true
    }

    fun gate(actionCount: Int): InterstitialGate = when {
        activeAttempt != null -> InterstitialGate.Showing
        shows >= MAX_SHOWS -> InterstitialGate.SessionLimit
        actionCount < ACTIONS_REQUIRED -> InterstitialGate.ActionsRemaining(ACTIONS_REQUIRED - actionCount)
        else -> InterstitialGate.Ready
    }

    fun finish(attempt: Attempt): Boolean {
        if (activeAttempt !== attempt) return false
        activeAttempt = null
        return true
    }

    companion object {
        const val ACTIONS_REQUIRED = 20
        private const val MAX_SHOWS = 4
    }
}

internal sealed interface InterstitialGate {
    data object Ready : InterstitialGate
    data object Showing : InterstitialGate
    data object SessionLimit : InterstitialGate
    data class ActionsRemaining(val count: Int) : InterstitialGate
}
