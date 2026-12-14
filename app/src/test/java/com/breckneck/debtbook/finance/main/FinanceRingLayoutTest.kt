package com.breckneck.debtbook.finance.main

import androidx.compose.ui.graphics.Color
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FinanceRingLayoutTest {
    @Test fun repeatedColoursHaveDistinctNeighboursIncludingTheClosingSeam() {
        val category = FinanceCategory(1, "Cafe", FinanceCategoryState.EXPENSE, "#ffffff", 65)
        val row = CategoryTotal(category, 1.toBigDecimal())
        for (n in listOf(2, 3, 12, 13)) {
            val sectors = List(n) { CategorySector(row, Color.White, it * 360f / n, 360f / n) }
            val distinct = sectors.distinguishNeighbours()
            distinct.forEachIndexed { i, sector ->
                assertNotEquals(sector.color, distinct[(i + 1) % n].color)
                assertEquals(sectors[i].copy(color = sector.color), sector)
            }
        }
    }

    @Test fun neighbouringLabelsFitBetweenTheTopAndBottomEdges() {
        assertEquals(listOf(-90f, -60f, 60f, 90f),
            labelPositions(listOf(-100f, -98f, 98f, 100f), limit = 90f, spacing = 30f))
        assertEquals(listOf(-40f, 0f, 42f),
            labelPositions(listOf(-40f, 0f, 42f), limit = 90f, spacing = 30f))
    }
}
