package com.breckneck.debtbook.reminders

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.testing.launchFromFirstRunLauncher
import com.breckneck.debtbook.testing.finishLauncherActivities
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.testing.markIntroComplete
import database.AppDataBase
import entity.GoalData
import java.math.BigDecimal
import java.util.Date
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ReminderPreviewTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Test fun devMenuPostsEveryCopyAndOpensGroupedGoals() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("localReminderJourney") == "preview")
        val dao = AppDataBase(app).appDao()
        check(dao.getAllGoals().isEmpty() && dao.getAllDebts().isEmpty() && dao.getAllFinances().isEmpty())
        check(PreviewCase.entries.all { app.previewAllowed(it.channel) })
        markIntroComplete(app)
        for (id in 1..2) dao.insertGoal(GoalData(id, "Preview $id", BigDecimal.TEN, BigDecimal.ZERO, "EUR", null, Date(), null))
        app.launchFromFirstRunLauncher()
        try {
            compose.awaitRoute("Finances")
            action(R.string.settings).performClick()
            compose.awaitRoute("Settings")
            action(R.string.dev_menu).performScrollTo().performClick()
            compose.awaitRoute("DevMenu")
            action(R.string.dev_preview).performScrollTo().performClick()
            compose.awaitRoute("ReminderPreview")
            val store = HabitReminderStore(app)
            val before = store.load()
            assertEquals(HabitReminderCopy.entries.toSet(), PreviewCase.entries.mapNotNull { it.copy }.toSet())
            val published = mutableSetOf<Pair<String, String>>()
            for (case in PreviewCase.entries) for (alternate in case.variants) {
                val copy = case.text(alternate)
                action(copy.body).performScrollTo().assertIsDisplayed().performClick()
                val posted = awaitNotification(copy)
                val title = posted.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
                val body = posted.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
                assertEquals(app.getString(copy.title), title)
                assertEquals(app.getString(copy.body), body)
                assertTrue("Duplicate preview for $case", published.add(title to body))
                android.util.Log.i("ReminderPreviewTest", "$case|$alternate|$title|$body")
                val expectedActions = when (case) {
                    PreviewCase.EMPTY, PreviewCase.RECORDED -> 2
                    else -> if (case.pause) 0 else 1
                }
                assertEquals(expectedActions, posted.actions?.size ?: 0)
                if (Build.VERSION.SDK_INT >= 26) assertEquals(case.channel, posted.channelId)
            }
            assertEquals(18, published.size)
            action(R.string.dev_clear_previews).performScrollTo().performClick()
            compose.waitUntil(5_000) { previews().isEmpty() }
            action(R.string.goal_group_detail).performScrollTo().performClick()
            awaitNotification(HabitReminderCopy.GROUP.text(false)).actions.single().actionIntent.send()
            compose.waitUntil(5_000) { previews().isEmpty() && ReminderPreviews.pending.value == 1 }
            action(R.string.dev_delay).performScrollTo().performClick()
            action(R.string.finance_log).performScrollTo().performClick()
            compose.waitUntil(5_000) { ReminderPreviews.pending.value == 2 }
            compose.onNodeWithContentDescription(app.getString(R.string.back)).performClick()
            compose.awaitRoute("DevMenu")
            val group = awaitNotification(HabitReminderCopy.GROUP.text(false), 25_000)
            awaitNotification(HabitReminderCopy.FINANCE.text(false), 10_000)
            val after = store.load()
            assertEquals(before.rules, after.rules)
            assertEquals(before.claims, after.claims)
            assertEquals(before.deliveries, after.deliveries)
            assertEquals(before.history, after.history)
            assertEquals(before.lastCopyAlternates, after.lastCopyAlternates)
            group.contentIntent.send()
            compose.awaitRoute("ReminderGoals")
            compose.onNodeWithText(app.getString(R.string.goal_group)).assertIsDisplayed()
            compose.onNodeWithText("Preview 1").assertIsDisplayed()
            compose.onNodeWithText("Preview 2").assertIsDisplayed()
        } finally {
            compose.runOnUiThread { ReminderPreviews.clear(app) }
            finishLauncherActivities()
        }
    }

    private fun previews() = manager.activeNotifications.filter { it.tag == "dev-reminder" }

    private fun awaitNotification(copy: ReminderCopy, timeout: Long = 5_000): Notification {
        fun find() = previews().firstOrNull {
            it.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() == app.getString(copy.body)
        }?.notification
        compose.waitUntil(timeout) { find() != null }
        return checkNotNull(find())
    }

    private fun action(label: Int): SemanticsNodeInteraction {
        val matcher = hasText(app.getString(label), substring = true) and hasClickAction()
        compose.waitUntil(10_000) { compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1 }
        return compose.onNode(matcher)
    }
}
