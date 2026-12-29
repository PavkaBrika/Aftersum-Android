package com.breckneck.debtbook.finance.main

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The prototype uses a 266-unit square, with room outside the ring for selection.
internal const val RingSize = 266f
internal const val RingOuter = 125f
internal const val RingInner = 82f
private const val Degrees = 180f / PI.toFloat()

internal fun AnalyticsRingLayout.sectorPaths(): List<Path> = slices.mapIndexed { index, slice ->
    val previous = slices[(index + slices.lastIndex) % slices.size]
    val next = slices[(index + 1) % slices.size]
    // Both sides of a tiny slice share the exact financial boundary with their neighbours.
    val corner = when {
        slice.fine -> 0f
        expanded -> 2f
        else -> 7f
    }
    ringSector(
        start = slice.start + rotation - 90f,
        sweep = slice.sweep,
        left = if (previous.fine) 0f else corner,
        right = if (next.fine) 0f else corner,
    )
}

private fun ringSector(start: Float, sweep: Float, left: Float, right: Float) = Path().apply {
    val outer = Rect(Offset.Zero, RingOuter)
    val inner = Rect(Offset.Zero, RingInner)
    if (sweep >= 360f) {
        fillType = PathFillType.EvenOdd
        addOval(outer)
        addOval(inner)
        return@apply
    }
    if (sweep <= 0f) return@apply

    // Round the four corners independently, keeping the inner and outer edges concentric.
    val gap = .014f * Degrees
    val a = start + if (left > 0f) gap else 0f
    val b = start + sweep - if (right > 0f) gap else 0f
    val startOuter = a + left / RingOuter * Degrees
    val endOuter = b - right / RingOuter * Degrees
    val startInner = a + left / RingInner * Degrees
    val endInner = b - right / RingInner * Degrees

    fun point(radius: Float, angle: Float): Offset {
        val radians = angle / Degrees
        return Offset(radius * cos(radians), radius * sin(radians))
    }
    fun corner(control: Offset, end: Offset) = quadraticTo(control.x, control.y, end.x, end.y)

    arcTo(outer, startOuter, endOuter - startOuter, true)
    if (right > 0f) corner(point(RingOuter, b), point(RingOuter - right, b))
    val innerEnd = point(RingInner + right, b)
    lineTo(innerEnd.x, innerEnd.y)
    if (right > 0f) corner(point(RingInner, b), point(RingInner, endInner))
    arcTo(inner, endInner, startInner - endInner, false)
    if (left > 0f) corner(point(RingInner, a), point(RingInner + left, a))
    val outerStart = point(RingOuter - left, a)
    lineTo(outerStart.x, outerStart.y)
    if (left > 0f) corner(point(RingOuter, a), point(RingOuter, startOuter))
    close()
}
