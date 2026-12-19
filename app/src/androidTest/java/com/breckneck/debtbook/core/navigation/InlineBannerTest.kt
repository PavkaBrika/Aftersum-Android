package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InlineBannerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun roundedBackgroundLeavesBothAdRectanglesFullyInteractive() {
        var taps = 0
        compose.setContent {
            Column(Modifier.width(280.dp)) {
                BannerFrame(radius = 16.dp, inset = bottomInset) {
                    Box(Modifier.fillMaxWidth().height(50.dp).testTag("sticky").clickable { taps++ })
                }
                BannerFrame(radius = 20.dp, inset = inlineInset) {
                    Box(Modifier.fillMaxWidth().height(100.dp).testTag("inline").clickable { taps++ })
                }
            }
        }
        compose.onNodeWithTag("sticky").assertWidthIsEqualTo(268.dp).assertHeightIsEqualTo(50.dp)
        compose.onNodeWithTag("inline").assertWidthIsEqualTo(264.dp).assertHeightIsEqualTo(100.dp)
        for (tag in listOf("sticky", "inline")) {
            compose.onNodeWithTag(tag).performTouchInput {
                click(topLeft)
                click(topRight)
                click(bottomLeft)
                click(bottomRight)
            }
        }
        compose.runOnIdle { assertEquals(8, taps) }
    }

    @Test fun clippedAreaCannotReceiveClicksAndASliverCannotCountAsAnImpression() {
        val offset = mutableStateOf(155.dp)
        var taps = 0
        compose.setContent {
            val density = LocalDensity.current
            val top = with(density) { 50.dp.roundToPx() }
            val bottom = with(density) { 200.dp.roundToPx() }
            Box(Modifier.fillMaxSize().testTag("window")) {
                Box(Modifier.offset(y = offset.value)) {
                    InlineBannerViewport(top, bottom) {
                        Box(Modifier.fillMaxSize().testTag("ad").clickable { taps++ })
                    }
                }
            }
        }
        val ad = compose.onNodeWithTag("ad")
        ad.assertDoesNotExist()
        compose.runOnIdle { offset.value = 125.dp }
        ad.assertIsDisplayed()
        compose.onNodeWithTag("window").performTouchInput {
            click(Offset(centerX, 210.dp.toPx()))
            click(Offset(centerX, 150.dp.toPx()))
        }
        compose.runOnIdle {
            assertEquals(1, taps)
            offset.value = 20.dp
        }
        compose.onNodeWithTag("window").performTouchInput {
            click(Offset(centerX, 35.dp.toPx()))
            click(Offset(centerX, 100.dp.toPx()))
        }
        compose.runOnIdle {
            assertEquals(2, taps)
            offset.value = (-10).dp
        }
        ad.assertDoesNotExist()
    }

    @Test fun oneAdBetweenRowsWithoutAnEmptyItemOnFailure() {
        val loaded = mutableStateOf(false)
        compose.setContent {
            LazyColumn {
                val banner: @Composable () -> Unit = { Text("ad") }
                adSections(4, InlinePlacement.goals(4), if (loaded.value) banner else null) { start, count ->
                    items(count, key = { start + it }) { Text("goal ${start + it}") }
                }
            }
        }
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        val ad = compose.onNodeWithText("ad")
        ad.assertDoesNotExist()
        val originalTop = top("goal 2")
        compose.runOnIdle { loaded.value = true }
        ad.assertIsDisplayed()
        assertTrue(top("goal 1") < top("ad") && top("ad") < top("goal 2"))
        compose.runOnIdle { loaded.value = false }
        ad.assertDoesNotExist()
        assertEquals(originalTop, top("goal 2"))
    }
}
