package com.breckneck.debtbook.core

/** Applies the process limit after a saved form closes. */
internal class InterstitialPolicy {
    private var attempts = 0
    private var showing = false

    fun tryStart(actionCount: Int): Boolean {
        if (gate(actionCount) != InterstitialGate.Ready) return false
        showing = true
        attempts++
        return true
    }

    fun gate(actionCount: Int): InterstitialGate = when {
        showing -> InterstitialGate.Showing
        attempts >= 4 -> InterstitialGate.SessionLimit
        actionCount < ACTIONS_REQUIRED -> InterstitialGate.ActionsRemaining(ACTIONS_REQUIRED - actionCount)
        else -> InterstitialGate.Ready
    }

    fun finish() { showing = false }

    companion object { const val ACTIONS_REQUIRED = 20 }
}

internal sealed interface InterstitialGate {
    data object Ready : InterstitialGate
    data object Showing : InterstitialGate
    data object SessionLimit : InterstitialGate
    data class ActionsRemaining(val count: Int) : InterstitialGate
}
