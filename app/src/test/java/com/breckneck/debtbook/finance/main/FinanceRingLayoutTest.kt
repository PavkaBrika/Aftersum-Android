package com.breckneck.debtbook.finance.main

import org.junit.Assert.assertEquals
import org.junit.Test

class FinanceRingLayoutTest {
    @Test fun neighbouringLabelsFitBetweenTheTopAndBottomEdges() {
        assertEquals(listOf(-90f, -60f, 60f, 90f),
            labelPositions(listOf(-100f, -98f, 98f, 100f), limit = 90f, spacing = 30f))
        assertEquals(listOf(-40f, 0f, 42f),
            labelPositions(listOf(-40f, 0f, 42f), limit = 90f, spacing = 30f))
    }
}
