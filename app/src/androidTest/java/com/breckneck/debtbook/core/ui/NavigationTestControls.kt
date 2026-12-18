package com.breckneck.debtbook.core.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import com.breckneck.debtbook.core.navigation.RouteResumed

internal fun ComposeTestRule.awaitRoute(route: String, timeoutMillis: Long = 10_000) {
    val currentRoute = hasTestTag(route) and SemanticsMatcher.expectValue(RouteResumed, true)
    waitUntil(timeoutMillis) {
        onAllNodes(currentRoute).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() &&
            onNode(currentRoute).isDisplayed()
    }
}

internal fun ComposeTestRule.routeIsVisible(route: String): Boolean = onNodeWithTag(route).isDisplayed()

// Compact sheets fit all their content and do not expose a scroll action.
internal fun SemanticsNodeInteraction.scrollIntoViewIfNeeded(): SemanticsNodeInteraction {
    if (!isDisplayed()) performScrollTo()
    return assertIsDisplayed()
}
