package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalFocusManager
import com.breckneck.debtbook.core.navigation.RouteBackHandler
import com.breckneck.debtbook.core.ui.theme.bubbleColors

/** A null query shows the title. An empty query keeps the editor open. */
@Composable
internal fun BubblePickerTopBar(
    title: String,
    searchLabel: String,
    hostInsets: PaddingValues,
    onBack: () -> Unit,
    query: String?,
    onQueryChange: (String?) -> Unit,
    onSearchButtonClick: () -> Unit = {},
) {
    val focus = LocalFocusManager.current
    val searching = query != null
    val expansion = rememberSearchProgress(searching)

    fun close() {
        focus.clearFocus()
        onQueryChange(null)
    }

    fun open() {
        onSearchButtonClick()
        onQueryChange("")
    }

    RouteBackHandler(enabled = searching, onBack = ::close)
    BubbleTopBar(
        title = title,
        onBack = onBack,
        hostInsets = hostInsets,
        titleContent = if (expansion == null) null else { diameter ->
            BubbleSearchField(
                label = searchLabel,
                query = query.orEmpty(),
                onQueryChange = { if (searching) onQueryChange(it) },
                onClear = {
                    onSearchButtonClick()
                    onQueryChange("")
                },
                onClose = {
                    onSearchButtonClick()
                    close()
                },
                expansion = expansion,
                diameter = diameter,
                onReopen = if (searching) null else ::open,
            )
        },
        action = { diameter ->
            if (expansion == null) {
                BubbleIconButton(
                    onClick = ::open,
                    diameter = diameter,
                    containerColor = bubbleColors().headerBubble,
                ) {
                    Icon(Icons.Outlined.Search, searchLabel)
                }
            }
        },
    )
}
