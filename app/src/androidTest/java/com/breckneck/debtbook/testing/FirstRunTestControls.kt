package com.breckneck.debtbook.testing

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.app.App
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute

internal fun markIntroComplete(context: Context) =
    (context.applicationContext as App).onboarding.skip()

internal fun resetFirstRun(context: Context) =
    (context.applicationContext as App).onboarding.resetForTest()

internal fun ComposeTestRule.onboardingAction(context: Context, @StringRes label: Int): SemanticsNodeInteraction {
    val action = hasText(context.getString(label)) and hasClickAction() and isEnabled()
    waitUntil(15_000) { onAllNodes(action).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1 }
    return onNode(action)
}

internal fun ComposeTestRule.startFirstEntry(context: Context) {
    awaitRoute("OnboardingWelcome")
    onboardingAction(context, R.string.first_entry_start).performScrollTo().performClick()
    awaitFirstEntryChoice(context)
}

internal fun ComposeTestRule.awaitFirstEntryChoice(context: Context) {
    awaitRoute("OnboardingWelcome")
    onboardingAction(context, R.string.finance_add_expense).assertExists()
}

internal fun ComposeTestRule.openFirstRunRestore(context: Context) {
    awaitRoute("OnboardingWelcome")
    onboardingAction(context, R.string.first_entry_restore).performScrollTo().performClick()
    onboardingAction(context, R.string.first_entry_file).assertExists()
}

internal fun Context.launchFromFirstRunLauncher() {
    val launcher = requireNotNull(packageManager.getLaunchIntentForPackage(packageName))
    startActivity(launcher.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
}

internal fun onResumedLauncherActivity(action: (MainActivity) -> Unit) {
    val monitor = ActivityLifecycleMonitorRegistry.getInstance()
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        action(monitor.getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().single())
    }
}

internal fun finishLauncherActivities() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val monitor = ActivityLifecycleMonitorRegistry.getInstance()
    instrumentation.runOnMainSync {
        Stage.values().flatMap(monitor::getActivitiesInStage).filterIsInstance<MainActivity>()
            .distinct().forEach { it.finish() }
    }
    instrumentation.waitForIdleSync()
}

internal fun ComposeTestRule.recreateLauncherActivity() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
    lateinit var previous: MainActivity
    onResumedLauncherActivity {
        previous = it
        it.recreate()
    }
    waitUntil(10_000) {
        var resumed = false
        instrumentation.runOnMainSync {
            resumed = lifecycle.getActivitiesInStage(Stage.RESUMED).any { it is MainActivity && it !== previous }
        }
        resumed
    }
}
