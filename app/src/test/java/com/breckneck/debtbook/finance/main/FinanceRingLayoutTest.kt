package com.breckneck.debtbook.finance.main

import androidx.compose.ui.graphics.Color
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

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

    private fun report(amounts: List<Int>) = summarizeCategoryAmounts(amounts.mapIndexed { id, amount ->
        CategoryTotal(FinanceCategory(id, "Category $id", FinanceCategoryState.EXPENSE, "#ffffff", 65), amount.toBigDecimal())
    }, decimals = 1)

    @Test fun thresholdAndAnglesUseAmountsBeforeRounding() {
        val totals = report(listOf(85_000, 5_000, 4_999, 3_000, 1_990, 10, 1, 0))
        val layout = totals.ringLayout(false, Color.Gray)
        assertEquals(5, layout.small.size)
        assertEquals(7, layout.slices.size)
        assertEquals(.0036f, layout.slices.last().sweep, .00001f)
        assertEquals(360.0, layout.slices.sumOf { it.sweep.toDouble() }, .001)
        val format = NumberFormat.getPercentInstance(Locale.US).apply { maximumFractionDigits = 2 }
        assertEquals("0.01%", format.chartShare(10.toBigDecimal(), totals.total))
        assertEquals("<0.01%", format.chartShare(1.toBigDecimal(), totals.total))
        assertEquals("0.01", totals.categories[5].smallShareLabel(totals.total, Locale.US))
        assertEquals("<0,01", totals.categories[6].smallShareLabel(totals.total, Locale.GERMANY))
    }

    @Test fun fifteenAndTwentyTinySharesBecomeOneProportionalSectorAndRemainSelectable() {
        for (count in listOf(15, 20)) {
            val totals = report(listOf(99_000, 1000 - (count - 1) * 10) + List(count - 1) { 10 })
            val collapsed = totals.ringLayout(false, Color.Gray)
            assertEquals(2, collapsed.slices.size)
            assertEquals(null, collapsed.slices.last().row)
            assertEquals(3.6f, collapsed.slices.last().sweep, .0001f)
            val expanded = totals.ringLayout(true, Color.Gray)
            assertEquals(count, expanded.slices.size)
            assertEquals(collapsed.small, expanded.slices.map { it.row })
            assertEquals(1000.toBigDecimal(), expanded.smallTotal)
            assertEquals(3.6f, expanded.slices.last().sweep, .0001f)
            assertEquals(360.0, expanded.slices.sumOf { it.sweep.toDouble() }, .001)
        }
    }

    @Test fun aPeriodWithOnlySmallCategoriesCanStillBeExpanded() {
        val totals = report(List(25) { 4 })
        assertEquals(360f, totals.ringLayout(false, Color.Gray).slices.single().sweep, 0f)
        assertEquals(25, totals.ringLayout(true, Color.Gray).slices.size)
        assertTrue(report(listOf(0)).ringLayout(false, Color.Gray).slices.isEmpty())
    }
}
