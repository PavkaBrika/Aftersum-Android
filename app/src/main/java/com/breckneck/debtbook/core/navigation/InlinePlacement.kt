package com.breckneck.debtbook.core.navigation

import com.breckneck.debtbook.core.AdScreen
import com.breckneck.deptbook.domain.model.DebtDomain
import kotlin.math.abs

/** Positions refer to actual records, excluding titles, dates, balances and empty cards. */
internal object InlinePlacement {
    fun people(count: Int) = if (count >= 8) 6 else null

    fun goals(count: Int) = if (count >= 4) 2 else null

    // Keep at least two 116 dp inline rows' worth of unobstructed space, plus a gap.
    fun fits(slotWidthDp: Float, windowHeightDp: Float, listHeightDp: Float) =
        slotWidthDp >= 280f && windowHeightDp >= 600f && listHeightDp >= 240f

    fun supports(screen: AdScreen) = when (screen) {
        AdScreen.Debts, AdScreen.Person, AdScreen.Finances, AdScreen.Analytics, AdScreen.Goals, AdScreen.Goal -> true
        else -> false
    }

    fun categories(count: Int) = if (count >= 6) 4 else null

    // DebtDetailsViewModel keeps each loan and all its repayments together.
    // Insert before the fourth loan only once the fifth is present.
    fun loans(rows: List<DebtDomain>): Int? {
        var loans = 0
        var boundary: Int? = null
        for ((index, row) in rows.withIndex()) {
            if (row.repaymentOfId != null) continue
            loans++
            if (loans == 4) boundary = index
            if (loans == 5) return boundary
        }
        return null
    }

    fun goalHistory(count: Int) = if (count >= 8) 6 else null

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
