package com.breckneck.debtbook.core

/** Applies the process limit after a saved form closes. */
internal class InterstitialPolicy {
    private var attempts = 0
    private var showing = false

    fun tryStart(savedRecords: Int): Boolean {
        if (gate(savedRecords) != InterstitialGate.Ready) return false
        showing = true
        attempts++
        return true
    }

    fun gate(savedRecords: Int): InterstitialGate = when {
        showing -> InterstitialGate.Showing
        attempts >= 4 -> InterstitialGate.SessionLimit
        savedRecords < SAVES_REQUIRED -> InterstitialGate.SavesRemaining(SAVES_REQUIRED - savedRecords)
        else -> InterstitialGate.Ready
    }

    fun finish() { showing = false }

    companion object { const val SAVES_REQUIRED = 10 }
}

internal sealed interface InterstitialGate {
    data object Ready : InterstitialGate
    data object Showing : InterstitialGate
    data object SessionLimit : InterstitialGate
    data class SavesRemaining(val count: Int) : InterstitialGate
}
