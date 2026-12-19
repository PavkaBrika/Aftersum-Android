package com.breckneck.debtbook.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlinePlacementTest {
    @Test fun onlySplitListsWithEnoughContentAfterTheAd() {
        assertNull(InlinePlacement.people(7))
        assertEquals(6, InlinePlacement.people(8))
        assertEquals(6, InlinePlacement.people(800))
        assertNull(InlinePlacement.goals(3))
        assertEquals(2, InlinePlacement.goals(4))
        assertFalse(InlinePlacement.overview(false, false, false))
        assertFalse(InlinePlacement.overview(true, false, false))
        assertTrue(InlinePlacement.overview(true, true, false))
        assertTrue(InlinePlacement.overview(false, true, true))
        assertTrue(InlinePlacement.overview(true, false, true))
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
