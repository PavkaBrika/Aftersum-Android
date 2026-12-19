package com.breckneck.debtbook.core.subscription

/** Release binds only PlusApi. Each billing source owns a separate local lease. */
internal interface PlusBilling {
    val origin: String
    fun catalog(): PlusStatus
    fun status(code: String, restore: Boolean = false, replace: String? = null): PlusStatus
    fun cancel(code: String): PlusStatus
    suspend fun checkout(code: String, offer: PlusOffer, key: String, source: String): PlusResponse
}
