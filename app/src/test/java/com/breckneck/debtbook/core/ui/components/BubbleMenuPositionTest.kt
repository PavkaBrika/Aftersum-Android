package com.breckneck.debtbook.core.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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

    @Test fun sharedPillExpandsAlongBothAxesFromTheSameCornerInBothDirections() = runTest {
        val size = Size(232f, 244f)
        place(IntRect(248, 32, 344, 80), IntSize(232, 244))
        for (step in (0..20) + (19 downTo 0)) {
            motion.progress.snapTo(step / 20f)
            val bounds = motion.bounds(size)
            assertEquals(232f, bounds.right, .001f)
            assertEquals(0f, bounds.top, .001f)
            val horizontal = (bounds.width - motion.origin.width) / (size.width - motion.origin.width)
            val vertical = (bounds.height - motion.origin.height) / (size.height - motion.origin.height)
            assertEquals(horizontal, vertical, .001f)
            if (step == 20) assertEquals(Rect(0f, 0f, 232f, 244f), bounds)
        }
        assertEquals(motion.origin, motion.bounds(size))
    }

    @Test fun shortMenuGrowsFromTheCircleWithoutDroppingBelowIt() = runTest {
        place(IntRect(296, 32, 344, 80), IntSize(184, 52))
        motion.progress.snapTo(.5f)
        val bounds = motion.bounds(Size(184f, 52f))
        assertEquals(0f, bounds.top, .001f)
        assertEquals(184f, bounds.right, .001f)
        assertTrue(bounds.width > 48f && bounds.height > 48f)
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
