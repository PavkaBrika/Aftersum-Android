package com.breckneck.debtbook.goal

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.goal.main.mapper.formatGoalMoney
import database.AppDataBase
import entity.GoalData
import entity.GoalDepositData
import java.io.File
import java.util.Date
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CompletedGoalJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dao get() = AppDataBase(context).appDao()
    private val prefs get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private lateinit var savedPreferences: Map<String, *>
    private val goalIds = mutableListOf<Int>()
    private var cover: File? = null

    @Before fun prepare() {
        savedPreferences = prefs.all
        val dark = InstrumentationRegistry.getArguments().getString("bubbleTheme") == "dark"
        prefs.edit().putBoolean("pin_code_is_enabled", false).putBoolean("ads_disabled", true)
            .putString("app_theme", if (dark) "DARK" else "LIGHT")
            .putInt("debts_quantity_for_app_rate_dialog_show", Int.MAX_VALUE).commit()
    }

    @After fun cleanup() {
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).forEach { it.finish() }
        }
        goalIds.forEach { id -> dao.getGoal(id)?.let(dao::deleteGoal) }
        cover?.delete()
        val editor = prefs.edit()
        for (key in listOf("pin_code_is_enabled", "ads_disabled", "app_theme", "debts_quantity_for_app_rate_dialog_show")) {
            when (val old = savedPreferences[key]) {
                is Boolean -> editor.putBoolean(key, old)
                is Int -> editor.putInt(key, old)
                is String -> editor.putString(key, old)
                null -> editor.remove(key)
            }
        }
        editor.commit()
    }

    @Test fun removingDepositsAndWithdrawalRecalculatesSavingsAndGoalStatus() {
        val name = "Travel fund"
        val id = seed(name, "100", "0", "EUR")
        val now = System.currentTimeMillis()
        listOf(70, -50, 80).forEachIndexed { index, amount ->
            dao.addGoalDeposit(GoalDepositData(0, amount.toBigDecimal(), Date(now - (2 - index) * 86_400_000L), id))
        }
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(str(R.string.goal_reached))
        fun remove(amount: Int, action: Int, expected: Int) {
            val label = amount.toBigDecimal().formatGoalMoney("EUR", showPlus = true)
            val row = hasText(label) and hasClickAction()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(row)
            compose.onNode(row).performClick()
            waitText(str(action))
            val balance = expected.toBigDecimal().formatGoalMoney("EUR")
            compose.onNode(hasAnyAncestor(isDialog()) and hasText(balance, substring = true)).assertIsDisplayed()
            capture("remove-$amount")
            text(action).performClick()
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            assertEquals(expected, dao.getGoal(id)!!.savedSum.intValueExact())
        }
        remove(70, R.string.goal_delete_deposit, 30)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(str(R.string.goal_top_up)))
        text(R.string.goal_top_up).assertIsEnabled()
        assertEquals(listOf(-50, 80), dao.getGoalDepositsByGoalId(id).map { it.sum.intValueExact() }.sorted())
        remove(80, R.string.goal_delete_deposit, -50)
        backTo("Goals")
        waitText((-50).toBigDecimal().formatGoalMoney("EUR"))
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(str(R.string.goal_withdraw))
        text(R.string.goal_withdraw).assertIsNotEnabled()
        remove(-50, R.string.goal_delete_withdrawal, 0)
        assertTrue(dao.getGoalDepositsByGoalId(id).isEmpty())
    }

    @Test fun deletingWithdrawalCompletesGoalAndRemovingLegacyBalanceReopensIt() {
        val name = "Legacy savings"
        val id = seed(name, "100", "100", "EUR")
        dao.addGoalDeposit(GoalDepositData(0, (-25).toBigDecimal(), Date(), id))
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        val list = compose.onNode(hasScrollToIndexAction())
        fun deleteRow(label: Int, action: Int) {
            list.performScrollToNode(hasText(str(label)))
            text(label).performClick()
            waitText(str(action))
            text(action).performClick()
            compose.waitUntil(8000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        }
        deleteRow(R.string.goal_withdrawal, R.string.goal_delete_withdrawal)
        list.performScrollToNode(hasText(str(R.string.goal_reached)))
        assertEquals(100, dao.getGoal(id)!!.savedSum.intValueExact())
        deleteRow(R.string.goal_opening_adjustment, R.string.goal_delete_adjustment)
        list.performScrollToNode(hasText(str(R.string.goal_empty_history)))
        list.performScrollToNode(hasText(str(R.string.goal_top_up)))
        text(R.string.goal_top_up).assertIsEnabled()
        assertEquals(0, dao.getGoal(id)!!.savedSum.signum())
        assertEquals(0, dao.getGoal(id)!!.openingAdjustment.signum())
    }

    private fun portraitCover(): File {
        val file = File.createTempFile("cover", ".png", context.cacheDir).also { cover = it }
        val width = 120
        val height = 240
        val portrait = IntArray(width * height) { index ->
            Color.rgb(0, index / width, 255)
        }
        val bitmap = Bitmap.createBitmap(portrait, width, height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    @Test fun nextGoalFollowsTheCoverWithoutAnExtraGap() {
        val id = seed("Kyoto", "30000", "24000", "RUB", portraitCover().path)
        val nextId = seed("Cabin", "18000", "4500", "RUB")
        openGoals("Kyoto")
        val first = compose.onNodeWithTag("goal-card-$id")
        val next = compose.onNodeWithTag("goal-card-$nextId")
        fun gap(): Float {
            val card = first.fetchSemanticsNode()
            return next.fetchSemanticsNode().positionInWindow.y - card.positionInWindow.y - card.size.height
        }
        val initialGap = gap()
        val height = first.fetchSemanticsNode().size.height
        compose.onNode(hasText(str(R.string.goal_top_up)) and hasAnyAncestor(hasTestTag("goal-card-$id"))).performClick()
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("6000"))
        }
        val title = compose.onAllNodesWithText(str(R.string.goal_add_money))
        val top = title.fetchSemanticsNodes().single().positionInWindow.y
        val heights = mutableSetOf<Int>()
        checkSheetExit(title, top, compose.onNodeWithTag("goal_adjustment_confirm"),
            { dao.getGoalDepositsByGoalId(id).isNotEmpty() }) {
            heights.add(first.fetchSemanticsNode().size.height)
            assertEquals("The next card should follow the fold", initialGap, gap(), 1f)
        }
        val compact = first.fetchSemanticsNode().size.height
        assertTrue(heights.any { it in (compact + 1) until height })
    }

    @Test fun reachesTargetAndOpensTheSameConfirmationFromListAndHistory() {
        val name = "Наушники"
        val id = seed(name, "18000", "12000", "RUB", portraitCover().path)
        dao.addGoalDeposit(GoalDepositData(0, 5000.toBigDecimal(), Date(), id))
        dao.addGoalDeposit(GoalDepositData(0, (-500).toBigDecimal(), Date(), id))
        openGoals(name)

        val photoNode = compose.onNodeWithContentDescription(str(R.string.goal_s_photo), useUnmergedTree = true)
        val listPixels = if (Build.VERSION.SDK_INT >= 26) {
            compose.waitUntil(8000) {
                val pixels = photoNode.captureToImage().toPixelMap()
                pixels[pixels.width / 2, pixels.height / 2].blue > .9f
            }
            photoNode.captureToImage().toPixelMap()
        } else null
        val photo = photoNode.fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(photo.width > photo.height && photo.bottom <= title.top)
        capture("cover")
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        compose.onNodeWithContentDescription(str(R.string.goal_actions)).performClick()
        text(R.string.goal_delete).assertIsDisplayed()
        text(R.string.goal_edit).performClick()
        compose.awaitRoute("GoalForm")
        waitText(name)
        val form = compose.onNode(hasScrollAction() and hasAnyDescendant(hasContentDescription(str(R.string.goal_s_photo))))
        val viewportHeight = form.fetchSemanticsNode().boundsInRoot.height
        form.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, viewportHeight) }
        val formPhoto = compose.onNode(
            hasContentDescription(str(R.string.goal_s_photo)) and hasAnyAncestor(hasTestTag("GoalForm")),
            useUnmergedTree = true,
        )
        val preview = formPhoto.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(photo.width, preview.width, 1f)
        assertEquals(photo.height, preview.height, 1f)
        if (listPixels != null) {
            compose.waitUntil(8000) {
                val pixels = formPhoto.captureToImage().toPixelMap()
                pixels[pixels.width / 2, pixels.height / 2].blue > .9f
            }
            val previewPixels = formPhoto.captureToImage().toPixelMap()
            for (sample in listOf(1, 2, 3)) {
                val listColor = listPixels[listPixels.width / 2, listPixels.height * sample / 4]
                val previewColor = previewPixels[previewPixels.width / 2, previewPixels.height * sample / 4]
                assertEquals("Same part of the portrait is visible", listColor.green, previewColor.green, .01f)
            }
        }
        capture("cover-preview")
        backTo("GoalDetails")
        backTo("Goals")
        text(R.string.goal_top_up).performScrollTo()
        topUp("1500")
        val amount = 18_000.toBigDecimal().formatGoalMoney("RUB")
        val caption = str(R.string.goal_balance, amount)
        waitText(caption)
        capture("list")
        text(R.string.goal_top_up).assertDoesNotExist()
        val thumbnail = photoNode.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 44.dp.toPx() }, thumbnail.width, 1f)
        assertEquals(thumbnail.width, thumbnail.height, 1f)
        assertTrue(thumbnail.right <= compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left)
        if (listPixels != null) {
            val center = listPixels[listPixels.width / 2, listPixels.height / 2]
            val pixels = photoNode.captureToImage().toPixelMap()
            val cropped = pixels[pixels.width / 2, pixels.height / 2]
            assertEquals(center.green, cropped.green, .02f)
            assertEquals(center.blue, cropped.blue, .02f)
        }
        val history = dao.getGoalDepositsByGoalId(id)
        assertEquals(3, history.size)

        trash(name).performClick()
        confirmSheet(name)
        capture("headphones-confirmation")
        text(R.string.cancel).performClick()
        compose.awaitRoute("Goals")
        compose.onNodeWithText(caption).assertIsDisplayed()
        assertEquals(history, dao.getGoalDepositsByGoalId(id))

        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        compose.onNodeWithContentDescription(str(R.string.goal_actions)).assertIsDisplayed()
        val list = compose.onNode(hasScrollToIndexAction())
        capture("details")
        list.performScrollToNode(hasText(str(R.string.goal_withdrawal)))
        list.performScrollToNode(hasText(str(R.string.goal_deposit)))
        chooseGoalAction(R.string.goal_delete)
        confirmSheet(name)
        text(R.string.cancel).performClick()
        compose.awaitRoute("GoalDetails")
        assertEquals(history, dao.getGoalDepositsByGoalId(id))
        chooseGoalAction(R.string.goal_delete)
        confirmSheet(name)
        text(R.string.delete).performClick()
        compose.awaitRoute("Goals")
        compose.waitUntil(8000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isEmpty() }
        assertNull(dao.getGoal(id))
        assertTrue(dao.getGoalDepositsByGoalId(id).isEmpty())
    }

    @Test fun showsActualForeignCurrencySavingsAndDeletesOnlyTheSelectedRow() {
        val name = "Concert"
        val id = seed(name, "100", "90", "EUR")
        val other = seed("Other goal", "100", "130", "USD")
        openGoals(name)
        compose.onNodeWithContentDescription(str(R.string.goal_s_photo)).assertDoesNotExist()
        topUp("35.25")
        val amount = "125.25".toBigDecimal().formatGoalMoney("EUR")
        waitText(str(R.string.goal_balance, amount))
        assertTrue(dao.getGoal(id)!!.savedSum.compareTo("125.25".toBigDecimal()) == 0)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(str(R.string.goal_reached))
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        waitText(str(R.string.goal_target_amount))
        backTo("GoalDetails")
        waitText(str(R.string.goal_reached))
        backTo("Goals")
        waitText(str(R.string.goal_balance, amount))
        trash(name).performClick()
        confirmSheet(name)
        text(R.string.delete).performClick()
        compose.waitUntil(8000) { dao.getGoal(id) == null && compose.onAllNodesWithText(name).fetchSemanticsNodes().isEmpty() }
        assertTrue(dao.getGoalDepositsByGoalId(id).isEmpty())
        assertNotNull(dao.getGoal(other))
        trash("Other goal").assertIsDisplayed()
    }

    @Test fun completedRowOpensHistoryAndKeepsTheTrailingDeleteButtonSeparate() {
        val name = "Completed trip"
        val id = seed(name, "100", "100", "EUR")
        openGoals(name)

        val row = compose.onNodeWithText(name)
        val delete = trash(name)
        val rowBounds = row.fetchSemanticsNode().boundsInRoot
        val deleteBounds = delete.fetchSemanticsNode().boundsInRoot
        assertTrue("History and delete have separate hit targets", rowBounds.right <= deleteBounds.left)
        assertTrue("Delete remains at least 48 dp wide", deleteBounds.width >= with(compose.density) { 48.dp.toPx() })

        row.performTouchInput { click(Offset(right - 22.dp.toPx(), centerY)) }
        compose.awaitRoute("GoalDetails")
        backTo("Goals")
        delete.performTouchInput { click(center) }
        confirmSheet(name)
        text(R.string.cancel).performClick()
        compose.awaitRoute("Goals")
        assertNotNull(dao.getGoal(id))
    }

    @Test fun raisingTheTargetFromCompletedDetailsKeepsSavingsAndHistory() {
        val name = "New speakers"
        val id = seed(name, "100", "99.99", "EUR")
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        compose.onNodeWithContentDescription(str(R.string.goal_actions)).assertIsDisplayed()
        topUp("0.01")
        waitText(str(R.string.goal_reached))
        val history = dao.getGoalDepositsByGoalId(id)
        assertEquals(1, history.size)
        assertEquals(0, history.single().sum.compareTo("0.01".toBigDecimal()))
        backTo("Goals")
        trash(name).assertIsDisplayed()
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(str(R.string.goal_reached))
        compose.onNodeWithContentDescription(str(R.string.goal_actions)).performClick()
        text(R.string.goal_edit).assertIsDisplayed()
        capture("completed-actions")
        text(R.string.goal_edit).performClick()
        compose.awaitRoute("GoalForm")
        val amountField = hasSetTextAction() and hasText(str(R.string.goal_target_amount))
        waitText(str(R.string.goal_target_amount))
        compose.onNode(amountField).performTextReplacement("125")
        text(R.string.goal_save).performClick()
        compose.awaitRoute("GoalDetails")

        val newTarget = str(R.string.goal_target_caption, 125.toBigDecimal().formatGoalMoney("EUR"))
        waitText(newTarget)
        text(R.string.goal_reached).assertDoesNotExist()
        text(R.string.goal_top_up).assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText(100.toBigDecimal().formatGoalMoney("EUR")).assertIsDisplayed()
        val remaining = hasText(25.toBigDecimal().formatGoalMoney("EUR"))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(remaining)
        compose.onNode(remaining).assertIsDisplayed()
        capture("raised-target")
        backTo("Goals")
        waitText(newTarget)
        text(R.string.goal_top_up).assertIsDisplayed().assertIsEnabled()
        val updated = checkNotNull(dao.getGoal(id))
        assertEquals(0, updated.sum.compareTo(125.toBigDecimal()))
        assertEquals(0, updated.savedSum.compareTo(100.toBigDecimal()))
        assertEquals(history, dao.getGoalDepositsByGoalId(id))
    }

    @Test fun explainsCurrencyChangeBeforeSavingAndKeepsHistoryAmounts() {
        val name = "December Bike"
        dao.createGoal(GoalData(0, name, 10_000.toBigDecimal(), 2300.toBigDecimal(), "RUB", null, Date(), null))
        val id = dao.getAllGoals().single { it.name == name }.id.also { goalIds.add(it) }
        val deposit = "1625.25".toBigDecimal()
        val withdrawal = "-125.25".toBigDecimal()
        dao.addGoalDeposit(GoalDepositData(0, deposit, Date(2_000), id))
        dao.addGoalDeposit(GoalDepositData(0, withdrawal, Date(3_000), id))
        val history = dao.getGoalDepositsByGoalId(id)
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        waitText(str(R.string.goal_target_amount))

        chooseCurrency(R.string.rub, R.string.eur)
        assertEquals("RUB", dao.getGoal(id)?.currency)
        chooseCurrency(R.string.eur, R.string.rub)
        chooseCurrency(R.string.rub, R.string.eur)
        backTo("GoalDetails")
        waitText(3800.toBigDecimal().formatGoalMoney("RUB"))
        assertEquals("RUB", dao.getGoal(id)?.currency)
        assertEquals(history, dao.getGoalDepositsByGoalId(id))

        chooseGoalAction(R.string.goal_edit)
        compose.awaitRoute("GoalForm")
        waitText(str(R.string.goal_target_amount))
        chooseCurrency(R.string.rub, R.string.eur)
        capture("currency-editor")
        text(R.string.goal_save).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(3800.toBigDecimal().formatGoalMoney("EUR"))
        val list = compose.onNode(hasScrollToIndexAction())
        for (amount in listOf(deposit, withdrawal)) {
            val label = amount.formatGoalMoney("EUR", showPlus = true, exact = true)
            list.performScrollToNode(hasText(label))
            compose.onNodeWithText(label).assertIsDisplayed()
        }
        assertEquals("EUR", dao.getGoal(id)?.currency)
        assertEquals(history, dao.getGoalDepositsByGoalId(id))
        capture("currency-history")
    }

    private fun chooseCurrency(from: Int, to: Int) {
        compose.onNodeWithContentDescription(str(R.string.a11y_currency_picker, str(from))).performClick()
        compose.awaitRoute("Currencies")
        text(R.string.goal_currency_picker_title).assertIsDisplayed()
        text(R.string.goal_currency_picker_notice).assertIsDisplayed()
        capture("currency-picker")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(str(to)))
        text(to).performClick()
        compose.awaitRoute("GoalForm")
        text(R.string.goal_currency_picker_notice).assertDoesNotExist()
        compose.onNodeWithContentDescription(str(R.string.a11y_currency_picker, str(to))).assertIsDisplayed()
    }

    @Test fun withdrawingBelowTargetReopensTheGoalAndKeepsItsHistory() {
        val name = "December Books"
        require(dao.getAllGoals().none { it.name == name }) { "Use a dedicated test device without a goal named $name" }
        dao.createGoal(GoalData(0, name, 200.toBigDecimal(), 40.toBigDecimal(), "EUR", null, Date(), null))
        val id = dao.getAllGoals().single { it.name == name }.id.also { goalIds.add(it) }
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        topUp("161")
        waitText(str(R.string.goal_reached))
        compose.onNodeWithContentDescription(str(R.string.back)).performClick()
        compose.awaitRoute("Goals")
        waitText(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        waitText(str(R.string.goal_reached))
        text(R.string.goal_top_up).assertDoesNotExist()
        compose.onNodeWithText(201.toBigDecimal().formatGoalMoney("EUR")).assertIsDisplayed()
        text(R.string.goal_withdraw).assertIsDisplayed().assertIsEnabled()
        capture("withdraw-available")

        text(R.string.goal_withdraw).performClick()
        text(R.string.goal_withdraw_money).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("2")
        confirmAdjustment()
        waitText(str(R.string.goal_top_up))
        text(R.string.goal_reached).assertDoesNotExist()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText(str(R.string.goal_withdrawal)))
        list.performScrollToNode(hasText(str(R.string.goal_deposit)))
        list.performScrollToNode(hasText(str(R.string.already_saved_sum)))
        assertEquals(0, dao.getGoal(id)!!.savedSum.compareTo(199.toBigDecimal()))
        assertEquals(listOf(-2, 40, 161), dao.getGoalDepositsByGoalId(id).map { it.sum.intValueExact() }.sorted())

        compose.onNodeWithContentDescription(str(R.string.back)).performClick()
        compose.awaitRoute("Goals")
        waitText(199.toBigDecimal().formatGoalMoney("EUR"))
        text(R.string.goal_top_up).assertIsEnabled()
    }

    @Test fun amountSheetKeepsKeyboardFocusDuringScrimCloseAndConfirm() {
        val name = "Keyboard transitions"
        val id = seed(name, "100", "0", "EUR")
        openGoals(name)
        val dismissActions = listOf<() -> Unit>(
            { compose.onNode(isDialog()).performTouchInput { click(Offset(centerX, 32.dp.toPx())) } },
            { compose.onNodeWithContentDescription(str(R.string.cancel)).performClick() },
            { compose.onNodeWithTag("goal_adjustment_confirm").performClick() },
        )
        for ((index, dismiss) in dismissActions.withIndex()) {
            val save = index == dismissActions.lastIndex
            text(R.string.goal_top_up).performClick()
            val titles = compose.onAllNodesWithText(str(R.string.goal_add_money))
            val topBeforeKeyboard = titles.fetchSemanticsNodes().single().positionInWindow.y
            val field = compose.onNode(hasSetTextAction())
            field.performClick().performTextReplacement("25")
            compose.waitUntil(8000) { titles.fetchSemanticsNodes().single().positionInWindow.y < topBeforeKeyboard - 20 }
            field.assertIsFocused()
            val initialTop = titles.fetchSemanticsNodes().single().positionInWindow.y
            var sawFocusedExit = false
            compose.mainClock.autoAdvance = false
            try {
                dismiss()
                if (save) compose.waitUntil(8000) { dao.getGoalDepositsByGoalId(id).isNotEmpty() }
                repeat(32) {
                    compose.mainClock.advanceTimeByFrame()
                    val title = titles.fetchSemanticsNodes().singleOrNull()
                    if (title != null && title.positionInWindow.y > initialTop + 1) {
                        field.assertIsFocused()
                        sawFocusedExit = true
                    }
                }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            assertTrue("The field must keep focus during the downward slide", sawFocusedExit)
            titles.assertCountEquals(0)
            assertEquals(if (save) 1 else 0, dao.getGoalDepositsByGoalId(id).size)
        }
    }

    @Test fun deletingFromTheListSlidesTheSheetDownAndMovesTheNextRowUp() {
        val first = "First completed goal"
        val second = "Second completed goal"
        val firstId = seed(first, "100", "100", "EUR")
        seed(second, "100", "100", "EUR")
        openGoals(first)
        val nextRow = compose.onNodeWithText(second)
        val initialRowTop = nextRow.fetchSemanticsNode().positionInWindow.y
        trash(first).performClick()
        val title = compose.onAllNodesWithText(str(R.string.goal_delete_title))
        val initialSheetTop = title.fetchSemanticsNodes().single().positionInWindow.y

        val rowPositions = mutableListOf<Float>()
        checkSheetExit(title, initialSheetTop, text(R.string.delete), { dao.getGoal(firstId) == null }) {
            rowPositions.add(nextRow.fetchSemanticsNode().positionInWindow.y)
        }
        val finalRowTop = nextRow.fetchSemanticsNode().positionInWindow.y
        assertTrue("The remaining row should pass through intermediate positions",
            rowPositions.any { it < initialRowTop - 1 && it > finalRowTop + 1 })
    }

    @Test fun savingADepositSlidesTheSheetDownAndMovesTheEarlierMovement() {
        val name = "Trip fund"
        val id = seed(name, "500", "10", "USD")
        val oldAmount = 20.toBigDecimal()
        dao.addGoalDeposit(GoalDepositData(0, oldAmount, Date(), id))
        openGoals(name)
        compose.onNodeWithText(name).performClick()
        compose.awaitRoute("GoalDetails")
        val oldLabel = oldAmount.formatGoalMoney("USD", showPlus = true)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(oldLabel))
        val movement = compose.onAllNodesWithText(oldLabel)
        val initialTop = movement.fetchSemanticsNodes().single().positionInWindow.y
        text(R.string.goal_top_up).performClick()
        // Keep the history visible while measuring placement. The keyboard has separate coverage.
        compose.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("30"))
        }
        val title = compose.onAllNodesWithText(str(R.string.goal_add_money))
        val initialSheetTop = title.fetchSemanticsNodes().single().positionInWindow.y

        val movementPositions = mutableListOf<Float>()
        checkSheetExit(title, initialSheetTop, compose.onNodeWithTag("goal_adjustment_confirm"),
            { dao.getGoalDepositsByGoalId(id).size == 2 }) {
            movement.fetchSemanticsNodes().singleOrNull()?.let { movementPositions.add(it.positionInWindow.y) }
        }
        val furthestTop = movementPositions.max()
        assertTrue("The earlier movement should move down gradually",
            movementPositions.any { it > initialTop + 1 && it < furthestTop - 1 })
    }

    private fun checkSheetExit(
        title: SemanticsNodeInteractionCollection,
        initialTop: Float,
        confirm: SemanticsNodeInteraction,
        committed: () -> Boolean,
        sampleRows: () -> Unit,
    ) {
        val sheetPositions = mutableListOf<Float>()
        compose.mainClock.autoAdvance = false
        try {
            confirm.performClick()
            compose.waitUntil(8000, committed)
            repeat(48) {
                compose.mainClock.advanceTimeBy(32)
                title.fetchSemanticsNodes().singleOrNull()?.let { sheetPositions.add(it.positionInWindow.y) }
                sampleRows()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        title.assertCountEquals(0)
        assertTrue("The sheet should travel down before it disappears", sheetPositions.any { it > initialTop + 1 })
    }

    private fun capture(label: String) {
        val theme = InstrumentationRegistry.getArguments().getString("capture") ?: return
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(context.getExternalFilesDir(null), "completed-goal-$label-$theme.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    private fun seed(name: String, target: String, saved: String, code: String, photo: String? = null): Int {
        require(dao.getAllGoals().none { it.name == name }) { "Use a dedicated test device without a goal named $name" }
        dao.insertGoal(GoalData(0, name, target.toBigDecimal(), saved.toBigDecimal(), code, photo, Date(), null))
        return dao.getAllGoals().single { it.name == name }.id.also { goalIds.add(it) }
    }

    private fun openGoals(name: String) {
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val goalsTab = hasText(str(R.string.goals)) and isSelectable()
        compose.waitUntil(30_000) {
            compose.onAllNodes(goalsTab).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNode(goalsTab).performClick()
        compose.awaitRoute("Goals")
        waitText(name)
    }

    private fun topUp(amount: String) {
        text(R.string.goal_top_up).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(amount)
        confirmAdjustment()
    }

    private fun confirmAdjustment() {
        compose.onNodeWithTag("goal_adjustment_confirm").scrollIntoViewIfNeeded()
            .assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8_000) { compose.onAllNodesWithTag("goal_adjustment_confirm").fetchSemanticsNodes().isEmpty() }
    }

    private fun chooseGoalAction(action: Int) {
        compose.onNodeWithContentDescription(str(R.string.goal_actions)).performClick()
        text(action).performClick()
    }

    private fun trash(name: String) = compose.onNodeWithContentDescription(str(R.string.goal_delete_named, name))
        .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

    private fun confirmSheet(name: String) {
        text(R.string.goal_delete_title).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.goal_delete_message, name)).assertIsDisplayed()
        text(R.string.delete).assertIsDisplayed()
        text(R.string.cancel).assertIsDisplayed()
        capture("confirmation")
    }

    private fun str(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun text(id: Int) = compose.onNodeWithText(str(id))
    private fun waitText(value: String) = compose.waitUntil(8000) {
        compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()
    }
    private fun backTo(id: String) {
        compose.onNodeWithContentDescription(str(R.string.back)).performClick()
        compose.awaitRoute(id)
    }
}
