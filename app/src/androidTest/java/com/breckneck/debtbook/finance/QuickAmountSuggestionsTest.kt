package com.breckneck.debtbook.finance

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.create.QuickAmountSuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class QuickAmountSuggestionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shortAmountsShareTheFullRowWithoutScrolling() {
        val count = mutableIntStateOf(1)
        val sums = listOf("5", "250", "1200").map(::BigDecimal)
        compose.setContent {
            DebtBookTheme {
                QuickAmountSuggestions(sums.take(count.intValue), "RUB", sums.first(), true,
                    Modifier.width(310.dp).testTag("amounts")) {}
            }
        }
        for (size in 1..3) {
            compose.runOnIdle { count.intValue = size }
            val row = compose.onNodeWithTag("amounts").fetchSemanticsNode()
            val chips = sums.take(size).map {
                compose.onNodeWithText(it.financeMoney("RUB")).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            assertEquals(row.boundsInRoot.left, chips.first().left, 1f)
            assertEquals(row.boundsInRoot.right, chips.last().right, 1f)
            chips.forEach { assertEquals(chips.first().width, it.width, 1f) }
            assertEquals(0f, row.config[SemanticsProperties.HorizontalScrollAxisRange].maxValue(), 0f)
        }
    }

    @Test fun longAmountsScrollAndTheLastAmountCanBeSelected() {
        val sums = listOf("1000000.01", "1200000.02", "1500000.03").map(::BigDecimal)
        var selected: BigDecimal? = null
        compose.setContent {
            DebtBookTheme {
                QuickAmountSuggestions(sums, "RUB", null, true, Modifier.width(232.dp).testTag("amounts")) {
                    selected = it
                }
            }
        }
        val row = compose.onNodeWithTag("amounts").fetchSemanticsNode()
        val scroll = row.config[SemanticsProperties.HorizontalScrollAxisRange]
        assertTrue(scroll.maxValue() > 0f)
        val last = compose.onNodeWithText(sums.last().financeMoney("RUB")).performScrollTo().assertIsDisplayed()
        assertTrue(scroll.value() > 0f)
        val bounds = last.fetchSemanticsNode()
        assertEquals(bounds.size.width.toFloat(), bounds.boundsInRoot.width, 1f)
        last.performClick()
        compose.runOnIdle { assertEquals(sums.last(), selected) }
    }
}
