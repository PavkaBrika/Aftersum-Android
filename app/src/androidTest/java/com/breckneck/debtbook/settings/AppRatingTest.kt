package com.breckneck.debtbook.settings

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.net.MailTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.BuildConfig
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.settings.rating.AppRatingPrompt
import com.breckneck.debtbook.settings.rating.appReviewIntent
import com.breckneck.deptbook.domain.util.LedgerDate
import database.AppDataBase
import entity.FinanceCategoryData
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import util.FinanceCategoryStateData

class AppRatingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val legacyPromptKey = "debts_quantity_for_app_rate_dialog_show"
    private val remainingKey = "saves_until_rating_prompt"
    private val activeDaysKey = "rating_save_days"
    private val dismissedKey = "rating_prompts_dismissed"
    private val dismissedAtKey = "first_rating_prompt_dismissed_at"
    private val repeatReadyKey = "repeat_rating_prompt_ready"
    private val ratedKey = "app_rate"
    private val promptKeys = listOf(legacyPromptKey, remainingKey, activeDaysKey, dismissedKey,
        dismissedAtKey, repeatReadyKey, ratedKey)
    private val pinKey = "pin_code_is_enabled"
    private lateinit var originalPrefs: Map<String, *>

    @Before fun prepareSettings() {
        originalPrefs = prefs.all
        prefs.edit().apply {
            promptKeys.forEach { remove(it) }
            putBoolean(pinKey, false)
            putInt(legacyPromptKey, Int.MAX_VALUE)
        }.commit()
    }

    @After fun restoreSettings() {
        val edit = prefs.edit()
        for (key in promptKeys + pinKey) {
            when (val old = originalPrefs[key]) {
                is Boolean -> edit.putBoolean(key, old)
                is Int -> edit.putInt(key, old)
                is Long -> edit.putLong(key, old)
                is Set<*> -> edit.putStringSet(key, old.filterIsInstance<String>().toSet())
                else -> edit.remove(key)
            }
        }
        edit.commit()
    }

    @Test fun settingsRatingKeepsTheDraftWhenActivityIsRecreated() {
        val mail = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_SENDTO).apply { addDataScheme("mailto") }, null, true,
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                openRatingFromSettings()
                val reviewBack = compose.onNode(
                    hasAnyAncestor(isDialog()) and hasContentDescription(context.getString(R.string.back)),
                )
                reviewBack.assertDoesNotExist()
                action(R.string.continue_b).assertIsNotEnabled()
                star(2).performClick().assertIsSelected()
                action(R.string.continue_b).performClick()
                val review = "Отзыв & + 100%\nDeuxième ligne"
                awaitNode(hasSetTextAction()).performTextInput(review)

                scenario.recreate()

                compose.onNodeWithText(context.getString(R.string.rating_score, 2)).assertExists()
                compose.onNode(hasSetTextAction()).assertTextContains(review)
                reviewBack.performScrollTo().performClick().assertDoesNotExist()
                star(2).assertIsSelected()
                action(R.string.continue_b).performClick()
                awaitNode(hasSetTextAction()).assertTextContains(review)
                action(R.string.continue_b).performScrollTo().performClick().assertDoesNotExist()
                assertEquals(1, mail.hits)
                assertFalse(prefs.contains(dismissedKey))
            }
        } finally {
            instrumentation.removeMonitor(mail)
        }
    }

    @Test fun fourAndFiveStarsOpenTheStore() {
        val market = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("market") }, null, true,
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                for (rating in 4..5) {
                    openRatingFromSettings()
                    star(rating).performClick().assertIsSelected()
                    action(R.string.continue_b).performClick().assertDoesNotExist()
                }
                assertEquals(2, market.hits)
                assertTrue(prefs.getBoolean(ratedKey, false))
            }
        } finally {
            instrumentation.removeMonitor(market)
        }
    }

    @Test fun bothStepsUseContinueAndIgnoreOutsideTapsAndSwipes() {
        ActivityScenario.launch(MainActivity::class.java).use {
            openRatingFromSettings()
            for (rating in 1..5) {
                star(rating).performClick()
                action(R.string.continue_b).assertIsEnabled()
            }
            assertIgnoresOutsideTapAndSwipe(R.string.rate_app)
            star(2).performClick()
            action(R.string.continue_b).performClick()
            awaitNode(hasSetTextAction())
            action(R.string.continue_b).assertIsEnabled()
            assertIgnoresOutsideTapAndSwipe(R.string.rating_review_title)
            pressBack()
            star(2).assertIsSelected()
            pressBack()
            compose.onNode(isDialog()).assertDoesNotExist()
            action(R.string.rate_app).assertExists()
        }
    }

    @Test fun backFromReviewLetsTheUserChangeToFiveStars() {
        val market = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme("market") }, null, true,
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                openRatingFromSettings()
                star(1).performClick()
                action(R.string.continue_b).performClick()
                awaitNode(hasSetTextAction())

                pressBack()
                star(1).assertIsSelected()
                star(5).performClick().assertIsSelected()
                action(R.string.continue_b).performClick().assertDoesNotExist()
                assertEquals(1, market.hits)
            }
        } finally {
            instrumentation.removeMonitor(market)
        }
    }

    @Test fun dismissedUnconfirmedRatingCanBeOfferedOnceMore() {
        val prompt = enableAutomaticPrompts()
        reachFirstPrompt(prompt)
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1))).performClick()
            pressBack()
            star(1).assertDoesNotExist()
            assertFalse(prefs.getBoolean(ratedKey, false))
            assertEquals(1, prefs.getInt(dismissedKey, -1))
            assertEquals(20, prefs.getInt(remainingKey, -1))
            val dismissedAt = prefs.getLong(dismissedAtKey, 0)
            assertTrue(dismissedAt > 0)

            val eligibleAt = dismissedAt + TimeUnit.DAYS.toMillis(14)
            repeat(19) { prompt.recordSave(eligibleAt) }
            star(1).assertDoesNotExist()
            prompt.recordSave(eligibleAt)
            awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1))).assertIsEnabled()
            pressBack()
            star(1).assertDoesNotExist()
            assertEquals(2, prefs.getInt(dismissedKey, -1))
        }
    }

    @Test fun automaticRatingConfirmationKeepsTheDraftAndStopsFurtherPrompts() {
        val prompt = enableAutomaticPrompts()
        val first = reachFirstPrompt(prompt)
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1))).performClick()
            action(R.string.continue_b).performClick()
            awaitNode(hasSetTextAction())
            pressBack()
            star(1).assertIsSelected()
            pressBack()
            star(1).assertDoesNotExist()
            assertTrue(prefs.getBoolean(ratedKey, false))
        }
        repeat(25) { prompt.recordSave(first + TimeUnit.DAYS.toMillis(15)) }
        assertFalse(prompt.isDue())
    }

    @Test fun confirmingRatingFromSettingsCancelsTheRepeat() {
        val prompt = enableAutomaticPrompts()
        val first = reachFirstPrompt(prompt)
        prompt.dismissAutomaticPrompt(first)
        ActivityScenario.launch(MainActivity::class.java).use {
            openRatingFromSettings()
            star(2).performClick()
            action(R.string.continue_b).performClick()
            awaitNode(hasSetTextAction())
            assertTrue(prefs.getBoolean(ratedKey, false))
        }
        repeat(25) { prompt.recordSave(first + TimeUnit.DAYS.toMillis(15)) }
        assertFalse(prompt.isDue())
    }

    @Test fun debtFinanceAndGoalSavesShareThePersistedCounter() {
        val prompt = enableAutomaticPrompts()
        repeat(6) { prompt.recordSave(testDay(1)) }
        prompt.recordSave(testDay(2))
        val dao = AppDataBase(context).appDao()
        val name = "Rating prompt test"
        val categoryId = dao.insertFinanceCategory(
            FinanceCategoryData(0, name, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA),
        ).toInt()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                action(R.string.finances).performClick()
                action(R.string.expenses).performClick()
                awaitNode(hasText(context.getString(R.string.finance_add_expense)) and hasClickAction()).performClick()
                awaitNode(withInputLabel(R.string.sum)).performScrollTo().performTextReplacement("15")
                action(R.string.category).performScrollTo().performClick()
                awaitNode(hasText(name) and hasClickAction()).performScrollTo()
                    .performSemanticsAction(SemanticsActions.OnClick)
                awaitNode(hasText(name) and actionMatcher(R.string.category))
                action(R.string.finance_save_entry).performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("Finances")
                assertEquals(2, prefs.getInt(remainingKey, -1))

                action(R.string.goals).performClick()
                compose.onNodeWithTag("addGoalButton").performClick()
                compose.awaitRoute("GoalForm")
                awaitNode(actionMatcher(R.string.goal_create)).performClick()
                assertEquals(2, prefs.getInt(remainingKey, -1))
                awaitNode(withInputLabel(R.string.name)).performScrollTo().performTextReplacement(name)
                awaitNode(withInputLabel(R.string.goal_target_amount)).performScrollTo().performTextReplacement("100")
                action(R.string.goal_create).performClick()
                compose.awaitRoute("GoalDetails")
                assertEquals(1, prefs.getInt(remainingKey, -1))
                star(1).assertDoesNotExist()
            }

            ActivityScenario.launch(MainActivity::class.java).use {
                star(1).assertDoesNotExist()
                action(R.string.debts).performClick()
                compose.onNodeWithTag("addHumanButton").performClick()
                awaitNode(withInputLabel(R.string.sum)).performTextReplacement("25")
                compose.onNodeWithTag("humanNameEditText").performScrollTo().performTextReplacement(name)
                compose.onNodeWithTag("setFinanceButton").performClick()
                awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1)))
                compose.awaitRoute("DebtPerson")
                pressBack()
                star(1).assertDoesNotExist()
                assertEquals(20, prefs.getInt(remainingKey, -1))
            }
        } finally {
            dao.getAllFinanceCategories().filter { it.id == categoryId }.forEach(dao::deleteFinanceCategory)
            dao.getAllGoals().filter { it.name == name }.forEach(dao::deleteGoal)
            dao.getAllHuman().filter { it.name == name }.forEach {
                dao.deleteDebtsByHumanId(it.id)
                dao.deleteHumanById(it.id)
            }
        }
    }

    @Test fun tenSavesOnTwoDaysWaitForASaveOnAThirdDay() {
        val prompt = enableAutomaticPrompts()
        repeat(9) { prompt.recordSave(testDay(1)) }
        prompt.recordSave(testDay(2))
        assertFalse(prompt.isDue())
        prompt.recordSave(testDay(1))
        assertFalse(prompt.isDue())
        prompt.recordSave(testDay(3))
        assertTrue(AppRatingPrompt(context).isDue())
    }

    @Test fun repeatWaitsUntilASaveAtLeastFourteenDaysAfterDismissal() {
        val prompt = enableAutomaticPrompts()
        val first = reachFirstPrompt(prompt)
        prompt.dismissAutomaticPrompt(first)
        val eligibleAt = first + TimeUnit.DAYS.toMillis(14)
        repeat(20) { prompt.recordSave(eligibleAt - 1) }
        assertFalse(prompt.isDue())
        val restarted = AppRatingPrompt(context)
        restarted.recordSave(eligibleAt)
        assertTrue(restarted.isDue())
        restarted.dismissAutomaticPrompt(eligibleAt)
        repeat(25) { restarted.recordSave(eligibleAt + TimeUnit.DAYS.toMillis(14)) }
        assertFalse(restarted.isDue())
        assertEquals(2, prefs.getInt(dismissedKey, -1))
    }

    @Test fun oldDismissalWithUnknownOutcomeDoesNotCauseARepeat() {
        prefs.edit().putInt(legacyPromptKey, 20).commit()
        val prompt = AppRatingPrompt(context)
        repeat(40) { prompt.recordSave(testDay(it % 3 + 1)) }
        assertFalse(prompt.isDue())
    }

    private fun enableAutomaticPrompts(): AppRatingPrompt {
        prefs.edit().remove(legacyPromptKey).commit()
        return AppRatingPrompt(context)
    }

    private fun reachFirstPrompt(prompt: AppRatingPrompt): Long {
        repeat(8) { prompt.recordSave(testDay(1)) }
        prompt.recordSave(testDay(2))
        val third = testDay(3)
        prompt.recordSave(third)
        return third
    }

    private fun testDay(day: Int): Long = requireNotNull(LedgerDate.localDate("2026-01-0$day")).time

    private fun withInputLabel(id: Int) = hasSetTextAction() and hasText(context.getString(id))

    @Test fun mailtoContainsTheVersionRatingAndUnchangedReviewText() {
        val review = "Сбой при 100%: вопрос? a+b & x=y\nВторая строка 🙂"
        for (rating in 1..3) {
            val intent = appReviewIntent(context, rating, review)
            assertEquals(Intent.ACTION_SENDTO, intent.action)
            val mail = MailTo.parse(intent.dataString!!)
            val score = context.getString(R.string.rating_score, rating)
            assertEquals("pavlikbrichkin@yandex.ru", mail.to)
            assertEquals(context.getString(R.string.rating_email_subject, BuildConfig.VERSION_NAME), mail.subject)
            assertEquals("$score\r\n\r\n${review.replace("\n", "\r\n")}", mail.body)
            assertEquals(mail.subject, intent.getStringExtra(Intent.EXTRA_SUBJECT))
            assertEquals("$score\n\n$review", intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    private fun assertIgnoresOutsideTapAndSwipe(title: Int) {
        val dialog = compose.onNode(isDialog())
        compose.onNodeWithContentDescription(context.getString(R.string.cancel)).assertDoesNotExist()
        dialog.performTouchInput { click(Offset(centerX, 32.dp.toPx())) }
        dialog.assertExists()
        compose.onNode(hasText(context.getString(title)) and hasAnyAncestor(isDialog())).performTouchInput {
            swipe(center, center + Offset(0f, 120.dp.toPx()))
        }
        dialog.assertExists()
    }

    private fun openRatingFromSettings() {
        action(R.string.settings).performClick()
        // Scroll the About group clear of the floating navigation bar.
        awaitNode(hasText(context.getString(R.string.app_version))).performScrollTo()
        action(R.string.rate_app).performClick()
        awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1)))
    }

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(5_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return compose.onNode(matcher)
    }

    private fun action(id: Int) = compose.onNode(actionMatcher(id))

    private fun actionMatcher(id: Int) = hasText(context.getString(id)) and hasClickAction()

    private fun star(rating: Int) = compose.onNodeWithContentDescription(context.getString(R.string.settings_rating, rating))
}
