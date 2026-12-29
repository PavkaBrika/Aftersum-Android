package com.breckneck.debtbook.finance

import android.graphics.Region
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import com.breckneck.debtbook.finance.main.CategoryTotal
import com.breckneck.debtbook.finance.main.FinanceTotals
import com.breckneck.debtbook.finance.main.ringLayout
import com.breckneck.debtbook.finance.main.sectorPaths
import com.breckneck.deptbook.domain.model.FinanceCategory
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsRingPathTest {
    private fun sectors(vararg amounts: Int): List<Region> {
        val rows = amounts.mapIndexed { id, amount ->
            val category = FinanceCategory(id, "Category $id", FinanceCategoryState.EXPENSE, "#ffffff", 65)
            CategoryTotal(category, amount.toBigDecimal())
        }
        val layout = FinanceTotals(rows, amounts.sum().toBigDecimal()).ringLayout(false, Color.Gray)
        val clip = Region(-133, -133, 133, 133)
        return layout.sectorPaths().map { Region().apply { setPath(it.asAndroidPath(), clip) } }
    }

    @Test fun bothEndsOfAHalfRingCurveAwayFromTheInnerAndOuterCorners() {
        val right = sectors(50, 50).first()
        // These points are beyond the separator, inside a square-ended stroke.
        for (y in listOf(-125, -83, 82, 124)) assertFalse(right.contains(2, y))
        for (y in listOf(-103, 103)) {
            assertTrue(right.contains(2, y))
            assertFalse(right.contains(0, y))
        }
        assertTrue(right.contains(103, 0))
    }

    @Test fun aTinyShareStaysAtNoonAndHasNoGapsToEitherSide() {
        val (main, small) = sectors(99, 1)
        for (x in -7..7) {
            assertTrue(main.contains(x, -103) xor small.contains(x, -103))
        }
        assertTrue(small.contains(0, -103))
        assertTrue(main.contains(-5, -103))
        assertTrue(main.contains(5, -103))
    }

    @Test fun aSingleCategoryIsAClosedRingWithoutASeam() {
        val ring = sectors(100).single()
        assertTrue(ring.contains(0, -103))
        assertTrue(ring.contains(0, 103))
        assertFalse(ring.contains(0, 0))
    }
}
