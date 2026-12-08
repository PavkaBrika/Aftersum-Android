package com.breckneck.debtbook.goal

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.theme.DebtBookTheme
import com.breckneck.debtbook.goal.create.CreateGoalsState
import com.breckneck.debtbook.goal.create.model.CreateGoalUi
import com.breckneck.debtbook.goal.create.screen.CreateGoalsContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GoalCoverMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun photoKeepsItsFullWidthWhileOpeningAndClosing() {
        val empty = CreateGoalsState.initial().copy(
            goal = CreateGoalUi(currency = "RUB"),
            isEditMode = true,
            isInitialized = true,
        )
        val cover = empty.copy(
            goal = empty.goal.copy(imagePath = "android.resource://android/${android.R.drawable.ic_menu_gallery}"),
        )
        val state = mutableStateOf(empty)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = compose.onNodeWithContentDescription(context.getString(R.string.goal_s_photo), useUnmergedTree = true)
        compose.setContent {
            DebtBookTheme { CreateGoalsContent(state.value, onAction = {}) }
        }

        photo.assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { state.value = cover }
            compose.mainClock.advanceTimeBy(96)
            val opening = photo.fetchSemanticsNode().boundsInRoot
            compose.mainClock.advanceTimeBy(300)
            val open = photo.fetchSemanticsNode().boundsInRoot
            assertEquals(open.left, opening.left, 1f)
            assertEquals(open.width, opening.width, 1f)
            assertTrue("Opening shows part of the photo's height", opening.height > 0f && opening.height < open.height)

            compose.runOnIdle { state.value = empty }
            compose.mainClock.advanceTimeBy(96)
            val closing = photo.fetchSemanticsNode().boundsInRoot
            assertEquals(open.left, closing.left, 1f)
            assertEquals(open.width, closing.width, 1f)
            assertTrue("Closing shows part of the photo's height", closing.height > 0f && closing.height < open.height)
            compose.mainClock.advanceTimeBy(300)
            photo.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }
}
