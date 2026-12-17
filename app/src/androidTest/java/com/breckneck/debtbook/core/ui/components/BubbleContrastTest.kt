package com.breckneck.debtbook.core.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.finance.FinanceDirection
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.finance.financeOverviewTabColors
import com.breckneck.debtbook.overview.*
import com.breckneck.debtbook.settings.ads.PaywallIllustration
import com.breckneck.deptbook.domain.util.FinanceCategoryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 26)
class BubbleContrastTest {
    @get:Rule val compose = createComposeRule()
    private val dark = mutableStateOf(false)

    @Test fun splitInheritsTheSurfaceAndCsvIncomeStaysLegible() {
        val direction = mutableStateOf(FinanceCategoryState.EXPENSE)
        compose.setContent {
            DebtBookTheme(darkTheme = dark.value) {
                Column {
                    for (paper in listOf(false, true)) {
                        BalanceSplitTrack(
                            1.toBigDecimal(), BalanceDirection.Incoming,
                            1.toBigDecimal(), BalanceDirection.Outgoing,
                            Color.Gray, Modifier.testTag("track-$paper"), onPaper = paper,
                        )
                    }
                    FinanceDirection(direction.value, activeColors = financeOverviewTabColors(direction.value)) {
                        direction.value = it
                    }
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val income = compose.onNodeWithText(context.getString(R.string.revenues))
        income.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(500)
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            for (paper in listOf(false, true)) {
                val track = pixels("track-$paper")
                val light = paper && !night
                val incoming = when {
                    !paper -> 0xFFDDF58A
                    night -> 0xFFC5E8AC
                    else -> 0xFF204D39
                }
                assertEquals(Color(incoming), track[track.width / 4, track.height / 2])
                assertEquals(Color(if (light) 0xFFA54622 else 0xFFFFB393), track[track.width * 3 / 4, track.height / 2])
            }
            val tab = income.assertIsSelected().captureToImage().toPixelMap()
            val text = Color(if (night) 0xFFD3EDC7 else 0xFF244C30)
            val closest = (0 until tab.height).minOf { y ->
                (0 until tab.width).minOf { x ->
                    val pixel = tab[x, y]
                    maxOf(kotlin.math.abs(pixel.red - text.red), kotlin.math.abs(pixel.green - text.green),
                        kotlin.math.abs(pixel.blue - text.blue))
                }
            }
            // Antialiasing can blend the small type with the tab even at the centre of a stroke.
            assertTrue("Expected ${text.toArgb().toUInt().toString(16)}, nearest channel delta ${closest * 255}", closest <= 6f / 255)
            assertEquals(Color(if (night) 0xFF314E39 else 0xFFDBEDCD), tab[tab.width / 8, tab.height / 3])
        }
    }

    @Test fun paywallCheckContrastsWithItsBadgeInBothThemes() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            DebtBookTheme(darkTheme = dark.value) {
                Box(Modifier.size(255.dp, 218.dp).testTag("phone")) { PaywallIllustration() }
            }
        }
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            compose.mainClock.advanceTimeBy(1600)
            val art = pixels("phone")
            // Inner area of the moving badge, away from the screen and shadow.
            val ink = Color(if (night) 0xFF123D30 else 0xFF164837)
            var tick = 0
            var mint = 0
            for (y in art.height * 54 / 100..art.height * 66 / 100) {
                for (x in art.width * 64 / 100..art.width * 76 / 100) {
                    when (art[x, y]) {
                        ink -> tick++
                        Color(0xFFD9F3AD) -> mint++
                    }
                }
            }
            assertTrue("Tick $tick, mint $mint", tick > 12 && mint > tick)
        }
    }

    @Test fun selectedDayMatchesThePointAndCurve() {
        val data = OverviewData(overviewExample(Example.FINANCE), demoDay, "RUB")
        compose.setContent { DebtBookTheme(darkTheme = dark.value) { FinanceCard(data, {}, {}) } }
        val peach = Color(0xFFFFB393)
        for (night in listOf(false, true)) {
            compose.runOnIdle { dark.value = night }
            compose.onNodeWithTag("overviewChart").performTouchInput { click(centerRight) }
            val plot = pixels("overviewChart")
            // A flat stretch of line and the much wider marker at the right edge.
            assertTrue((0 until plot.height).any { plot[plot.width / 4, it] == peach })
            assertTrue((0 until plot.height).count { plot[plot.width - 2, it] == peach } > plot.height * .06f)
            fun amount(value: Int) = compose.onAllNodesWithText(value.toBigDecimal().financeMoney("RUB"))
                .onFirst().captureToImage().toPixelMap()
            assertTrue(amount(470).containsColor(peach))
            assertTrue(amount(5850).containsColor(Color.White))
        }
    }

    private fun pixels(tag: String) = compose.onNodeWithTag(tag).captureToImage().toPixelMap()

    private fun PixelMap.containsColor(color: Color) =
        (0 until height).any { y -> (0 until width).any { x -> this[x, y] == color } }
}
