package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.bubbleColors

// Read the actual top inset independently of Material's animated sheet offset.
// The enclosing dialog already consumes the IME before the sheet is measured.
@Composable
internal fun Modifier.sheetVerticalInsets(): Modifier =
    padding(top = LocalSheetViewport.current?.topInset ?: 0.dp)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))

private enum class SheetSlot { Header, Footer, List }

/** Overlay the controls on the scrolling surface. Only the first and last rows reserve bar space. */
@Composable
internal fun BubbleSheetLayout(
    header: @Composable () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    verticalPadding: Dp = 16.dp,
    horizontalPadding: Dp = 16.dp,
    gap: Dp = 12.dp,
    content: @Composable (PaddingValues) -> Unit,
) {
    val background = bubbleColors().background
    val viewport = LocalSheetViewport.current
    val top = viewport?.topInset ?: 0.dp
    val fade = background.copy(alpha = 0f)
    val shade = background.copy(alpha = .76f)
    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minHeight = 0, minWidth = 0)
        val headerPlaceable = subcompose(SheetSlot.Header) {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(shade, shade, fade)))
                    .padding(horizontal = horizontalPadding)
                    .padding(top = top + verticalPadding, bottom = gap),
            ) { header() }
        }.single().measure(loose)
        val footerPlaceable = subcompose(SheetSlot.Footer) {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(fade, shade)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(horizontal = horizontalPadding)
                    .padding(top = if (footer == null) 0.dp else gap, bottom = verticalPadding),
            ) { footer?.invoke() }
        }.single().measure(loose)
        val padding = PaddingValues(
            start = horizontalPadding, end = horizontalPadding,
            top = headerPlaceable.height.toDp(), bottom = footerPlaceable.height.toDp(),
        )
        // Material's inner Column drops the sheet's minimum height. Keep the footer
        // pinned while rows collapse, but remeasure naturally after a window resize.
        val listBounds = if (viewport?.heightPx == constraints.maxHeight) {
            constraints.copy(minHeight = constraints.maxHeight)
        } else constraints
        val body = subcompose(SheetSlot.List) { content(padding) }.single().measure(listBounds)
        layout(body.width, body.height) {
            body.placeRelative(0, 0)
            headerPlaceable.placeRelative(0, 0)
            footerPlaceable.placeRelative(0, body.height - footerPlaceable.height)
        }
    }
}
