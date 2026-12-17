package com.breckneck.debtbook.core.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.breckneck.debtbook.core.navigation.RouteResumed

internal fun ComposeTestRule.awaitRoute(route: String, timeoutMillis: Long = 10_000) {
    val currentRoute = hasTestTag(route) and SemanticsMatcher.expectValue(RouteResumed, true)
    waitUntil(timeoutMillis) {
        onAllNodes(currentRoute).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() &&
            onNode(currentRoute).isDisplayed()
    }
}

/** Settings scrolls behind the floating tabs. Scroll until the whole row is tappable. */
internal fun ComposeTestRule.clickSettingsRow(label: String) {
    val matcher = hasText(label) and hasClickAction()
    val row = onNode(matcher).performScrollTo()
    val bottom = onNodeWithTag("bottomTab-settings").fetchSemanticsNode().boundsInRoot.top
    val rect = row.fetchSemanticsNode().boundsInRoot
    if (rect.bottom >= bottom) {
        onNode(hasScrollAction() and hasAnyDescendant(matcher))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, rect.bottom - bottom + rect.height / 2) }
    }
    check(row.fetchSemanticsNode().boundsInRoot.bottom <= bottom)
    row.performClick()
}

internal fun ComposeTestRule.routeIsVisible(route: String): Boolean = onNodeWithTag(route).isDisplayed()

/** Bubble tabs and floating actions can cover an item that is technically in the viewport. */
internal fun SemanticsNodeInteraction.centerIn(list: SemanticsNodeInteraction): SemanticsNodeInteraction {
    val row = performScrollTo().fetchSemanticsNode()
    val distance = row.boundsInRoot.center.y - list.fetchSemanticsNode().boundsInRoot.center.y
    list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
    return assertIsDisplayed()
}

/** Bubble sheets enable vertical scroll only when the content fills the window. */
internal fun SemanticsNodeInteraction.revealSheetItem(): SemanticsNodeInteraction {
    if (hasAnyAncestor(hasScrollAction()).matches(fetchSemanticsNode())) performScrollTo()
    return assertIsDisplayed()
}
