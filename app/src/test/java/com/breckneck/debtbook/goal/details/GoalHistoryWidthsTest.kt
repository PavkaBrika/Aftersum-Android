package com.breckneck.debtbook.goal.details

import com.breckneck.debtbook.goal.details.GoalHistoryWidths.Layout
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalHistoryWidthsTest {
    private val short = GoalMovement(1, 1.toBigDecimal(), "USD", "2026-12-29", GoalMovementType.DEPOSIT)
    private val long = short.copy(id = 2, date = "2026-12-28")
    private val widths = GoalHistoryWidths(listOf(short, long)) { if (it == short) 100 else 200 }

    @Test fun iconsDisappearAcrossDaysBeforeOnlyTheLongAmountWraps() {
        assertEquals(Layout.WITH_ICONS, widths.layout(short, available = 246, iconSpace = 46))
        assertEquals(Layout.INLINE, widths.layout(short, available = 245, iconSpace = 46))
        assertEquals(Layout.INLINE, widths.layout(long, available = 200, iconSpace = 46))
        assertEquals(Layout.STACKED, widths.layout(long, available = 199, iconSpace = 46))
        assertEquals(Layout.INLINE, widths.layout(short, available = 199, iconSpace = 46))
        assertEquals(Layout.WITH_ICONS, widths.layout(long, available = 246, iconSpace = 46))
    }
}
