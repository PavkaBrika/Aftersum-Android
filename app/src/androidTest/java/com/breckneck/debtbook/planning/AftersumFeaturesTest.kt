package com.breckneck.debtbook.planning

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.centerIn
import com.breckneck.debtbook.core.ui.clickSettingsRow
import com.breckneck.debtbook.settings.features.AftersumTool
import com.breckneck.debtbook.testing.onResumedLauncherActivity
import com.breckneck.debtbook.testing.recreateLauncherActivity
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class AftersumFeaturesTest : PlanningJourney() {
    private fun guide(examples: Boolean = true) {
        assumeTrue(!BuildConfig.PLUS_ENABLED)
        tab("settings")
        compose.onNodeWithText(str(R.string.subscription_tools)).assertDoesNotExist()
        compose.clickSettingsRow(str(R.string.features_title))
        compose.awaitRoute("AftersumFeatures")
        text(R.string.features_heading).assertIsDisplayed()
        text(R.string.features_compare).assertIsSelected()
        if (examples) {
            act(R.string.features_examples)
            text(R.string.features_examples).assertIsSelected()
        }
        noPlus()
    }

    private fun noPlus() {
        compose.onNodeWithTag("Plus").assertDoesNotExist()
        compose.onNodeWithTag("plusBuy").assertDoesNotExist()
        compose.onNodeWithTag("exampleBuy").assertDoesNotExist()
        compose.onNodeWithText(str(R.string.plus_plans)).assertDoesNotExist()
        compose.onNodeWithText("Aftersum Plus", substring = true).assertDoesNotExist()
    }

    private fun row(tag: String): SemanticsNodeInteraction =
        node(hasTestTag("features-$tag") and hasClickAction()).centerIn(node(hasTestTag("featuresScroll")))

    @Test fun comparisonRetainsTheSelectionAndSourcesWithoutChangingRecords() {
        val before = repo.getAllAppData()
        guide(examples = false)
        val debt = str(R.string.features_debt)
        node(hasContentDescription("$debt. Aftersum — ${str(R.string.features_free)}. CoinKeeper — Platinum.")).assertIsDisplayed()
        capture("comparison")
        text(R.string.features_others).performClick()
        node(hasText("Spendee") and hasClickAction()).assertIsDisplayed()
        capture("app-picker")
        node(hasText("Spendee") and hasClickAction()).performClick()
        val sync = str(R.string.features_sync)
        val missing = hasContentDescription("$sync. Aftersum — ${str(R.string.features_missing)}. Spendee — ${str(R.string.features_free)}.")
        node(missing).performScrollTo().assertIsDisplayed()
        text(R.string.features_sources).performScrollTo().performClick()
        text(R.string.features_note_spendee).performScrollTo().assertIsDisplayed()
        text(R.string.features_ads).performScrollTo().assertIsDisplayed()
        node(hasTestTag("featuresScroll")).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2000f) }
        capture("comparison-spendee")
        compose.recreateLauncherActivity()
        compose.awaitRoute("AftersumFeatures")
        node(missing).assertExists()
        text(R.string.features_note_spendee).assertExists()
        text(R.string.features_hide).performScrollTo().performClick()
        compose.onNodeWithText(str(R.string.features_note_spendee)).assertDoesNotExist()
        text(R.string.features_examples).performScrollTo().performClick()
        compose.onNodeWithTag("featureLaunch").assertDoesNotExist()
        row("preview_limits").assertTextContains(str(R.string.limits_title)).performTouchInput { click() }
        node(hasTestTag("featureLaunch") and hasText(str(R.string.features_open_limits))).assertIsDisplayed()
        back()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("featureExample").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText(str(R.string.features_open_limits)).assertDoesNotExist()
        text(R.string.features_compare).performScrollTo().performClick()
        node(missing).assertExists()
        node(hasText("Spendee") and hasClickAction()).performScrollTo().performClick()
        text(R.string.features_others).performClick()
        node(hasContentDescription(str(R.string.features_categories), substring = true)).assertExists()
        text(R.string.features_sources).performScrollTo().performClick()
        text(R.string.features_note_all).performScrollTo().assertIsDisplayed()
        // Scroll back until the illustration is partway behind the toolbar.
        val list = node(hasTestTag("featuresScroll"))
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -4000f) }
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 42f * compose.density.density) }
        text(R.string.features_title).assertIsDisplayed()
        capture("features-scroll")
        noPlus()
        assertEquals(before, repo.getAllAppData())
    }

    @Test fun eachRowOpensItsOwnSheetAndLaunchesTheMatchingTool() {
        val before = repo.getAllAppData()
        guide()
        capture("features")
        val routes = mapOf(
            AftersumTool.CHECKS to "LoanChecks", AftersumTool.COMPARISON to "FinanceComparison",
            AftersumTool.PURCHASE to "PurchaseCheck", AftersumTool.LIMITS to "FinanceLimits",
            AftersumTool.ORDERS to "FinanceOrders", AftersumTool.SPLIT to "SplitContribution",
            AftersumTool.WEEKLY to "FinanceComparison",
        )
        for (tool in AftersumTool.entries) {
            val target = row(tool.example.preview.name.lowercase()).assertTextContains(str(tool.example.title))
            if (tool == AftersumTool.WEEKLY) capture("features-end")
            target.performClick()
            node(hasTestTag("featureLaunch") and hasText(str(tool.launch)) and isEnabled())
                .assertIsDisplayed().performClick()
            compose.awaitRoute(routes.getValue(tool))
            if (tool == AftersumTool.WEEKLY) text(R.string.weekly_title).assertIsDisplayed()
            if (tool == AftersumTool.COMPARISON) text(R.string.finance_comparison_title).assertIsDisplayed()
            noPlus()
            back()
            compose.awaitRoute("AftersumFeatures")
        }
        back()
        compose.awaitRoute("Settings")
        assertEquals(before, repo.getAllAppData())
        onResumedLauncherActivity {
            assertFalse(it.plusAccount.configured)
            assertFalse(it.plusAccount.isActive.value)
            assertFalse(it.plusAccount.hasPending)
        }
    }

    @Test fun examplesPageInBothDirectionsAndLaunchOnlyTheSelectedTool() {
        val original = repo.getAllAppData()
        guide()
        row("preview_checks").performClick()
        val launch = node(hasTestTag("featureLaunch"))
        val labels = listOf(
            R.string.features_open_checks, R.string.features_open_month, R.string.features_open_purchase,
            R.string.features_open_limits, R.string.features_open_orders, R.string.features_open_split, R.string.features_open_week,
        )
        for ((index, label) in labels.withIndex()) {
            if (index == 1) node(hasTestTag("featurePages")).performTouchInput { swipeLeft() }
            if (index > 1) act(R.string.plus_next_example)
            node(hasTestTag("featureLaunch") and hasText(str(label)) and isEnabled()).assertIsDisplayed()
            noPlus()
            if (index == 0) capture("features-checks")
            if (index == 3) {
                val detail = node(hasContentDescription(str(R.string.features_limits), substring = true))
                val controls = node(hasContentDescription(str(R.string.plus_next_example)))
                val body = hasAnyDescendant(hasTestTag("featurePages")) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
                if (detail.fetchSemanticsNode().boundsInRoot.bottom > controls.fetchSemanticsNode().boundsInRoot.top) {
                    node(body).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2000f) }
                }
                assertTrue(detail.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom <=
                    controls.fetchSemanticsNode().boundsInRoot.top + 1f)
                capture("features-limits")
            }
        }
        act(R.string.plus_previous_example)
        launch.assertTextContains(str(R.string.features_open_split))
        compose.recreateLauncherActivity()
        compose.awaitRoute("AftersumFeatures")
        node(hasTestTag("featureLaunch") and hasText(str(R.string.features_open_split))).assertIsDisplayed().performClick()
        compose.awaitRoute("SplitContribution")
        back()
        compose.awaitRoute("AftersumFeatures")
        compose.onNodeWithTag("featureExample").assertDoesNotExist()
        row("preview_weekly").performClick()
        node(hasTestTag("featureLaunch") and hasText(str(R.string.features_open_week))).assertIsDisplayed()
        back()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("featureExample").fetchSemanticsNodes().isEmpty() }
        row("preview_orders").performClick()
        act(R.string.cancel)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("featureExample").fetchSemanticsNodes().isEmpty() }
        assertEquals(original, repo.getAllAppData())
    }

    @Test fun currencyFlowsToTheChosenToolAndSurvivesRecreation() {
        guide()
        act("RUB")
        compose.awaitRoute("Currencies")
        val usd = hasText("USD", substring = true) and hasClickAction()
        scrollTo(usd)
        node(usd).performClick()
        compose.awaitRoute("AftersumFeatures")
        compose.recreateLauncherActivity()
        compose.awaitRoute("AftersumFeatures")
        node(hasText("USD")).assertIsDisplayed()
        row("preview_limits").performClick()
        node(hasTestTag("featureLaunch") and isEnabled()).performClick()
        compose.awaitRoute("FinanceLimits")
        node(hasText(str(R.string.limit_add, "USD"))).assertIsDisplayed()
        back()
        compose.awaitRoute("AftersumFeatures")
        // On short screens the guide restores its scroll position at the selected tool.
        node(hasText("USD")).performScrollTo().assertIsDisplayed()
        back()
        compose.awaitRoute("Settings")
        compose.clickSettingsRow(str(R.string.features_title))
        compose.awaitRoute("AftersumFeatures")
        act(R.string.features_examples)
        node(hasText("RUB")).assertIsDisplayed()
    }

    @Test fun aStalePlusReturnCannotOpenEitherCheckoutOrChangeAdOwnership() {
        guide()
        var owned = false
        onResumedLauncherActivity {
            owned = it.removeAdsPurchase.owned.value
            it.startActivity(Intent(it, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_PLUS_RETURN
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            })
        }
        compose.awaitRoute("AftersumFeatures")
        noPlus()
        compose.onNodeWithTag("RemoveAds").assertDoesNotExist()
        onResumedLauncherActivity { assertEquals(owned, it.removeAdsPurchase.owned.value) }
    }

    @Test fun offlineDemoShowsTheIndependentLifetimePriceWithNoCheckout() {
        assumeTrue(BuildConfig.PLUS_DEMO && !BuildConfig.PLUS_ENABLED)
        assertTrue(BuildConfig.PAYMENTS_URL.isEmpty())
        assertTrue(BuildConfig.APPMETRICA_API_KEY.isEmpty())
        tab("settings")
        capture("features-settings")
        compose.clickSettingsRow(str(R.string.remove_ads))
        compose.awaitRoute("RemoveAdsPaywall")
        node(hasText(str(R.string.remove_ads_lifetime_price, str(R.string.remove_ads_promo_price, "299")))).assertIsDisplayed()
        node(hasText(str(R.string.remove_ads)) and hasClickAction()).assertIsNotEnabled()
        text(R.string.remove_ads_restore).assertIsNotEnabled()
        noPlus()
        capture("features-ads")
        back()
        compose.awaitRoute("Settings")
    }
}
