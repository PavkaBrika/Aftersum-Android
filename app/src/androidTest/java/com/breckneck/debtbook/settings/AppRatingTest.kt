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
import database.AppDataBase
import entity.FinanceCategoryData
import util.FinanceCategoryStateData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class AppRatingTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val prefs = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val legacyPromptKey = "debts_quantity_for_app_rate_dialog_show"
    private val remainingKey = "saves_until_rating_prompt"
    private val dismissedKey = "rating_prompts_dismissed"
    private val pinKey = "pin_code_is_enabled"
    private lateinit var originalPrefs: Map<String, *>

    @Before fun prepareSettings() {
        originalPrefs = prefs.all
        prefs.edit().putBoolean(pinKey, false).putInt(legacyPromptKey, Int.MAX_VALUE)
            .remove(remainingKey).remove(dismissedKey).commit()
    }

    @After fun restoreSettings() {
        val edit = prefs.edit()
        for (key in listOf(pinKey, legacyPromptKey, remainingKey, dismissedKey)) {
            when (val old = originalPrefs[key]) {
                is Boolean -> edit.putBoolean(key, old)
                is Int -> edit.putInt(key, old)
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

    @Test fun automaticPromptAdvancesOnceAfterTheReviewStep() {
        prefs.edit().remove(legacyPromptKey).commit()
        val prompt = AppRatingPrompt(context)
        repeat(10) { prompt.recordSave() }
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitNode(hasContentDescription(context.getString(R.string.settings_rating, 1))).performClick()
            action(R.string.continue_b).performClick()
            awaitNode(hasSetTextAction())
            pressBack()
            star(1).assertIsSelected()
            assertEquals(0, prefs.getInt(remainingKey, -1))
            pressBack()
            compose.onNode(isDialog()).assertDoesNotExist()
            assertEquals(20, prefs.getInt(remainingKey, -1))
            assertEquals(1, prefs.getInt(dismissedKey, -1))
        }
    }

    @Test fun debtFinanceAndGoalSavesShareThePersistedCounter() {
        prefs.edit().remove(legacyPromptKey).commit()
        val prompt = AppRatingPrompt(context)
        repeat(7) { prompt.recordSave() }
        val dao = AppDataBase(context).appDao()
        val name = "Rating prompt test"
        val categoryId = dao.insertFinanceCategory(
            FinanceCategoryData(0, name, FinanceCategoryStateData.EXPENSE, "#C5E1A5", 0x1F4DA),
        ).toInt()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                action(R.string.finances).performClick()
                awaitNode(actionMatcher(R.string.finance_add_expense)).performClick()
                awaitNode(withInputLabel(R.string.sum)).performScrollTo().performTextReplacement("15")
                awaitNode(hasText(name) and hasClickAction()).performScrollTo()
                    .performSemanticsAction(SemanticsActions.OnClick)
                compose.onNode(hasText(name) and hasClickAction()).assertIsSelected()
                action(R.string.finance_save_entry).performSemanticsAction(SemanticsActions.OnClick)
                compose.awaitRoute("Finances")
                assertEquals(2, prefs.getInt(remainingKey, -1))

                action(R.string.goals).performClick()
                awaitNode(actionMatcher(R.string.goal_new)).performClick()
                awaitNode(actionMatcher(R.string.goal_save)).performClick()
                assertEquals(2, prefs.getInt(remainingKey, -1))
                awaitNode(withInputLabel(R.string.name)).performScrollTo().performTextReplacement(name)
                awaitNode(withInputLabel(R.string.goal_target_amount)).performScrollTo().performTextReplacement("100")
                action(R.string.goal_save).performClick()
                compose.awaitRoute("Goals")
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
                pressBack()
                star(1).assertDoesNotExist()
                compose.awaitRoute("DebtPerson")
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

    @Test fun oldDismissalsCountTowardTheNewLimit() {
        prefs.edit().putInt(legacyPromptKey, 20).commit()
        val prompt = AppRatingPrompt(context)
        repeat(19) { prompt.recordSave() }
        assertFalse(prompt.isDue())
        prompt.recordSave()
        assertTrue(AppRatingPrompt(context).isDue())
        prompt.dismissAutomaticPrompt()
        repeat(30) { prompt.recordSave() }
        assertFalse(prompt.isDue())
        assertEquals(2, prefs.getInt(dismissedKey, -1))
    }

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
