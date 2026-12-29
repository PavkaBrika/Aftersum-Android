package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.filters.SdkSuppress
import com.breckneck.deptbook.domain.util.MoneyDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

class AnimatedBalanceComponentsTest {
    private fun rub(value: BigDecimal) = MoneyDisplay.symbolLabel(value, "RUB", Locale.forLanguageTag("ru-RU"))
    @get:Rule val compose = createComposeRule()

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun rollsBothBreakdownAmountsAndMovesTheSplitBoundary() {
        val amounts = mutableStateOf(40 to 60)
        val trackColor = Color(0xFF47735C)
        compose.setContent {
            val (incoming, outgoing) = amounts.value
            Column {
                BalanceFlowValue(
                    BalanceFlow("Income", incoming.toBigDecimal(), rub(incoming.toBigDecimal()), BalanceDirection.Incoming),
                    Color.Black,
                )
                BalanceFlowValue(
                    BalanceFlow("Expenses", outgoing.toBigDecimal(), rub(outgoing.toBigDecimal()), BalanceDirection.Outgoing),
                    Color.Black,
                )
                BalanceSplitTrack(
                    incoming.toBigDecimal(), BalanceDirection.Incoming,
                    outgoing.toBigDecimal(), BalanceDirection.Outgoing,
                    trackColor, Modifier.testTag("split-track"),
                )
            }
        }

        fun top(amount: String) = compose.onNode(
            hasText(amount) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot().top

        fun track() = compose.onNodeWithTag("split-track").captureToImage().toPixelMap()
        fun greenShare(): Float {
            val pixels = track()
            // The dark fold belongs to the incoming segment. Measure its outer boundary.
            val boundary = (0 until pixels.width).firstOrNull {
                val color = pixels[it, pixels.height / 2]
                color == Color(0xFFFFB393) || color == trackColor
            } ?: pixels.width
            return boundary / pixels.width.toFloat()
        }

        val incomeTop = top("40")
        val expensesTop = top("60")
        assertEquals(.4f, greenShare(), .01f)
        val initial = track()
        assertEquals(Color(0xFFDDF58A), initial[initial.width / 10, initial.height / 2])
        assertEquals(Color(0xFFFFB393), initial[initial.width * 9 / 10, initial.height / 2])

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { amounts.value = 80 to 20 }
            compose.mainClock.advanceTimeBy(144)
            assertTrue(top("40") < incomeTop)
            assertTrue(top("60") > expensesTop)
            val intermediate = greenShare()
            assertTrue(intermediate > .4f && intermediate < .8f)
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("80\u00a0₽").assertIsDisplayed()
            compose.onNodeWithText("20\u00a0₽").assertIsDisplayed()
            assertEquals(.8f, greenShare(), .01f)

            compose.runOnIdle { amounts.value = 0 to 0 }
            compose.mainClock.advanceTimeBy(500)
            val empty = track()
            assertEquals(0f, greenShare(), .001f)
            assertEquals(trackColor, empty[empty.width * 9 / 10, empty.height / 2])
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun rollsChangingSignsAndKeepsAnUnchangedSignStill() {
        val amount = mutableStateOf(BigDecimal.ZERO)
        fun label(value: BigDecimal) = when (value.signum()) {
            1 -> "+$value"
            -1 -> "−${value.abs()}"
            else -> "0"
        }
        compose.setContent {
            AnimatedAmount(amount.value, MoneyDisplay.Label("${label(amount.value)}\u00a0₽", label(amount.value).length))
        }

        fun layers(text: String) = compose.onAllNodes(
            hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        fun SemanticsNode.showsFirstCharacter() = config[SemanticsProperties.Text].single().spanStyles.none {
            it.start == 0 && it.end >= 1 && it.item.color == Color.Transparent
        }
        val restY = layers(label(BigDecimal.ZERO)).single().positionInRoot.y

        compose.mainClock.autoAdvance = false
        try {
            fun change(old: String, new: String, movesSign: Boolean, showsOutgoingSign: Boolean) {
                val value = BigDecimal(new)
                compose.runOnIdle { amount.value = value }
                compose.mainClock.advanceTimeBy(128)

                val targetLayers = layers(label(value))
                val moving = targetLayers.single { abs(it.positionInRoot.y - restY) > 1f }
                val stationary = targetLayers.single { it.id != moving.id }
                if (value.signum() != 0) {
                    assertEquals(movesSign, moving.showsFirstCharacter())
                    assertEquals(!movesSign, stationary.showsFirstCharacter())
                }
                val previous = BigDecimal(old)
                if (previous.signum() != 0) {
                    assertEquals(showsOutgoingSign, layers(label(previous)).single().showsFirstCharacter())
                }
                compose.mainClock.advanceTimeBy(500)
            }
            change("0", "75", movesSign = true, showsOutgoingSign = false)
            change("75", "875", movesSign = false, showsOutgoingSign = false)
            change("875", "-30", movesSign = true, showsOutgoingSign = true)
            change("-30", "0", movesSign = false, showsOutgoingSign = true)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun currencyFollowsTheWidthOfTheAmountOnTheSameLine() {
        val amount = mutableStateOf(BigDecimal("9"))
        val currency = compose.onNodeWithText("\u00a0₽", useUnmergedTree = true)
        compose.setContent { AnimatedAmount(amount.value, rub(amount.value)) }
        fun currencyPosition() = currency.fetchSemanticsNode().positionInRoot
        val narrow = currencyPosition()

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { amount.value = BigDecimal("1000") }
            compose.mainClock.advanceTimeBy(144)
            val growing = currencyPosition()
            compose.mainClock.advanceTimeBy(500)
            val wide = currencyPosition()

            compose.runOnIdle { amount.value = BigDecimal("9") }
            compose.mainClock.advanceTimeBy(144)
            val shrinking = currencyPosition()
            compose.mainClock.advanceTimeBy(500)

            assertTrue(growing.x > narrow.x && growing.x < wide.x)
            assertTrue(shrinking.x > narrow.x && shrinking.x < wide.x)
            for (position in listOf(growing, wide, shrinking, currencyPosition())) {
                assertEquals(narrow.y, position.y, 1f)
            }
            assertEquals(narrow.x, currencyPosition().x, 1f)
            compose.onNodeWithText("9\u00a0₽").assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun rollsUpForDepositsAndDownForWithdrawalsWhileProgressMovesBetweenBalances() {
        val amount = mutableStateOf(BigDecimal("99.50"))
        compose.setContent {
            Column {
                AnimatedAmount(amount.value, MoneyDisplay.Label("${amount.value} €"))
                AnimatedLinearProgressIndicator(amount.value.toFloat() / 200f)
            }
        }
        val bar = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        fun progress() = bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        val startTop = compose.onNodeWithText("99.50 €").getUnclippedBoundsInRoot().top
        assertEquals(.4975f, progress(), .0001f)

        compose.mainClock.autoAdvance = false
        try {
            fun change(old: String, new: String, increasing: Boolean) {
                compose.runOnIdle { amount.value = BigDecimal(new) }
                compose.mainClock.advanceTimeBy(128)
                val outgoing = compose.onNodeWithText("$old €", useUnmergedTree = true)
                val top = outgoing.getUnclippedBoundsInRoot().top
                assertTrue("Outgoing digits should move with the balance", if (increasing) top < startTop else top > startTop)
                val intermediate = progress()
                assertTrue("Progress should pass through an intermediate value", intermediate > .4975f && intermediate < .75f)
                compose.onNodeWithText("$new €").assertIsDisplayed()
                compose.mainClock.advanceTimeBy(500)
                outgoing.assertDoesNotExist()
            }
            change("99.50", "150", increasing = true)
            assertEquals(.75f, progress(), .0001f)
            change("150", "99.50", increasing = false)
            assertEquals(.4975f, progress(), .0001f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
