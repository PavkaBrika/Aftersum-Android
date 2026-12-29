package com.breckneck.debtbook.debt

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import com.breckneck.debtbook.R
import com.breckneck.debtbook.core.MainActivity
import com.breckneck.debtbook.core.ui.awaitRoute
import com.breckneck.debtbook.core.ui.scrollIntoViewIfNeeded
import com.breckneck.debtbook.debt.details.*
import com.breckneck.debtbook.finance.financeMoney
import com.breckneck.debtbook.testing.markIntroComplete
import com.breckneck.deptbook.domain.model.PersonDebtHistory
import database.AppDataBase
import entity.Debt
import entity.Human
import org.hamcrest.Matchers.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.math.BigDecimal
import kotlin.math.roundToInt

/** Run only on a disposable emulator. No account, ads or network is involved. */
class PartialRepaymentScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db get() = AppDataBase(context)
    private val dao get() = db.appDao()
    private val prefs get() = context.getSharedPreferences("shared_prefs_settings", Context.MODE_PRIVATE)
    private val humanId = 900030
    private val originalId = 900030
    private var oldPin = false
    private var oldAds = false
    private var oldTheme: String? = null
    private var oldCurrency: String? = null

    @Before fun setup() {
        markIntroComplete(context)
        oldPin = prefs.getBoolean("pin_code_is_enabled", false)
        oldAds = prefs.getBoolean("ads_disabled", false)
        oldTheme = prefs.getString("app_theme", null)
        oldCurrency = prefs.getString("default_currency", null)
        val dark = InstrumentationRegistry.getArguments().getString("r2Theme") == "dark"
        prefs.edit().putBoolean("pin_code_is_enabled", false).putBoolean("ads_disabled", true)
            .putString("default_currency", "EUR")
            .putString("app_theme", context.getString(if (dark) R.string.dark_theme else R.string.light_theme)).commit()
        cleanup()
    }
    @After fun teardown() {
        cleanup()
        prefs.edit().putBoolean("pin_code_is_enabled", oldPin).putBoolean("ads_disabled", oldAds)
            .putString("app_theme", oldTheme).putString("default_currency", oldCurrency).commit()
    }
    private fun cleanup() {
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS r2_fail_balance")
        dao.deleteDebtsByHumanId(humanId)
        dao.deleteHumanById(humanId)
    }
    private fun seed(sign: Int) {
        dao.insertHuman(Human(humanId, "R2 test", BigDecimal.ZERO, "EUR"))
        dao.saveDebt(Debt(originalId, (100 * sign).toBigDecimal(), humanId, "Original loan", "2026-11-16", recordedAsLoan = true))
    }
    private fun await(message: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) { if (System.currentTimeMillis() > end) fail(message); Thread.sleep(50) }
    }
    private fun ready() {
        compose.awaitRoute("DebtPerson")
        compose.waitUntil(10_000) {
            compose.onNodeWithTag("personHistory").isDisplayed() &&
                compose.onAllNodesWithTag("personHistoryLoading").fetchSemanticsNodes().isEmpty()
        }
    }

    private fun open(name: String = "R2 test") {
        compose.openDebts()
        compose.waitUntil(8000) { compose.onNodeWithText(name).isDisplayed() }
        val row = compose.onNodeWithText(name)
        val add = compose.onAllNodesWithTag("addHumanButton").fetchSemanticsNodes().singleOrNull()
        if (add != null) {
            val overlap = row.fetchSemanticsNode().boundsInWindow.bottom - add.boundsInWindow.top
            if (overlap > 0f) {
                compose.awaitTag("peopleList").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, overlap) }
            }
        }
        row.performClick()
        ready()
    }
    private fun openPayment() {
        ready()
        compose.record(originalId).performClick()
        compose.onNodeWithTag("repaymentButton").performClick()
        compose.onNodeWithTag("repaymentAmountInput").assertIsDisplayed()
    }

    private fun saveTwice() {
        val click = checkNotNull(compose.onNodeWithTag("repaymentSaveButton")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            click()
            click()
        }
    }

    private fun assertAmount(expected: Int) = assertEquals(0, expected.toBigDecimal().compareTo(dao.getHumanSumDebt(humanId)))
    private fun screenshot(label: String) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "r2-$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun fullRepaymentAfterResumeRestoresListHeight() {
        prefs.edit().putString("default_currency", "RUB").commit()
        dao.insertHuman(Human(humanId, "Kira", BigDecimal.ZERO, "RUB"))
        dao.saveDebt(Debt(originalId, 240.toBigDecimal(), humanId, null, "2026-12-16", recordedAsLoan = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openDebts()
            compose.waitUntil(10_000) { compose.onNodeWithText("Kira").isDisplayed() }
            fun height(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().size.height
            val peopleHeight = height("peopleList")
            compose.onNodeWithText("Kira").performClick()
            ready()
            val historyHeight = height("personHistory")

            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            val task = requireNotNull(context.getSystemService(ActivityManager::class.java)).appTasks.first()
            scenario.onActivity { it.moveTaskToBack(true) }
            compose.waitUntil(10_000) { scenario.state == Lifecycle.State.CREATED }
            task.moveToFront()
            compose.waitUntil(10_000) { scenario.state == Lifecycle.State.RESUMED }

            openPayment()
            compose.awaitTag("repaymentAmountInput").performTouchInput { click() }
            fun keyboardOpen() = automation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            compose.waitUntil(10_000) { keyboardOpen() }
            automation.waitForIdle(300, 5_000)
            compose.awaitTag("repaymentFullButton").performTouchInput { click() }
            compose.waitForIdle()
            assertTrue(keyboardOpen())
            compose.awaitTag("repaymentSaveButton").performTouchInput { click() }

            val message = compose.onNodeWithText(context.getString(R.string.repayment_settled_confirmation))
            compose.waitUntil(10_000) { message.isDisplayed() }
            // Let the long confirmation expire without relying on emulator frame rate.
            compose.mainClock.advanceTimeBy(11_000)
            compose.waitUntil(10_000) { !message.isDisplayed() && !keyboardOpen() }
            assertAmount(0)
            compose.awaitTag("settledDebtsTab").performClick()
            compose.waitForIdle()
            compose.awaitTag("record-$originalId").assertIsDisplayed()
            val actualHeight = height("personHistory")

            androidx.test.espresso.Espresso.pressBack()
            compose.awaitRoute("Debts")
            compose.waitForIdle()
            assertEquals(peopleHeight, height("peopleList"))
            assertEquals(historyHeight, actualHeight)
            compose.onNodeWithText("Kira").assertIsDisplayed()
        }
    }

    @Test fun finalRepaymentRevealsExactRowWhenOpenHistoryBecomesEmpty() {
        checkSettlementShortcut(otherOpenLoan = false)
    }

    @Test fun finalRepaymentRevealsExactRowWithOtherOpenAndSettledLoans() {
        checkSettlementShortcut(otherOpenLoan = true)
    }

    private fun checkSettlementShortcut(otherOpenLoan: Boolean) {
        val otherId = originalId + 1
        prefs.edit().putString("default_currency", "RUB").commit()
        dao.insertHuman(Human(humanId, "Mira", BigDecimal.ZERO, "RUB"))
        dao.saveDebt(Debt(originalId, 1000.toBigDecimal(), humanId, null, "2026-11-16", recordedAsLoan = true))
        if (otherOpenLoan) {
            dao.saveDebt(Debt(otherId, 200.toBigDecimal(), humanId, null, "2026-11-17", recordedAsLoan = true))
            // Newer settled loans put the target offscreen when the tab first opens.
            repeat(5) { index ->
                val id = originalId + 10 + index * 2
                dao.saveDebt(Debt(id, 600.toBigDecimal(), humanId, null, "2026-11-18", recordedAsLoan = true))
                dao.saveDebt(Debt(
                    0, (-600).toBigDecimal(), humanId, null, "2026-11-18",
                    repaymentOfId = id, operationId = "settled-loan-fixture-$id",
                ))
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            open("Mira")
            if (otherOpenLoan) {
                // Use newest first so the older original is below the other settled loans.
                compose.awaitTag("personHistory").performScrollToNode(hasTestTag("sortButton"))
                compose.awaitTag("sortButton").performClick()
                compose.onNodeWithText(context.getString(R.string.debt_order_date_newest)).performClick()
            }
            val message = compose.onNodeWithText(context.getString(R.string.repayment_settled_confirmation))
            val shortcut = compose.onNodeWithText(context.getString(R.string.repayment_reveal))
            fun targetPayments() = dao.getAllDebtsById(humanId).filter { it.repaymentOfId == originalId }

            openPayment()
            compose.awaitTag("repaymentAmountInput").performTextReplacement("400")
            compose.awaitTag("repaymentSaveButton").performClick()
            await("partial payment was not stored") { targetPayments().size == 1 }
            compose.waitUntil(10_000) { !compose.onNodeWithTag("repaymentSaveButton").isDisplayed() }
            val partial = targetPayments().single()
            compose.record(partial.id).assertTextContains((-400).toBigDecimal().financeMoney("RUB"))
            assertAmount(if (otherOpenLoan) 800 else 600)
            message.assertDoesNotExist()

            openPayment()
            compose.awaitTag("repaymentFullButton").performClick()
            compose.awaitTag("repaymentSaveButton").performClick()
            compose.waitUntil(10_000) { shortcut.isDisplayed() }
            compose.onNodeWithTag("repaymentSaveButton").assertDoesNotExist()
            message.assertIsDisplayed()
            assertAmount(if (otherOpenLoan) 200 else 0)
            val last = targetPayments().single { it.id != partial.id }
            assertEquals(-600, last.sum.intValueExact())
            if (!otherOpenLoan) compose.awaitTag("emptyDebtsLayout").assertIsDisplayed()
            screenshot("settled-confirmation-$otherOpenLoan")

            shortcut.performTouchInput { click() }
            val row = compose.onNodeWithTag("record-${last.id}")
            compose.waitUntil(10_000) { row.isDisplayed() }
            row.assertTextContains((-600).toBigDecimal().financeMoney("RUB"))
            screenshot("settled-history-$otherOpenLoan")

            compose.awaitTag("personHistory").performScrollToIndex(0)
            compose.awaitTag("settledDebtsTab").assertIsSelected()
            compose.awaitTag("openDebtsTab").performClick().assertIsSelected()
            if (otherOpenLoan) compose.record(otherId).assertIsDisplayed()
            else compose.awaitTag("emptyDebtsLayout").assertIsDisplayed()
        }
    }

    @Test fun editDeleteAndRestoreRepaymentsInBothDirections() {
        for (sign in listOf(1, -1)) {
            seed(sign)
            val due = "2099-12-31"
            dao.setDebtDueDate(originalId, due, null, null, System.currentTimeMillis())
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                open()
                compose.record(originalId).performClick()
                compose.onNodeWithTag("repaymentButton")
                    .assertTextContains(context.getString(R.string.debt_repay))
                    .performClick()
                compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("101")
                compose.onNodeWithTag("repaymentSaveButton").performClick()
                val over = compose.onNodeWithText(context.getString(R.string.repayment_over, 100.toBigDecimal().financeMoney("EUR")))
                compose.waitUntil(6000) { over.isDisplayed() }
                assertAmount(100 * sign)
                compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("20")
                scenario.recreate()
                compose.onNodeWithTag("repaymentAmountInput").assertTextContains("20")
                saveTwice()
                await("partial payment not stored") { dao.getAllDebtsById(humanId).size == 2 }
                ready()
                assertAmount(80 * sign)
                assertEquals(0, (100 * sign).toBigDecimal().compareTo(dao.getAllDebtsById(humanId).first { it.id == originalId }.sum))
                screenshot("partial-$sign")
                val first = dao.getAllDebtsById(humanId).single { it.repaymentOfId == originalId }
                compose.record(first.id).performClick()
                compose.awaitTag("editRepaymentButton").performClick()
                compose.awaitTag("repaymentAmountInput").assertTextContains("20")
                compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("25")
                saveTwice()
                await("edited payment not stored") {
                    dao.getAllDebtsById(humanId).any { it == first.copy(sum = (-25 * sign).toBigDecimal()) }
                }
                assertEquals(2, dao.getAllDebtsById(humanId).size)
                assertAmount(75 * sign)
                compose.record(first.id).performClick()
                compose.awaitTag("deleteButton").performClick()
                compose.onNode(hasText(context.getString(R.string.repayment_delete)) and hasClickAction()).performClick()
                await("partial deletion not stored") { dao.getHumanSumDebt(humanId).compareTo((100 * sign).toBigDecimal()) == 0 }
                compose.onNodeWithTag("record-${first.id}").assertDoesNotExist()
                compose.onNodeWithText(context.getString(R.string.repayment_undo)).performClick()
                await("partial repayment not restored") { dao.getHumanSumDebt(humanId).compareTo((75 * sign).toBigDecimal()) == 0 }
                openPayment()
                compose.onNodeWithTag("repaymentFullButton").performClick()
                compose.onNodeWithTag("repaymentAmountInput").assertTextContains("75")
                saveTwice()
                await("full payment not stored") { dao.getAllDebtsById(humanId).size == 3 }
                ready()
                assertAmount(0)
                scenario.recreate()
                ready()
                assertAmount(0)
                val last = dao.getAllDebtsById(humanId).maxBy { it.id }
                compose.onNodeWithTag("personHistory").performScrollToNode(hasTestTag("settledDebtsTab"))
                compose.onNodeWithTag("settledDebtsTab").performClick()
                compose.record(originalId).assertTextContains(context.getString(R.string.repayment_closed)).performClick()
                compose.onNodeWithTag("dueSettingsButton").assertDoesNotExist()
                compose.onNodeWithTag("repaymentButton").assertDoesNotExist()
                compose.onNodeWithTag("editButton").performClick()
                compose.awaitTag("createDebtDue").performScrollTo().assert(hasClickAction().not())
                compose.onNodeWithTag("createDebtReminder").assertDoesNotExist()
                compose.awaitTag("debtInfoEditText").performScrollTo().performTextReplacement("Settled note")
                compose.awaitTag("setFinanceButton").performClick()
                compose.awaitTag("personHistory")
                assertEquals(due, dao.getAllDebtsById(humanId).single { it.id == originalId }.dueDay)
                compose.record(originalId).assertTextContains("Settled note")
                compose.record(last.id).performClick()
                compose.onNodeWithTag("dueSettingsButton").assertDoesNotExist()
                compose.awaitTag("editRepaymentButton").performClick()
                val amountInput = compose.awaitTag("repaymentAmountInput").assertTextContains("75")
                amountInput.performTextReplacement("0")
                compose.onNodeWithTag("repaymentSaveButton").performClick()
                compose.onNodeWithText(context.getString(R.string.repayment_invalid)).assertIsDisplayed()
                amountInput.performTextReplacement("76")
                compose.onNodeWithTag("repaymentSaveButton").performClick()
                compose.onNodeWithText(context.getString(R.string.repayment_edit_over, 75.toBigDecimal().financeMoney("EUR"))).assertIsDisplayed()
                assertEquals(last, dao.getAllDebtsById(humanId).single { it.id == last.id })
                assertAmount(0)
                amountInput.performTextReplacement("70")
                saveTwice()
                await("edited full repayment not stored") {
                    dao.getAllDebtsById(humanId).any { it == last.copy(sum = (-70 * sign).toBigDecimal()) }
                }
                assertAmount(5 * sign)
                compose.awaitTag("openDebtsTab").performClick()
                compose.record(last.id).performClick()
                compose.awaitTag("editRepaymentButton").performClick()
                compose.awaitTag("repaymentAmountInput").performTextReplacement("75")
                saveTwice()
                await("edited amount did not settle the loan") { dao.getHumanSumDebt(humanId).signum() == 0 }
                compose.awaitTag("settledDebtsTab").performClick()

                compose.record(last.id).performClick()
                compose.awaitTag("deleteButton").performClick()
                compose.onNode(hasText(context.getString(R.string.repayment_delete)) and hasClickAction()).performClick()
                await("deletion not stored") { dao.getAllDebtsById(humanId).any { it.id == last.id && it.cancelled } }
                ready()
                assertAmount(75 * sign)
                compose.onNodeWithTag("personHistory").performScrollToNode(hasTestTag("openDebtsTab"))
                compose.onNodeWithTag("openDebtsTab").performClick()
                compose.record(originalId).assertIsDisplayed()
                compose.onNodeWithTag("record-${last.id}").assertDoesNotExist()

                val undo = compose.onNodeWithText(context.getString(R.string.repayment_undo))
                undo.assertIsDisplayed()
                val undoNode = undo.fetchSemanticsNode()
                val footer = compose.awaitTag("addDebtButton").fetchSemanticsNode().boundsInWindow
                assertTrue(undoNode.boundsInWindow.bottom <= footer.top)
                val click = checkNotNull(undoNode.config[SemanticsActions.OnClick].action)
                compose.runOnIdle { click(); click() }
                await("restore not stored") { dao.getAllDebtsById(humanId).any { it.id == last.id && !it.cancelled } }
                assertEquals(3, dao.getAllDebtsById(humanId).size)
                ready()
                assertAmount(0)
                assertEquals(last, dao.getAllDebtsById(humanId).single { it.id == last.id })
            }
            cleanup()
        }
    }

    @Test fun deletionIdentifiesTheLinkedLoanAndOnlyChangesThatLoan() {
        prefs.edit().putString("default_currency", "USD").commit()
        dao.insertHuman(Human(humanId, "R2 test", BigDecimal.ZERO, "USD"))
        val textbookNote = "На учебники"
        val groceriesNote = "На продукты и доставку на всю неделю для семьи, включая резерв на выходные."
        fun loanWithPayment(note: String?): Debt {
            val loan = Debt(0, BigDecimal("45.25"), humanId, note, "2026-11-22", recordedAsLoan = true)
            dao.saveDebt(loan)
            val loanId = dao.getAllDebtsById(humanId).single { it.repaymentOfId == null && it.info == note }.id
            val request = "cancel-linked-loan-$loanId"
            dao.saveDebt(Debt(0, BigDecimal("-5"), humanId, null, "2026-11-29",
                repaymentOfId = loanId, operationId = request))
            return dao.getAllDebtsById(humanId).single { it.operationId == request }
        }
        val textbookPayment = loanWithPayment(textbookNote)
        val groceriesPayment = loanWithPayment(groceriesNote)
        val noNotePayment = loanWithPayment("   ")
        val before = dao.getAllDebtsById(humanId)
        val deleteAction = context.getString(R.string.repayment_delete)
        val dismiss = context.getString(R.string.cancel)
        val confirmation = context.getString(R.string.repayment_delete_confirm)
        val confirming = hasText(confirmation, substring = true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            compose.record(textbookPayment.id).performClick()
            compose.awaitTag("deleteButton").performClick()
            compose.onNode(confirming and hasText(textbookNote, substring = true)).assertIsDisplayed()
            screenshot("cancel-linked-textbooks")
            compose.onNode(hasText(dismiss) and hasClickAction()).scrollIntoViewIfNeeded().performClick()
            compose.awaitTag("debtActionsCancel").performClick()
            assertEquals(before, dao.getAllDebtsById(humanId))

            compose.record(noNotePayment.id).performClick()
            compose.awaitTag("deleteButton").performClick()
            val original = before.single { it.id == noNotePayment.repaymentOfId }
            val blankContext = context.originalDebtLabel(original.toDomain(), "USD")
            val compactMessage = compose.onNode(confirming and hasText(blankContext, substring = true))
                .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
            assertEquals(3, compactMessage.lines().size)
            compose.onNode(hasText(dismiss) and hasClickAction()).scrollIntoViewIfNeeded().performClick()
            compose.awaitTag("debtActionsCancel").performClick()

            compose.record(groceriesPayment.id).performClick()
            compose.awaitTag("deleteButton").performClick()
            compose.onNode(confirming and hasText(groceriesNote, substring = true)).assertIsDisplayed()
            screenshot("cancel-linked-groceries")
            compose.onNode(hasText(deleteAction) and hasClickAction()).scrollIntoViewIfNeeded().performClick()
            await("the selected repayment was not cancelled") {
                dao.getAllDebtsById(humanId).single { it.id == groceriesPayment.id }.cancelled
            }
            val after = dao.getAllDebtsById(humanId)
            assertEquals(before.map { if (it.id == groceriesPayment.id) it.copy(cancelled = true) else it }, after)
            val history = PersonDebtHistory.from(after.map(Debt::toDomain))
            assertEquals(0, BigDecimal("40.25").compareTo(requireNotNull(history.loan(textbookPayment.repaymentOfId!!)).remaining))
            assertEquals(0, BigDecimal("45.25").compareTo(requireNotNull(history.loan(groceriesPayment.repaymentOfId!!)).remaining))
            scenario.recreate()
            ready()
            compose.onNodeWithTag("record-${groceriesPayment.id}").assertDoesNotExist()
        }
    }

    @Test fun progressInterpolatesWhileAnOpenLoanRefreshes() {
        seed(1)
        ActivityScenario.launch(MainActivity::class.java).use {
            open()
            val progress = compose.record(originalId).let { compose.onNodeWithTag("repaymentProgress-$originalId") }
            fun fraction() = progress.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            assertEquals(0f, fraction(), .001f)
            openPayment()
            compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("60")
            closeSoftKeyboard()
            compose.waitForIdle()
            val updatedAmount = hasText(40.toBigDecimal().financeMoney("EUR")) and
                hasAnyAncestor(hasTestTag("loanRemaining-$originalId"))
            compose.mainClock.autoAdvance = false
            try {
                compose.onNodeWithTag("repaymentSaveButton").performSemanticsAction(SemanticsActions.OnClick)
                await("payment not stored") { dao.getAllDebtsById(humanId).size == 2 }
                compose.waitUntil(10_000) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.onAllNodes(updatedAmount, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.mainClock.advanceTimeBy(160)
                val intermediate = fraction()
                assertTrue("Intermediate fraction: $intermediate", intermediate > 0f && intermediate < .6f)
                compose.mainClock.advanceTimeBy(420)
                assertEquals(.6f, fraction(), .001f)
            } finally {
                compose.mainClock.autoAdvance = true
            }
        }
    }

    @Test fun failedSaveKeepsInputAndRetryWritesOnce() {
        seed(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            open()
            openPayment()
            compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("20")
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER r2_fail_balance BEFORE UPDATE ON Human BEGIN SELECT RAISE(ABORT, 'test save failure'); END")
            saveTwice()
            compose.waitUntil(10_000) {
                compose.onNodeWithText(context.getString(R.string.repayment_save_failed)).isDisplayed()
            }
            compose.onNodeWithText(context.getString(R.string.repayment_save_failed)).assertIsDisplayed()
            assertEquals(1, dao.getAllDebtsById(humanId).size)
            assertAmount(100)
            compose.onNodeWithTag("repaymentAmountInput").assertTextContains("20")
            scenario.recreate()
            compose.onNodeWithTag("repaymentAmountInput").assertTextContains("20")
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER r2_fail_balance")
            saveTwice()
            await("retry not stored") { dao.getAllDebtsById(humanId).size == 2 }
            ready()
            assertAmount(80)
        }
    }

    // Also run on a 320 dp phone at 1.3× font scale. The balance must fit even if labels wrap.
    @Test fun largeRepaymentBalanceAndLabelsStayReadable() {
        prefs.edit().putString("default_currency", "RUB").commit()
        dao.insertHuman(Human(humanId, "Mira", BigDecimal.ZERO, "RUB"))
        val original = Debt(originalId, BigDecimal("1234567.89"), humanId, null, "2026-11-16", recordedAsLoan = true)
        dao.saveDebt(original)
        dao.saveDebt(Debt(
            0, BigDecimal("-100000"), humanId, null, "2026-11-20",
            repaymentOfId = originalId, operationId = "large-balance-repayment",
        ))
        ActivityScenario.launch(MainActivity::class.java).use {
            open("Mira")
            openPayment()
            screenshot("repayment-large-balance")

            fun readable(label: String): TextLayoutResult {
                val text = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()), useUnmergedTree = true)
                val before = text.fetchSemanticsNode()
                if (before.boundsInWindow.height < before.size.height - 1) text.performScrollTo()
                val layouts = mutableListOf<TextLayoutResult>()
                text.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val node = text.fetchSemanticsNode()
                assertTrue("Clipped text: $label", node.boundsInWindow.height >= node.size.height - 1)
                val layout = layouts.single()
                assertFalse(label, layout.didOverflowHeight)
                assertEquals(label, label.length, layout.getLineEnd(layout.lineCount - 1))
                for (line in 0 until layout.lineCount) {
                    assertFalse(label, layout.isLineEllipsized(line))
                    assertTrue(label, layout.getLineRight(line) - layout.getLineLeft(line) <= node.size.width + 1f)
                }
                return layout
            }

            readable(context.originalDebtLabel(original.toDomain(), "RUB"))
            readable(context.getString(R.string.debt_record_remaining))
            val balance = BigDecimal("1134567.89").financeMoney("RUB")
            assertEquals(balance, 1, readable(balance).lineCount)
            readable(context.getString(R.string.repayment_amount))
            readable(context.getString(R.string.repayment_full))
            compose.onNodeWithTag("repaymentAmountInput").performTextReplacement("20000")
            readable(context.getString(R.string.debt_after_repayment, BigDecimal("1114567.89").financeMoney("RUB")))
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun keyboardLeavesRepaymentForecastAndFullAmountActionVisible() {
        prefs.edit().putString("default_currency", "USD").commit()
        dao.insertHuman(Human(humanId, "Lena", BigDecimal.ZERO, "USD"))
        dao.saveDebt(Debt(originalId, 1000.toBigDecimal(), humanId, null, "2026-12-02", recordedAsLoan = true))
        ActivityScenario.launch(MainActivity::class.java).use {
            open("Lena")
            openPayment()
            val amount = compose.onNodeWithTag("repaymentAmountInput")
            val full = compose.onNodeWithTag("repaymentFullButton")
            val save = compose.onNodeWithTag("repaymentSaveButton")
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            fun keyboardBounds(): Rect? = automation.windows
                .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                ?.let { Rect().also(it::getBoundsInScreen).takeUnless(Rect::isEmpty) }
            fun assertAboveKeyboard(control: SemanticsNodeInteraction) {
                val keyboard = checkNotNull(keyboardBounds()) { "The numeric keyboard closed" }
                val node = control.assertIsDisplayed().fetchSemanticsNode()
                val bounds = node.boundsInWindow
                assertTrue("Only ${bounds.height} px of the ${node.size.height} px control are visible",
                    bounds.height >= node.size.height - 1)
                assertTrue("Control overlaps the keyboard",
                    node.positionOnScreen.y + node.size.height <= keyboard.top + 1)
            }
            fun forecast(remaining: Int) = compose.onNodeWithText(
                context.getString(R.string.debt_after_repayment, remaining.toBigDecimal().financeMoney("USD"))
            )

            amount.performTouchInput { click() }
            compose.waitUntil(10_000) {
                val keyboard = keyboardBounds()
                keyboard != null && save.fetchSemanticsNode().let {
                    it.positionOnScreen.y + it.size.height <= keyboard.top + 1
                }
            }
            amount.assertIsFocused()
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input text 400"))
                .use { it.readBytes() }
            amount.assertTextContains("400")
            automation.waitForIdle(200, 5_000)
            screenshot("repayment-forecast-400")
            assertAboveKeyboard(forecast(600))
            assertAboveKeyboard(amount)
            assertAboveKeyboard(full)
            assertAboveKeyboard(save)

            full.performTouchInput { click() }
            amount.assertTextContains("1000")
            automation.waitForIdle(200, 5_000)
            assertAboveKeyboard(forecast(0))
            screenshot("repayment-forecast-full")
            assertEquals(1, dao.getAllDebtsById(humanId).size)

            amount.performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.Z)
                keyUp(Key.CtrlLeft)
            }
            amount.assertTextContains("400")
            assertAboveKeyboard(forecast(600))
            save.performTouchInput { click() }
            await("partial repayment was not saved") { dao.getAllDebtsById(humanId).size == 2 }
            ready()
            val payment = dao.getAllDebtsById(humanId).single { it.repaymentOfId == originalId }
            assertEquals(-400, payment.sum.intValueExact())
            assertAmount(600)
            compose.record(payment.id).assertIsDisplayed()
        }
    }

    @Test fun doubleTapAboveKeyboardRecordsOneRepaymentAndKeepsHistoryOpen() {
        prefs.edit().putString("default_currency", "USD").commit()
        dao.insertHuman(Human(humanId, "Lena", BigDecimal.ZERO, "USD"))
        dao.saveDebt(Debt(originalId, 1000.toBigDecimal(), humanId, null, "2026-12-02", recordedAsLoan = true))
        ActivityScenario.launch(MainActivity::class.java).use {
            open("Lena")
            openPayment()
            val amount = compose.onNodeWithTag("repaymentAmountInput")
            val save = compose.onNodeWithTag("repaymentSaveButton")
            amount.performTouchInput { click() }
            amount.assertIsFocused().performTextReplacement("400")
            amount.assertTextContains("400")
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            automation.serviceInfo = automation.serviceInfo.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            }
            fun screenBounds(control: SemanticsNodeInteraction): Rect? {
                val node = control.fetchSemanticsNode()
                val position = node.positionOnScreen
                if (!position.x.isFinite() || !position.y.isFinite()) return null
                val left = position.x.roundToInt()
                val top = position.y.roundToInt()
                return Rect(left, top, left + node.size.width, top + node.size.height)
            }
            data class ScreenBounds(val keyboard: Rect, val amount: Rect, val save: Rect)
            var bounds: ScreenBounds? = null
            var stableFrames = 0
            compose.waitUntil(10_000) {
                val keyboard = automation.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                    ?.let { Rect().also(it::getBoundsInScreen).takeUnless(Rect::isEmpty) }
                val amountBounds = screenBounds(amount)
                val saveBounds = screenBounds(save)
                val current = if (keyboard != null && amountBounds != null && saveBounds != null) {
                    ScreenBounds(keyboard, amountBounds, saveBounds)
                } else null
                stableFrames = if (current != null && bounds == current) stableFrames + 1 else 0
                bounds = current
                stableFrames >= 5
            }
            screenshot("keyboard")
            val visible = checkNotNull(bounds)
            for (control in listOf(visible.amount, visible.save)) {
                assertFalse(control.isEmpty)
                assertTrue("Repayment control ends at ${control.bottom}, below IME top ${visible.keyboard.top}",
                    control.bottom <= visible.keyboard.top)
            }
            fun tapSavePosition() {
                val downTime = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val tap = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                        visible.save.centerX().toFloat(), visible.save.centerY().toFloat(), 0)
                    try {
                        tap.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(automation.injectInputEvent(tap, true))
                    } finally {
                        tap.recycle()
                    }
                }
            }
            compose.mainClock.autoAdvance = false
            try {
                tapSavePosition()
                await("keyboard save did not persist") { dao.getAllDebtsById(humanId).size == 2 }
                // Leave time for a few frames, then tap the same screen position across windows.
                compose.mainClock.advanceTimeBy(160)
                compose.waitForIdle()
                tapSavePosition()
            } finally {
                compose.mainClock.autoAdvance = true
            }
            ready()
            compose.waitUntil(8_000) {
                compose.onAllNodesWithTag("repaymentSaveButton").fetchSemanticsNodes().isEmpty()
            }
            screenshot("keyboard-double-tap")
            compose.onNodeWithTag("debtActionsCancel").assertDoesNotExist()
            val payment = dao.getAllDebtsById(humanId).single { it.repaymentOfId == originalId }
            assertEquals(-400, payment.sum.intValueExact())
            assertAmount(600)
            val balance = hasText(600.toBigDecimal().financeMoney("USD")) and hasAnyAncestor(hasTestTag("personBalanceCard"))
            compose.onNode(balance, useUnmergedTree = true).assertIsDisplayed()
            compose.record(payment.id).assertIsDisplayed()
        }
    }

}
