package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit

/** Most short labels fit at full size. Avoid searching smaller sizes on every screen entry. */
internal data class MaxFirstTextAutoSize(
    val min: TextUnit,
    val max: TextUnit,
) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString,
    ): TextUnit {
        val layout = performLayout(constraints, text, max)
        if (!layout.hasVisualOverflow && (layout.lineCount == 0 || !layout.isLineEllipsized(layout.lineCount - 1))) {
            return max
        }
        return with(TextAutoSize.StepBased(min, max)) { getFontSize(constraints, text) }
    }
}
