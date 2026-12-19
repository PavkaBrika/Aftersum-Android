package com.breckneck.debtbook.core.navigation

import kotlin.math.abs

/** Positions refer to actual records, excluding titles, dates, balances and empty cards. */
internal object InlinePlacement {
    fun people(count: Int) = if (count >= 8) 6 else null

    fun goals(count: Int) = if (count >= 4) 2 else null

    fun overview(finances: Boolean, debts: Boolean, goals: Boolean) =
        (finances && debts) || (finances && goals) || (debts && goals)

    fun finances(days: Collection<List<*>>): Int? {
        // At most the first 14 non-empty days matter, even for an all-time report.
        var total = 0
        var boundary = 0
        for (rows in days) {
            total += rows.size
            if (total >= 14) break
        }
        if (total < 12) return null
        var end = 0
        for (rows in days) {
            end += rows.size
            if (end > minOf(12, total - 2)) break
            if (end >= 8 && abs(end - 10) < abs(boundary - 10)) boundary = end
        }
        return if (boundary != 0) boundary else 10
    }
}
