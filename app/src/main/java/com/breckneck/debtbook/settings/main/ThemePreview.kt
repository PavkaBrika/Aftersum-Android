package com.breckneck.debtbook.settings.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.AnimatedLinearProgressIndicator
import com.breckneck.debtbook.core.ui.components.BubbleSectionTitle
import com.breckneck.debtbook.core.ui.components.bubbleRaisedCornerRadius
import com.breckneck.debtbook.core.ui.theme.BubbleColors
import com.breckneck.debtbook.core.ui.theme.bubbleAmount
import com.breckneck.debtbook.core.ui.theme.bubbleHeading
import com.breckneck.debtbook.core.ui.theme.darkPalette
import com.breckneck.debtbook.core.ui.theme.lightPalette
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import java.text.NumberFormat
import java.util.Locale

private val saved = 300.toBigDecimal()
private val target = 500.toBigDecimal()
private val progress = saved.toFloat() / target.toFloat()

@Composable
internal fun ThemePreview(darkFraction: State<Float>) {
    BubbleSectionTitle(
        stringResource(R.string.settings_theme_preview),
        Modifier.padding(start = 6.dp, top = 20.dp, bottom = 8.dp),
    )
    Box(Modifier.testTag("ThemePreview").clip(RoundedCornerShape(bubbleRaisedCornerRadius))) {
        // Both layers share the same layout. Only the clip changes during the sweep.
        SampleGoal(lightPalette, Modifier)
        SampleGoal(
            darkPalette,
            Modifier.clearAndSetSemantics {}.drawWithContent {
                val edge = size.width * (1f - darkFraction.value)
                clipRect(left = edge) { this@drawWithContent.drawContent() }
            },
        )
    }
}

@Composable
private fun SampleGoal(colors: BubbleColors, modifier: Modifier) {
    val locale = Locale.getDefault()
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).format(progress.toDouble()) }
    CompositionLocalProvider(LocalContentColor provides colors.onMint) {
        Column(
            modifier.fillMaxWidth().background(colors.mint).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Velo", style = MaterialTheme.typography.titleMedium.bubbleHeading())
                Text(
                    remember(locale) { saved.formatGoalMoney("USD") },
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
                    style = MaterialTheme.typography.displaySmall.bubbleAmount().copy(textDirection = TextDirection.Ltr),
                )
            }
            AnimatedLinearProgressIndicator(
                progress, Modifier.fillMaxWidth(), color = colors.onMint,
                trackColor = colors.onMint.copy(alpha = .16f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.goal_target_caption, remember(locale) { target.formatGoalMoney("USD") }),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(percent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}
