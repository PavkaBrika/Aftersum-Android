package com.breckneck.debtbook.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BubbleActionsMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test fun backAndSelectionReturnToTheSameSharedPill() {
        var opens = 0
        var edits = 0
        var shares = 0
        compose.setContent {
            DebtBookTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                    BubbleActionsMenu("More", 48.dp, onOpen = { opens++ }, leadingAction = {
                        IconButton({ shares++ }) { Text("Share") }
                    }) { dismiss ->
                        BubbleActionItem("Edit", Icons.Outlined.Edit, { dismiss(); edits++ })
                    }
                }
            }
        }
        val more = compose.onNodeWithContentDescription("More")
        val edit = compose.onNodeWithText("Edit")
        val share = compose.onNodeWithText("Share")
        val original = more.fetchSemanticsNode().boundsInRoot
        share.performClick()
        edit.assertDoesNotExist()
        more.performClick()
        edit.assertIsDisplayed().assertHasClickAction()
        pressBack()
        edit.assertDoesNotExist()
        assertEquals(0, edits)
        more.performClick()
        edit.performClick()
        edit.assertDoesNotExist()
        assertEquals(original, more.fetchSemanticsNode().boundsInRoot)
        share.performClick()
        compose.runOnIdle {
            assertEquals(2, opens)
            assertEquals(1, edits)
            assertEquals(2, shares)
        }
    }

    @Test fun shortMenuOpensOverTheStationaryTitle() {
        compose.setContent {
            DebtBookTheme {
                Box(Modifier.fillMaxSize()) {
                    BubbleTopBar("Долг", {}, PaddingValues(0.dp), Modifier.width(320.dp)) { diameter ->
                        BubbleActionsMenu("More", diameter) { dismiss ->
                            BubbleActionItem("Журнал", Icons.Outlined.Edit, dismiss)
                        }
                    }
                }
            }
        }

        val title = compose.onNodeWithText("Долг")
        val original = title.fetchSemanticsNode().positionOnScreen
        compose.onNodeWithContentDescription("More").performClick()
        val item = compose.onNodeWithText("Журнал").assertIsDisplayed().fetchSemanticsNode()
        val heading = title.assertIsDisplayed().fetchSemanticsNode()
        assertEquals(original, heading.positionOnScreen)
        assertTrue(item.positionOnScreen.x < original.x + heading.size.width)
        assertTrue(item.positionOnScreen.y < original.y + heading.size.height / 2)
        pressBack()
        assertEquals(original, title.assertIsDisplayed().fetchSemanticsNode().positionOnScreen)
    }

    @Test fun wideMenuStaysAtTheTopAndClearsBackAtLargeFontScale() {
        val label = "Удалить карточку человека"
        var backLabel = ""
        compose.setContent {
            val large = Density(LocalDensity.current.density, fontScale = 1.3f)
            CompositionLocalProvider(LocalDensity provides large, LocalLayoutDirection provides LayoutDirection.Ltr) {
                DebtBookTheme {
                    backLabel = stringResource(R.string.back)
                    Box(Modifier.fillMaxSize()) {
                        BubbleTopBar("Мастерская", {}, PaddingValues(0.dp), Modifier.width(360.dp)) { diameter ->
                            BubbleActionsMenu("More", diameter, leadingAction = {
                                IconButton({}) { Text("Share") }
                            }) { dismiss ->
                                BubbleActionItem(label, Icons.Outlined.Edit, dismiss)
                            }
                        }
                    }
                }
            }
        }

        val back = compose.onNodeWithContentDescription(backLabel).fetchSemanticsNode()
        val gap = with(compose.density) { 8.dp.roundToPx() }
        val leftLimit = back.positionOnScreen.x + back.size.width + gap
        val title = compose.onNodeWithText("Мастерская")
        val original = title.fetchSemanticsNode().positionOnScreen
        compose.onNodeWithContentDescription("More").performClick()
        val item = compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode()
        assertTrue("Menu must clear Back by 8 dp", item.positionOnScreen.x >= leftLimit - 1)
        val heading = title.assertIsDisplayed().fetchSemanticsNode()
        assertEquals(original, heading.positionOnScreen)
        assertTrue(item.positionOnScreen.y < back.positionOnScreen.y + back.size.height / 2)
        assertTrue(item.positionOnScreen.x < original.x + heading.size.width)
    }

    @Test fun secondDownOnTheOldTriggerCannotChooseTheRevealingRow() {
        var choices = 0
        compose.setContent {
            DebtBookTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                    BubbleActionsMenu("More", 48.dp) { dismiss ->
                        BubbleActionItem("Edit", Icons.Outlined.Edit, { dismiss(); choices++ })
                    }
                }
            }
        }

        val row = compose.onNodeWithText("Edit")
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithContentDescription("More").performClick()
            compose.mainClock.advanceTimeBy(64)
            row.performTouchInput { click(center.copy(x = right - 20.dp.toPx())) }
            assertEquals(0, choices)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        row.assertIsDisplayed().performTouchInput { click() }
        row.assertDoesNotExist()
        assertEquals(1, choices)
    }

    @Test fun compactTriggerIgnoresDisabledAndCancelledTapsAndDoesNotReopenOnEnable() {
        val enabled = mutableStateOf(false)
        var opens = 0
        compose.setContent {
            DebtBookTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                    BubbleActionsMenu("More", 36.dp, enabled = enabled.value, onOpen = { opens++ }) { dismiss ->
                        BubbleActionItem("Edit", Icons.Outlined.Edit, dismiss)
                    }
                }
            }
        }
        val more = compose.onNodeWithContentDescription("More")
        val edit = compose.onNodeWithText("Edit")
        more.assertIsNotEnabled()
        compose.runOnIdle { enabled.value = true }
        more.performTouchInput { down(center); cancel() }
        edit.assertDoesNotExist()
        more.performClick()
        edit.assertIsDisplayed()
        compose.runOnIdle { enabled.value = false }
        edit.assertDoesNotExist()
        compose.runOnIdle { enabled.value = true }
        more.assertIsDisplayed()
        edit.assertDoesNotExist()
        assertEquals(1, opens)
    }
}
