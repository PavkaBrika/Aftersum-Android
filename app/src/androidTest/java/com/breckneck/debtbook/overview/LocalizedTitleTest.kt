package com.breckneck.debtbook.overview

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.components.BubbleRootTitle
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LocalizedTitleTest {
    @get:Rule val compose = createComposeRule()

    @Test fun arabicDebtTitlesStayOnOneLine() = checkTitles("ar", LayoutDirection.Rtl)
    @Test fun hindiDebtTitlesStayOnOneLine() = checkTitles("hi", LayoutDirection.Ltr)

    @Test fun longTitlesWrapWithoutClippingAtLargeFontScale() =
        checkTitles("de", LayoutDirection.Ltr, longTitles = true)

    private fun checkTitles(language: String, direction: LayoutDirection, longTitles: Boolean = false) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(app.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language))
            fontScale = if (longTitles) 1.3f else 1f
        }
        val context = app.createConfigurationContext(config)
        val section = context.getString(if (longTitles) R.string.overview_urgent_debts else R.string.debts)
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides config,
                LocalLayoutDirection provides direction,
                LocalDensity provides Density(LocalDensity.current.density, config.fontScale),
            ) {
                DebtBookTheme {
                    Column(Modifier.width(320.dp).padding(horizontal = 16.dp)) {
                        BubbleRootTitle(section, Modifier.padding(end = 64.dp))
                        SectionHeader(
                            Section.DEBTS, {}, Modifier.padding(horizontal = 16.dp).testTag("card"),
                            if (longTitles) Placement.URGENT_HEADER else Placement.HEADER,
                        ) { Spacer(Modifier.size(72.dp, 40.dp).testTag("currency")) }
                    }
                }
            }
        }

        val title = compose.onNodeWithTag("bubbleRootTitle")
        val label = compose.onNode(hasText(section) and hasAnyAncestor(hasTestTag("card")), useUnmergedTree = true)
        for (node in listOf(title, label)) {
            val results = mutableListOf<TextLayoutResult>()
            node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            val text = layout.layoutInput.text.text
            val info = "$text, ${layout.layoutInput.style.fontSize} at ${layout.layoutInput.density}, ${node.fetchSemanticsNode().size}"
            if (longTitles) assertTrue(info, layout.lineCount > 1) else assertEquals(info, 1, layout.lineCount)
            assertFalse(text, layout.didOverflowHeight)
            assertEquals(text, text.length, layout.getLineEnd(layout.lineCount - 1))
            // Semantics can remeasure plain text at the parent's maximum width.
            // A spurious wrap shows up in the actual node height even if lineCount is one.
            val size = node.fetchSemanticsNode().size
            assertEquals(text, layout.multiParagraph.height, size.height.toFloat(), 1f)
            for (line in 0 until layout.lineCount) {
                val width = layout.getLineRight(line) - layout.getLineLeft(line)
                assertTrue(text, width <= size.width + 1f)
                assertFalse(text, layout.isLineEllipsized(line))
            }
        }
        val textBounds = label.fetchSemanticsNode().boundsInRoot
        val currency = compose.onNodeWithTag("currency").fetchSemanticsNode().boundsInRoot
        if (direction == LayoutDirection.Rtl) assertTrue(textBounds.left >= currency.right)
        else assertTrue(textBounds.right <= currency.left)
    }
}
