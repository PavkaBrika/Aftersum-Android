package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.breckneck.debtbook.core.ui.components.BubbleAddFab
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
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

    @Test fun scrollingPastTheFabKeepsTheRowAttachedAndRoutesTouchesToTheRightTarget() {
        val compact = mutableStateOf(false)
        var attachments = 0
        var rowTaps = 0
        var fabTaps = 0
        compose.setContent {
            DebtBookTheme {
                BubbleScaffold(
                    hostInsets = PaddingValues(bottom = 90.dp),
                    tabs = { Spacer(Modifier.height(64.dp)) },
                    floatingActionButton = {
                        BubbleAddFab("Add", { fabTaps++ }, Modifier.testTag("fab"), showLabel = !compact.value)
                    },
                ) { padding ->
                    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = padding) {
                        item { Spacer(Modifier.fillParentMaxHeight()) }
                        item { Spacer(Modifier.height(124.dp)) }
                        inlineAd({
                            Box(Modifier.fillMaxWidth().testTag("slot")) {
                                InlineBannerRow(padding.calculateBottomPadding(), { compact.value = it }) {
                                    DisposableEffect(Unit) {
                                        attachments++
                                        onDispose { }
                                    }
                                    Box(Modifier.fillMaxSize().testTag("ad").clickable { rowTaps++ })
                                }
                            }
                        })
                        item { Spacer(Modifier.fillParentMaxHeight()) }
                    }
                }
            }
        }
        val list = compose.onNodeWithTag("list")
        val ad = compose.onNodeWithTag("ad")
        val slot = compose.onNodeWithTag("slot")
        fun fab() = compose.onNodeWithTag("fab").fetchSemanticsNode().boundsInRoot
        val origin = list.fetchSemanticsNode().boundsInRoot.topLeft
        val action = fab()
        val height = slot.fetchSemanticsNode().boundsInRoot.height
        // While the row is behind the fixed footer the SDK must not be attached.
        ad.assertDoesNotExist()
        fun moveRowTo(y: Float) {
            val distance = slot.fetchSemanticsNode().boundsInRoot.center.y - y
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
            compose.waitForIdle()
            val row = slot.fetchSemanticsNode().boundsInRoot
            assertEquals(y, row.center.y, 1f)
            assertEquals(height, row.height, 1f)
            val visible = ad.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(visible.top < y && visible.bottom > y)
            list.performTouchInput { click(Offset(visible.center.x, y) - origin) }
        }
        moveRowTo(action.bottom)
        moveRowTo(action.center.y)
        assertTrue(ad.fetchSemanticsNode().boundsInRoot.right < fab().left)
        assertEquals(action.right, fab().right, 1f)
        val buttonCenter = fab().center
        list.performTouchInput { click(buttonCenter - origin) }
        moveRowTo(action.top - height)
        compose.onNodeWithText("Add").assertIsDisplayed()
        moveRowTo(action.center.y)
        compose.runOnIdle {
            assertEquals(1, attachments)
            assertEquals(4, rowTaps)
            assertEquals(1, fabTaps)
        }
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
