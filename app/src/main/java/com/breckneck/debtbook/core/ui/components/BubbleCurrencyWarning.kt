package com.breckneck.debtbook.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.bubbleColors

@Composable
internal fun BubbleCurrencyWarning(
    message: String?,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.currency_precision_title),
) {
    AnimatedContent(
        targetState = message,
        modifier = modifier,
        transitionSpec = { (inlineEnter() togetherWith inlineExit).using(null) },
        label = "Currency warning",
    ) { description ->
        if (description != null) {
            val colors = bubbleColors()
            BubbleNoticeCard(
                title = title,
                description = description,
                containerColor = colors.dangerContainer,
                contentColor = colors.danger,
                modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
