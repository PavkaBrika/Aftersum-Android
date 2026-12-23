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

    @Test fun inlineMenuMovesTheTitleOnlyByTheMissingSpace() = runTest {
        val bar = BubbleBarMenu().also {
            it.motion = motion
            it.maxWidthPx = 272
            it.titleSize = IntSize(112, 48)
        }
        place(IntRect(296, 32, 344, 80), IntSize(152, 52))
        assertEquals(0f, bar.titleShift(96, 8), .001f)
        motion.progress.snapTo(1f)
        assertEquals(56f, bar.titleShift(96, 8), .001f)
        assertEquals(0f, bar.titleShift(156, 8), .001f)
        bar.maxWidthPx--
        assertTrue(!bar.sharesRow(152, 8))
        assertEquals(0f, bar.titleShift(96, 8), .001f)
    }

    @Test fun wideMenuClearsTheTitleBeforeGrowingAndRetracesItsPath() = runTest {
        place(IntRect(248, 32, 344, 80), IntSize(232, 300))
        val size = Size(232f, 300f)
        for (step in (0..20) + (19 downTo 0)) {
            motion.progress.snapTo(step / 20f)
            val bounds = motion.bounds(size, 56f)
            assertEquals(232f, bounds.right, .001f)
            assertTrue(bounds.left >= motion.origin.left || bounds.top >= 56f)
            if (step == 20) assertEquals(Rect(0f, 56f, 232f, 300f), bounds)
        }
        assertEquals(motion.origin, motion.bounds(size, 56f))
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
