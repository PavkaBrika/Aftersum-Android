package com.breckneck.debtbook.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import com.breckneck.debtbook.core.ui.components.BubbleAddFab
import com.breckneck.debtbook.core.ui.components.BubbleScaffold
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.core.yandexAdRequest
import com.yandex.mobile.ads.common.AdTheme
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

    @Test fun bannerAndInterstitialRequestsPreferTheAppTheme() {
        for (id in listOf("demo-banner-yandex", "demo-native-content-yandex", "demo-interstitial-yandex")) {
            assertEquals(AdTheme.DARK, yandexAdRequest(id, darkTheme = true).preferredTheme)
            assertEquals(AdTheme.LIGHT, yandexAdRequest(id, darkTheme = false).preferredTheme)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun bannerBackgroundFollowsAppThemeInBothDirections() {
        val dark = mutableStateOf(false)
        compose.setContent {
            DebtBookTheme(darkTheme = dark.value) {
                BannerFrame(Modifier.testTag("frame"), radius = 16.dp, inset = bottomInset) {
                    Spacer(Modifier.fillMaxWidth().height(50.dp).background(Color.Blue))
                }
            }
        }
        for (night in listOf(false, true, false)) {
            compose.runOnIdle { dark.value = night }
            val pixels = compose.onNodeWithTag("frame").captureToImage().toPixelMap()
            val template = if (night) Color(0xFF181818) else Color.White
            assertEquals(template, pixels[pixels.width / 2, 1])
            assertEquals(Color.Blue, pixels[pixels.width / 2, pixels.height / 2])
        }
    }

    @Test fun inlineEntranceRunsOnceOutsideTheLazyRowAndRespectsDisabledMotion() {
        val attached = mutableStateOf(true)
        val animate = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val entrance = Modifier.inlineEntrance(Unit, animate.value)
            if (attached.value) Box(entrance.height(300.dp).fillMaxWidth().testTag("creative"))
        }
        fun height() = compose.onNodeWithTag("creative").fetchSemanticsNode().boundsInRoot.height
        compose.mainClock.advanceTimeBy(96)
        val partial = height()
        compose.mainClock.advanceTimeBy(320)
        val full = height()
        assertTrue(partial > 0f && partial < full)
        compose.runOnIdle { attached.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { attached.value = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(full, height(), 1f)
        compose.runOnIdle { animate.value = false }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(full, height(), 1f)
    }

    @Test fun rowScrollsBehindTheFabWithoutLosingTaps() = checkFloatingActions(withShortcut = false)

    @Test fun rowScrollsBehindBothFinanceActions() = checkFloatingActions(withShortcut = true)

    private fun checkFloatingActions(withShortcut: Boolean) {
        var attachments = 0
        var shortcutTaps = 0
        var rowTaps = 0
        var fabTaps = 0
        compose.setContent {
            DebtBookTheme {
                BubbleScaffold(
                    hostInsets = PaddingValues(bottom = 90.dp),
                    tabs = { Spacer(Modifier.height(64.dp)) },
                    floatingActionButton = {
                        Column(horizontalAlignment = Alignment.End) {
                            if (withShortcut) {
                                BubbleAddFab("Quick", { shortcutTaps++ }, Modifier.testTag("shortcut"))
                                Spacer(Modifier.height(10.dp))
                            }
                            BubbleAddFab("Add", { fabTaps++ }, Modifier.testTag("fab"), showLabel = true)
                        }
                    },
                ) { padding ->
                    LazyColumn(Modifier.fillMaxSize().testTag("list"), contentPadding = padding) {
                        item { Spacer(Modifier.fillParentMaxHeight()) }
                        item { Spacer(Modifier.height(padding.calculateBottomPadding() - 120.dp)) }
                        inlineAd({
                            Box(Modifier.fillMaxWidth().testTag("slot")) {
                                InlineBannerRow {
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
            assertEquals(action, fab())
            compose.onNodeWithText("Add").assertIsDisplayed()
        }
        moveRowTo(action.center.y)
        val crossing = ad.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(crossing.bottom >= action.bottom)
        list.performTouchInput {
            click(Offset((crossing.left + action.left) / 2f, action.center.y) - origin)
            click(action.center - origin)
        }
        moveRowTo(action.top - height * .25f)
        val row = slot.fetchSemanticsNode().boundsInRoot
        assertEquals(row, ad.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        if (withShortcut) {
            val shortcut = compose.onNodeWithTag("shortcut").fetchSemanticsNode().boundsInRoot
            moveRowTo(shortcut.center.y)
            assertEquals(height, ad.fetchSemanticsNode().boundsInRoot.height, 1f)
            list.performTouchInput { click(shortcut.center - origin) }
        }
        moveRowTo(action.top - height * 1.5f)
        val full = ad.fetchSemanticsNode().boundsInRoot
        assertEquals(height, full.height, 1f)
        list.performTouchInput { click(full.bottomRight - Offset(2f, 2f) - origin) }
        moveRowTo(action.center.y)
        list.performTouchInput { click(action.center - origin) }
        compose.runOnIdle {
            assertEquals(1, attachments)
            assertEquals(2, rowTaps)
            assertEquals(2, fabTaps)
            assertEquals(if (withShortcut) 1 else 0, shortcutTaps)
        }
    }

    @Test fun stickyBannerEntersOnceAndDoesNotRetainSpaceOnRemoval() {
        val loaded = mutableStateOf(false)
        val refresh = mutableStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxWidth().testTag("slot")) {
                if (loaded.value) StickyBannerCard(12.dp, framed = true, refresh = refresh.value, animate = true) {
                    Box(Modifier.fillMaxWidth().height(50.dp))
                }
            }
        }
        val slot = compose.onNodeWithTag("slot")
        slot.assertHeightIsEqualTo(0.dp)
        compose.runOnIdle { loaded.value = true }
        compose.mainClock.advanceTimeBy(96)
        val intermediate = slot.fetchSemanticsNode().boundsInRoot.height
        compose.mainClock.advanceTimeBy(320)
        slot.assertHeightIsEqualTo(68.dp)
        assertTrue(intermediate > 0 && intermediate < slot.fetchSemanticsNode().boundsInRoot.height)
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithTag("bannerLoading").assertDoesNotExist()
        compose.runOnIdle { refresh.value++ }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("bannerLoading").assertIsDisplayed()
        slot.assertHeightIsEqualTo(68.dp)
        compose.runOnIdle { loaded.value = false }
        compose.mainClock.advanceTimeByFrame()
        slot.assertHeightIsEqualTo(0.dp)
        compose.onNodeWithTag("bannerLoading").assertDoesNotExist()
    }

    @Test fun stickyBannerWithoutAnimationsIsImmediatelyUsable() {
        var taps = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            StickyBannerCard(12.dp, framed = true, animate = false) {
                Box(Modifier.fillMaxWidth().height(50.dp).testTag("ad").clickable { taps++ })
            }
        }
        compose.onNodeWithTag("bannerLoading").assertDoesNotExist()
        compose.onNodeWithTag("ad").assertHeightIsEqualTo(50.dp).performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun firstPaintCoversTheLoaderAndReceivesTheTapImmediately() {
        val painted = mutableStateOf(false)
        var taps = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            StickyBannerCard(12.dp, framed = true, animate = true) {
                val color = if (painted.value) Color.Blue else Color.Transparent
                Box(Modifier.fillMaxWidth().height(50.dp).background(color).testTag("ad").clickable { taps++ })
            }
        }
        compose.mainClock.advanceTimeBy(400)
        val line = compose.onNodeWithTag("bannerLoading")
        val ad = compose.onNodeWithTag("ad")
        line.assertIsDisplayed()
        fun center() = ad.captureToImage().toPixelMap().run { this[width / 2, height / 2] }
        assertTrue(center() != Color.White)
        compose.runOnIdle { painted.value = true }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(Color.Blue, center())
        ad.performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, taps) }
        compose.mainClock.advanceTimeBy(8_000)
        line.assertDoesNotExist()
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
