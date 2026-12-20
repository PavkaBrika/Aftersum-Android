package com.breckneck.debtbook.core.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleMenuPositionTest {
    private val motion = BubbleMenuMotion()

    private fun place(
        anchor: IntRect,
        size: IntSize,
        diameter: Int = 48,
        direction: LayoutDirection = LayoutDirection.Ltr,
        window: IntSize = IntSize(360, 640),
    ) = BubbleMenuPosition(diameter, 8, motion).calculatePosition(anchor, window, direction, size)

    @Test fun oneRowKeepsTheTopEndCornerOfTheCircle() {
        val offset = place(IntRect(296, 32, 344, 80), IntSize(184, 52))
        assertEquals(IntOffset(160, 32), offset)
        assertEquals(Rect(136f, 0f, 184f, 48f), motion.origin)
    }

    @Test fun sharedPillIncludesBothActionsEvenInRtl() {
        val offset = place(IntRect(16, 32, 112, 80), IntSize(232, 248), direction = LayoutDirection.Rtl)
        assertEquals(IntOffset(16, 32), offset)
        assertEquals(Rect(0f, 0f, 96f, 48f), motion.origin)
    }

    @Test fun onlyOverlappingTitlesFadeAndLongerTitlesClearEarlier() = runTest {
        place(IntRect(248, 32, 344, 80), IntSize(232, 244))
        motion.progress.snapTo(.2f)
        assertEquals(0f, motion.headingAlpha(space = 108), .001f)
        assertTrue(motion.headingAlpha(space = 166) in .1f..0.9f)
        motion.progress.snapTo(1f)
        assertEquals(1f, motion.headingAlpha(space = 232), .001f)
        motion.progress.snapTo(0f)
        assertEquals(1f, motion.headingAlpha(space = 108), .001f)
    }

    @Test fun rowNearTheBottomGrowsUpFromItsVisibleCircleInsideTheTouchTarget() {
        val offset = place(IntRect(308, 552, 356, 600), IntSize(220, 200), diameter = 36)
        assertEquals(IntOffset(130, 394), offset)
        assertEquals(Rect(184f, 164f, 220f, 200f), motion.origin)
    }

    @Test fun menuFitsInShortWindowAndKeepsTheAnchorInside() {
        val offset = place(IntRect(112, 64, 160, 112), IntSize(210, 180), window = IntSize(220, 180))
        assertEquals(IntOffset(5, 0), offset)
        assertEquals(Rect(107f, 64f, 155f, 112f), motion.origin)
    }
}
