package com.breckneck.debtbook.finance.main

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/** The date sits between the two collapsible blocks. Pages scroll only after both have gone. */
internal class FinanceFeedHeader {
    var offset by mutableFloatStateOf(0f)
    private var overviewHeight = 0
    private var titleHeight = 0

    fun scroll(delta: Float): Float {
        val old = offset
        offset = (offset - delta).coerceIn(0f, (overviewHeight + titleHeight).toFloat())
        return old - offset
    }

    suspend fun revealOffer() {
        // The offer is immediately below the date. Keep the date visible above it.
        if (offset < overviewHeight) {
            animate(offset, overviewHeight.toFloat(), animationSpec = tween(220)) { value, _ -> offset = value }
        }
    }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0) Offset(0f, scroll(available.y)) else Offset.Zero
    }

    fun hiddenHeight(overview: Boolean, height: Int): Int {
        if (overview) overviewHeight = height else titleHeight = height
        val start = if (overview) 0 else overviewHeight
        return (offset.roundToInt() - start).coerceIn(0, height)
    }
}

internal fun Modifier.collapsingBlock(header: FinanceFeedHeader, overview: Boolean): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(minHeight = 0))
        val hidden = header.hiddenHeight(overview, child.height)
        layout(child.width, child.height - hidden) { child.placeRelative(0, -hidden) }
    }

@Composable
internal fun rememberFeedHeader(): FinanceFeedHeader {
    val saver = remember {
        Saver<FinanceFeedHeader, Float>(
            save = { it.offset }, restore = { FinanceFeedHeader().apply { offset = it } },
        )
    }
    return rememberSaveable(saver = saver) { FinanceFeedHeader() }
}

@Composable
internal fun Modifier.feedScroll(header: FinanceFeedHeader): Modifier =
    scrollable(rememberScrollableState(header::scroll), Orientation.Vertical).nestedScroll(header.connection)
