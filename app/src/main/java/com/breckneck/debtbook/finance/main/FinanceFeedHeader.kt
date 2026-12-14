package com.breckneck.debtbook.finance.main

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

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0) Offset(0f, scroll(available.y)) else Offset.Zero
    }

    fun block(overview: Boolean): Modifier = Modifier.clipToBounds().layout { measurable, constraints ->
        val child = measurable.measure(constraints.copy(minHeight = 0))
        if (overview) overviewHeight = child.height else titleHeight = child.height
        val start = if (overview) 0 else overviewHeight
        val hidden = (offset.roundToInt() - start).coerceIn(0, child.height)
        layout(child.width, child.height - hidden) { child.placeRelative(0, -hidden) }
    }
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
