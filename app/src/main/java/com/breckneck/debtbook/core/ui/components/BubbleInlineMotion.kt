package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment

// Height makes room for the next row. The content always has its final width.
internal fun inlineEnter(delayMillis: Int = 0) =
    expandVertically(tween(240, delayMillis), expandFrom = Alignment.Top) +
        fadeIn(tween(210, delayMillis)) + scaleIn(tween(240, delayMillis), initialScale = .94f)

internal val inlineExit =
    shrinkVertically(tween(180), shrinkTowards = Alignment.Top) +
        fadeOut(tween(150)) + scaleOut(tween(180), targetScale = .94f)
