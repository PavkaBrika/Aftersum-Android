package com.breckneck.debtbook.core.navigation

import com.breckneck.debtbook.core.AdScreen
import com.breckneck.deptbook.domain.model.DebtDomain
import java.math.BigDecimal
import com.breckneck.debtbook.core.BannerPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class InlinePlacementTest {
    @Test fun onlySplitListsWithEnoughContentAfterTheAd() {
        assertNull(InlinePlacement.people(7))
        assertEquals(6, InlinePlacement.people(8))
        assertEquals(6, InlinePlacement.people(800))
        assertNull(InlinePlacement.goals(3))
        assertEquals(2, InlinePlacement.goals(4))
        assertNull(InlinePlacement.categories(5))
        assertEquals(4, InlinePlacement.categories(6))
        assertNull(InlinePlacement.goalHistory(7))
        assertEquals(6, InlinePlacement.goalHistory(8))
    }

    @Test fun repaymentsStayWithTheirLoanAndDoNotCountTowardsTheThreshold() {
        fun loan(id: Int, repaymentOf: Int? = null) =
            DebtDomain(id, BigDecimal.ONE, 1, null, "2026-01-01", repaymentOfId = repaymentOf)
        val loans = (1..5).map { loan(it) }
        assertEquals(3, InlinePlacement.loans(loans))
        val rows = listOf(loan(1), loan(6, 1), loan(2), loan(3), loan(7, 3), loan(8, 3), loan(4), loan(9, 4))
        assertNull(InlinePlacement.loans(rows))
        assertEquals(6, InlinePlacement.loans(rows + loan(5)))
    }

    @Test fun inlineAdsAreAdditionalAndBothNetworkSlotsRespectPromotions() {
        assertEquals(listOf(BannerPlacement.Bottom, BannerPlacement.BottomAndInline),
            BannerPlacement.entries.filter { it.hasBottomAd })
        assertEquals(listOf(BannerPlacement.BottomAndInline),
            BannerPlacement.entries.filter { it.hasInlineAd })
    }

    @Test fun smallWindowsAndShortViewportsKeepOnlyTheStickyBanner() {
        assertTrue(InlinePlacement.fits(300f, 600f, 240f))
        assertFalse(InlinePlacement.fits(299f, 720f, 420f))
        assertFalse(InlinePlacement.fits(360f, 599f, 350f))
        assertFalse(InlinePlacement.fits(310f, 700f, 239f))
    }

    @Test fun onlyTheThreeListsAndTheirDetailsAllowAnExtraBanner() {
        assertEquals(
            setOf(AdScreen.Finances, AdScreen.Analytics, AdScreen.Debts, AdScreen.Person, AdScreen.Goals, AdScreen.Goal),
            AdScreen.entries.filter(InlinePlacement::supports).toSet(),
        )
    }

    @Test fun financesCountEntriesAndPreferNearbyDayBoundaries() {
        fun after(vararg sizes: Int) = InlinePlacement.finances(sizes.map { count -> List(count) { Unit } })
        assertNull(after())
        assertNull(after(9, 2))
        assertEquals(10, after(12))
        assertEquals(10, after(1, 4, 7))
        assertEquals(8, after(8, 4))
        assertEquals(9, after(3, 6, 3))
        assertEquals(10, after(8, 1, 1, 2))
        assertEquals(11, after(11, 2))
        assertEquals(10, after(11, 1))
        assertEquals(12, after(12, 2))
        assertEquals(10, after(2000))
    }
}
