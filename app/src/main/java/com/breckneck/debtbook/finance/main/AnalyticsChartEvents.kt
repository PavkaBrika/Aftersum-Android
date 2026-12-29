package com.breckneck.debtbook.finance.main

import com.breckneck.debtbook.app.EntryAction

// Pass the state before the tap so the impression and the accepted action describe the same control.
internal fun chartCategoryAction(marker: Boolean, selected: Boolean): EntryAction = when {
    marker && selected -> EntryAction.CLEAR_MARKER_CATEGORY
    marker -> EntryAction.SELECT_MARKER_CATEGORY
    selected -> EntryAction.CLEAR_RING_CATEGORY
    else -> EntryAction.SELECT_RING_CATEGORY
}
